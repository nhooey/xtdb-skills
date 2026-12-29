internal class SegmentMerge(private val al: BufferAllocator) : AutoCloseable {

    class Result(internal val path: Path, val recency: LocalDate?, val leaves: List<PageTree.Leaf>) : AutoCloseable {
        fun openForRead() = path.openReadableChannel()

        override fun close() = path.deleteExisting()
    }

    /**
     * Closing these results deletes the temporary files.
     */
    class Results(private val results: List<Result>, private val dir: Path? = null) : Iterable<Result>, AutoCloseable {
        override fun iterator() = results.iterator()

        override fun close() {
            results.closeAll()
            dir?.deleteExisting()
        }
    }

    fun Result.openAllAsRelation() =
        Relation.loader(al, openForRead()).use { inLoader ->
            val schema = inLoader.schema
            Relation(al, schema).closeOnCatch { outRel ->
                Relation(al, schema).use { inRel ->
                    while (inLoader.loadNextPage(inRel))
                        outRel.append(inRel)
                }

                outRel
            }
        }

    private data class QueueElem(val evPtr: EventRowPointer, val rowCopier: RecencyRowCopier)

    private val outWriters = OutWriters(al)

    private suspend fun MergeTask.merge(outWriter: OutWriter, pathFilter: ByteArray?) {
        val path = path.let { if (pathFilter == null || it.size > pathFilter.size) it else pathFilter }
        val mergeQueue = PriorityQueue(Comparator.comparing(QueueElem::evPtr, EventRowPointer.comparator()))

        val resolvedRels = mutableListOf<Relation>()

        try {
            val rels = pages.map { page ->
                val rel = page.loadDataPage(al)
                if (page.sameSystemTimeResolved) rel
                else Relation(al, rel.schema).also { resolvedRels.add(it) }.let { resolveSameSystemTimeEvents(rel, it) }
            }

            for (rel in rels) {
                val evPtr = EventRowPointer(rel, path)
                val rowCopier = outWriter.rowCopier(rel)

                if (evPtr.isValid())
                    mergeQueue.add(QueueElem(evPtr, rowCopier))
            }

            val polygonCalculator = PolygonCalculator()

            while (true) {
                val elem = mergeQueue.poll() ?: break
                val (evPtr, rowCopier) = elem

                polygonCalculator.calculate(evPtr)
                    ?.let { polygon ->
                        rowCopier.copyRow(polygon.recency, evPtr.index)
                    }

                evPtr.nextIndex()

                if (evPtr.isValid())
                    mergeQueue.add(elem)
            }

            outWriter.endPage(ByteArrayList.from(*this.path))
        } finally {
            resolvedRels.closeAll()
        }
    }

    sealed interface RecencyPartitioning {
        data object Partition : RecencyPartitioning

        class Preserve(val recency: LocalDate?) : RecencyPartitioning
    }

    @JvmOverloads
    fun mergeSegmentsSync(
        segments: List<Segment<*>>,
        pathFilter: ByteArray?,
        recencyPartitioning: RecencyPartitioning,
        recencyPartition: RecencyPartition? = WEEK
    ) = runBlocking { mergeSegments(segments, pathFilter, recencyPartitioning, recencyPartition) }

    suspend fun mergeSegments(
        segments: List<Segment<*>>,
        pathFilter: ByteArray?,
        recencyPartitioning: RecencyPartitioning,
        recencyPartition: RecencyPartition? = WEEK
    ): Results {
        val putFields = segments.mapNotNull { seg ->
            seg.schema
                .findField("op")
                .children
                .find { it.name == "put" && it.children.isNotEmpty() }
        }

        // an all-put-less merge (deletes/erases only) contributes no put fields — omit the put leg
        // rather than minting a present Null one, matching a raw L0 block. dataRelSchema drops a null
        // putDocField from the op union. #5714
        val schema = dataRelSchema(putFields.takeIf { it.isNotEmpty() }?.let { mergeFields(it).withName("put") })

        val outWriter = when (recencyPartitioning) {
            RecencyPartitioning.Partition -> outWriters.PartitionedOutWriter(schema, recencyPartition)
            is RecencyPartitioning.Preserve -> outWriters.OutRel(schema, recency = recencyPartitioning.recency)
        }

        return outWriter.use {
            for (task in MergePlanner.plan(segments, pathFilter?.toPathPredicate())) {
                if (Thread.interrupted()) throw InterruptedException()

                task.merge(it, pathFilter)
            }

            it.end()
        }
    }

    override fun close() = outWriters.close()
}

/*
 *  Utilities to call SegmentMerge manually
 */

private class LocalSegment(
    private val al: BufferAllocator, slug: TableSlug, dir: Path, trieKey: TrieKey,
) : Segment<ArrowHashTrie.Leaf>, AutoCloseable {

    private val dataFile = dir.resolve(slug.dataFilePath(trieKey))
    private val metaFile = dir.resolve(slug.metaFilePath(trieKey))
    private val parsedTrieKey = Trie.parseKey(trieKey)
    private val recency: RecencyMicros = parsedTrieKey.recency?.atStartOfDay()?.asMicros ?: Long.MAX_VALUE

    inner class Metadata : Segment.Metadata<ArrowHashTrie.Leaf> {
        private val pageMetadata = PageMetadata.open(al, metaFile)
        override val trie get() = pageMetadata.trie

        // in the utility, we keep the Segments open throughout,
        // so can be excused for the dataLoader being used 'outside its lifetime'
        override fun page(leaf: ArrowHashTrie.Leaf) =
            pageMeta(this@LocalSegment, this, leaf, UNBOUND_TEMPORAL_METADATA, recency)

        override fun testPage(leaf: ArrowHashTrie.Leaf) = true

        override fun close() = pageMetadata.close()
    }

    override val part = parsedTrieKey.part?.toArray()
    override val sameSystemTimeResolved = parsedTrieKey.level != 0L

    override suspend fun openMetadata(): Metadata = Metadata()

    private val dataLoader = Relation.loader(al, dataFile)
    override val schema: Schema get() = dataLoader.schema

    override suspend fun loadDataPage(al: BufferAllocator, leaf: ArrowHashTrie.Leaf) =
        dataLoader.loadPage(leaf.dataPageIndex, al)

    override fun close() {
        dataLoader.close()
    }
}

internal fun main() {
    val dir = "/tmp/downloads/compactor-error".asPath
    val slug = TableSlug.of(fromSchemaAndTable("foo"))
    val trieKeys = listOf("l01-rc-b2c74", "l00-rc-b2c75")

    try {
        RootAllocator().use { al ->
            SegmentMerge(al).use { segMerge ->
                trieKeys
                    .safeMap { trieKey -> LocalSegment(al, slug, dir, trieKey) }
                    .useAll { segments ->
                        segMerge.mergeSegmentsSync(
                            segments, null, SegmentMerge.RecencyPartitioning.Partition
                        ).use { results ->
                            with(segMerge) {
                                // here's probably where you want to do something other than printing the schema :)
                                results.forEach { it.openAllAsRelation().use { rel -> println(rel.schema) } }
                            }
                        }
                    }
            }
        }
    } catch (e: Throwable) {
        e.printStackTrace()
        throw e
    }
}
