private fun AdminClient.ensureTopicExists(topic: String, autoCreate: Boolean) {
    val desc =
        try {
            describeTopics(listOf(topic)).allTopicNames().get()[topic]
        } catch (e: ExecutionException) {
            try {
                throw e.cause ?: e
            } catch (_: UnknownTopicOrPartitionException) {
                null
            } catch (e: Throwable) {
                throw e
            }
        }

    when {
        desc != null -> {
            check(desc.partitions().size == 1) { "Topic $topic must have exactly one partition" }
            warnIfTruncatable(topic, desc.partitions().single().replicas().size)
        }

        autoCreate -> {
            val newTopic = NewTopic(topic, 1, 1)
                .configs(mapOf("message.timestamp.type" to "LogAppendTime"))

            createTopics(listOf(newTopic))
        }

        else -> error("Topic $topic does not exist, auto-create set to false")
    }
}

/**
 * Reports the two topic settings which leave an acknowledged record truncatable in spite of `acks=all`.
 *
 * Warned rather than corrected, unlike [producerConfig]: this is the operator's cluster rather than
 * XTDB's own configuration, so saying loudly what is wrong is the whole of what we can do about it — and
 * what `DurabilityIsConfiguredNotHoped` (allium/log-processor-lifecycle.allium) asks for wherever the log
 * can report its own settings.
 *
 * Single-replica topics are skipped entirely. Neither setting has anything to act on without a second
 * replica to fail over to, and one replica is what [ensureTopicExists] itself creates, so checking would
 * mean warning about our own default on every dev node.
 */
private fun AdminClient.warnIfTruncatable(topic: String, replicas: Int) {
    if (replicas < 2) return

    val resource = ConfigResource(ConfigResource.Type.TOPIC, topic)

    // Reading a topic's configuration needs DescribeConfigs, which a narrowly-scoped principal may well
    // not hold. This check is advisory, so being refused it MUST NOT stop the node connecting.
    val config =
        try {
            describeConfigs(listOf(resource)).all().get()[resource]
        } catch (e: InterruptedException) {
            throw e
        } catch (e: Exception) {
            LOG.warn("could not read $topic's configuration to check XTDB's durability requirements: ${e.message}")
            null
        } ?: return

    val minIsr = config.get("min.insync.replicas")?.value()?.toIntOrNull()
    if (minIsr != null && minIsr < 2)
        LOG.warn(
            "Topic $topic has $replicas replicas but min.insync.replicas=$minIsr, so a write is " +
                    "acknowledged once the partition leader alone holds it, and is lost if that broker " +
                    "fails. Set min.insync.replicas to at least 2."
        )

    if (config.get("unclean.leader.election.enable")?.value() == "true")
        LOG.warn(
            "Topic $topic permits unclean leader election, which can truncate records XTDB has already " +
                    "been told are durable. Set unclean.leader.election.enable=false."
        )
}

// How long a one-shot read waits for the broker to answer.
// Not a cadence: nothing loops on it, and a tail's cadence is its caller's [Log.Tail.poll] timeout.
private val FETCH_WAIT: Duration = Duration.ofSeconds(1)

