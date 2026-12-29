object DurationSerde : KSerializer<Duration> {
    override val descriptor = PrimitiveSerialDescriptor("xtdb.duration", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Duration) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Duration = Duration.parse(decoder.decodeString())
}

/**
 * @suppress
 */
object ZoneIdSerde : KSerializer<ZoneId> {
    override val descriptor = PrimitiveSerialDescriptor("xtdb.timezone", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: ZoneId) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): ZoneId = ZoneId.of(decoder.decodeString())
}

/**
 * @suppress
 */
object PathSerde : KSerializer<Path> {
    override val descriptor = PrimitiveSerialDescriptor("Path", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Path) { encoder.encodeString(value.toString()) }

    override fun deserialize(decoder: Decoder): Path { return Paths.get(decoder.decodeString()) }
}

/**
 * @suppress
 */
object UrlSerializer : KSerializer<URL> {
    override val descriptor = PrimitiveSerialDescriptor("URL", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: URL) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): URL = URI(decoder.decodeString()).toURL()
}