class KafkaCluster(
    val kafkaConfigMap: KafkaConfigMap,
    val schemaRegistryUrl: String? = null,
    coroutineContext: CoroutineContext = Dispatchers.Default
) : Remote {
    val producer = kafkaConfigMap.openProducer(pipelined = false)

    // Only a leader's replica-log appends go unawaited, so only they get a producer that lingers to batch them.
    private val replicaProducer = lazy { kafkaConfigMap.openProducer(pipelined = true) }

    val scope = CoroutineScope(SupervisorJob() + coroutineContext)


    override fun close() {
        runBlocking { withTimeout(5.seconds) { scope.coroutineContext.job.cancelAndJoin() } }
        if (replicaProducer.isInitialized()) replicaProducer.value.close()
        producer.close()
    }

    @Serializable
    @SerialName("!Kafka")
    data class ClusterFactory @JvmOverloads constructor(
        val bootstrapServers: String,
        var propertiesMap: Map<String, String> = emptyMap(),
        var propertiesFile: Path? = null,
        var schemaRegistryUrl: String? = null,
        @kotlinx.serialization.Transient var coroutineContext: CoroutineContext = Dispatchers.Default
    ) : Remote.Factory<KafkaCluster> {

        fun propertiesMap(propertiesMap: Map<String, String>) = apply { this.propertiesMap = propertiesMap }
        fun propertiesFile(propertiesFile: Path) = apply { this.propertiesFile = propertiesFile }
        fun schemaRegistryUrl(schemaRegistryUrl: String) = apply { this.schemaRegistryUrl = schemaRegistryUrl }


        private val Path.asPropertiesMap: Map<String, String>
            get() =
                Properties()
                    .apply { load(inputStream()) }
                    .entries.associate { it.key as String to it.value as String }

        private val configMap: Map<String, String>
            get() = mapOf("bootstrap.servers" to bootstrapServers)
                .plus(propertiesMap)
                .plus(propertiesFile?.asPropertiesMap.orEmpty())

        override fun open(): KafkaCluster =
            KafkaCluster(configMap, schemaRegistryUrl, coroutineContext)
    }

    private inner class KafkaLog<M>(
        private val codec: MessageCodec<M>,
        private val topic: String,
        override val epoch: Int,
        private val producer: KafkaProducer<Unit, ByteArray>,
    ) : Log<M> {

        private fun readLatestSubmittedMessage(kafkaConfigMap: KafkaConfigMap): LogOffset =
            kafkaConfigMap.openConsumer().use { c ->
                val tp = TopicPartition(topic, 0)
                (c.endOffsets(listOf(tp))[tp] ?: 0) - 1
            }

        private val latestSubmittedOffset0 = AtomicLong(readLatestSubmittedMessage(kafkaConfigMap))
        override fun latestSubmittedOffset(partition: Int) = latestSubmittedOffset0.get()

        override suspend fun enqueueMessage(message: M, partition: Int): Deferred<Log.MessageMetadata> {
            val res = CompletableDeferred<Log.MessageMetadata>()

            // `send` fixes this record's order by handing it to the per-partition accumulator before returning.
            // The offset isn't known until the callback, so the handle carries it rather than this call.
            val sent = producer.send(ProducerRecord(topic, null, Unit, codec.encode(message))) { recordMetadata, e ->
                if (e == null) {
                    val metadata = Log.MessageMetadata(epoch, recordMetadata.offset(), ofEpochMilli(recordMetadata.timestamp()))
                    latestSubmittedOffset0.updateAndGet { it.coerceAtLeast(metadata.logOffset) }
                    res.complete(metadata)
                } else res.completeExceptionally(e)
            }

            // A record over the producer's size cap never reaches the accumulator, but `send` reports that as an
            // already-failed future rather than throwing - so it is checked here, while no order has been fixed.
            if (sent.isDone) {
                try {
                    sent.get()
                } catch (e: ExecutionException) {
                    val cause = e.cause
                    if (cause is RecordTooLargeException)
                        throw Log.MessageTooLargeException(cause.message ?: "Kafka record too large", cause)
                }
            }

            return res
        }

        override suspend fun appendMessage(message: M, partition: Int) =
            enqueueMessage(message, partition).await()

        override fun readLastMessage(partition: Int): M? =
            kafkaConfigMap.openConsumer().use { c ->
                val tp = TopicPartition(topic, 0)
                val lastOffset = c.endOffsets(listOf(tp))[tp]?.minus(1)?.takeIf { it >= 0 } ?: return null
                c.assign(listOf(tp))
                c.seek(tp, lastOffset)

                val records = c.poll(FETCH_WAIT).records(topic)
                records.firstOrNull()?.let { record -> codec.decode(record.value()) }
            }

        override fun readRecords(partition: Int, fromMsgId: MessageId, toMsgId: MessageId) = sequence {
            if (msgIdToEpoch(fromMsgId) != epoch || msgIdToEpoch(toMsgId) != epoch) return@sequence
            val fromOffset = msgIdToOffset(fromMsgId)
            val toOffset = msgIdToOffset(toMsgId)
            if (fromOffset >= toOffset) return@sequence

            kafkaConfigMap.openConsumer().use { c ->
                val tp = TopicPartition(topic, 0)
                c.assign(listOf(tp))

                val endOffset = c.endOffsets(listOf(tp))[tp] ?: 0
                val effectiveToOffset = minOf(toOffset, endOffset)
                if (fromOffset >= effectiveToOffset) return@sequence

                c.seek(tp, fromOffset)

                while (c.position(tp) < effectiveToOffset) {
                    for (rec in c.poll(FETCH_WAIT).records(topic)) {
                        if (rec.offset() >= effectiveToOffset) return@sequence
                        val msg = codec.decode(rec.value()) ?: continue
                        yield(Log.Record(epoch, rec.offset(), ofEpochMilli(rec.timestamp()), msg))
                    }
                }
            }
        }

        private fun KafkaConsumer<*, ByteArray>.pollRecords(timeout: Duration): List<Log.Record<M>> =
            try {
                poll(timeout)
                    .records(topic)
                    .mapNotNull { rec ->
                        Log.Record(
                            epoch, rec.offset(), ofEpochMilli(rec.timestamp()),
                            codec.decode(rec.value()) ?: return@mapNotNull null
                        )
                    }
            } catch (_: WakeupException) {
                emptyList()
            } catch (e: InterruptException) {
                throw InterruptedException().initCause(e)
            }

        override suspend fun <R> withTail(
            partition: Int,
            afterMsgId: MessageId,
            action: suspend (Log.Tail<M>) -> R,
        ): R = kafkaConfigMap.openConsumer().use { c ->
            val tp = TopicPartition(topic, 0)
            c.assign(listOf(tp))
            c.seekToAfterMsgId(tp, epoch, afterMsgId)

            action(object : Log.Tail<M> {
                override suspend fun poll(timeout: KotlinDuration): List<Log.Record<M>> {
                    val started = kotlin.time.TimeSource.Monotonic.markNow()
                    var remaining = timeout

                    do {
                        // Millis rather than `toJavaDuration`, which renders an infinite timeout as a
                        // seconds-and-nanos pair that overflows the `toMillis` the consumer does internally.
                        val waitFor = Duration.ofMillis(remaining.coerceAtLeast(KotlinDuration.ZERO).inWholeMilliseconds)

                        val records = runInterruptible(Dispatchers.IO) { c.pollRecords(waitFor) }
                        if (records.isNotEmpty()) return records

                        remaining = timeout - started.elapsedNow()
                    } while (remaining > KotlinDuration.ZERO)

                    return emptyList()
                }
            })
        }

        override fun close() = Unit
    }

    @Serializable
    @SerialName("!Kafka")
    data class LogFactory @JvmOverloads constructor(
        val cluster: RemoteAlias,
        val topic: String,
        var replicaCluster: RemoteAlias = cluster,
        var replicaTopic: String = "$topic-replica",
        var autoCreateTopic: Boolean = true,
        var epoch: Int = 0,
    ) : Log.Factory {

        fun replicaCluster(replicaCluster: RemoteAlias) = apply { this.replicaCluster = replicaCluster }
        fun replicaTopic(replicaTopic: String) = apply { this.replicaTopic = replicaTopic }
        fun autoCreateTopic(autoCreateTopic: Boolean) = apply { this.autoCreateTopic = autoCreateTopic }
        fun epoch(epoch: Int) = apply { this.epoch = epoch }

        override fun openSourceLog(remotes: Map<RemoteAlias, Remote>, partitions: Int): Log<SourceMessage> {
            val clusterAlias = this.cluster
            val cluster = requireNotNull(remotes[clusterAlias] as? KafkaCluster) {
                "missing Kafka cluster: '$clusterAlias'"
            }

            val configMap = cluster.kafkaConfigMap

            AdminClient.create(configMap).use { admin ->
                admin.ensureTopicExists(topic, autoCreateTopic)
            }

            return cluster.KafkaLog(SourceMessage.Codec, topic, epoch, cluster.producer)
        }

        override fun openReadOnlySourceLog(remotes: Map<RemoteAlias, Remote>, partitions: Int) =
            ReadOnlyLog(openSourceLog(remotes, partitions))

        override fun openReplicaLog(remotes: Map<RemoteAlias, Remote>, partitions: Int): Log<ReplicaMessage> {
            val clusterAlias = this.replicaCluster
            val cluster = requireNotNull(remotes[clusterAlias] as? KafkaCluster) {
                "missing Kafka cluster: '$clusterAlias'"
            }

            val configMap = cluster.kafkaConfigMap

            AdminClient.create(configMap).use { admin ->
                admin.ensureTopicExists(replicaTopic, autoCreateTopic)
            }

            return cluster.KafkaLog(ReplicaMessage.Codec, replicaTopic, epoch, cluster.replicaProducer.value)
        }

        override fun openReadOnlyReplicaLog(remotes: Map<RemoteAlias, Remote>, partitions: Int) =
            ReadOnlyLog(openReplicaLog(remotes, partitions))

        override fun writeTo(dbConfig: DatabaseConfig.Builder) {
            dbConfig.setOtherLog(ProtoAny.pack(kafkaLogConfig {
                this.topic = this@LogFactory.topic
                this.epoch = this@LogFactory.epoch
                this.logClusterAlias = cluster
                this.replicaClusterAlias = replicaCluster
                this.replicaTopic = this@LogFactory.replicaTopic
            }, "proto.xtdb.com"))
        }
    }

    /**
     * @suppress
     */
    class Registration : Log.Registration {
        override val protoTag: String get() = "proto.xtdb.com/xtdb.kafka.proto.KafkaLogConfig"

        override fun fromProto(msg: ProtoAny) =
            msg.unpack(KafkaLogConfig::class.java).let {
                LogFactory(it.logClusterAlias, it.topic).apply {
                    epoch = it.epoch
                    if (it.hasReplicaClusterAlias()) replicaCluster = it.replicaClusterAlias
                    if (it.hasReplicaTopic()) replicaTopic = it.replicaTopic
                }
            }

        override fun registerSerde(builder: PolymorphicModuleBuilder<Log.Factory>) {
            builder.subclass(LogFactory::class)
        }
    }

    /**
     * @suppress
     */
    class ClusterRegistration : Remote.Registration {
        override fun registerSerde(builder: PolymorphicModuleBuilder<Remote.Factory<*>>) {
            builder.subclass(ClusterFactory::class)
        }
    }
}
