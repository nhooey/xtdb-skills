data class BlockFlusher(
    val flushTimeout: Duration,
    var lastFlushCheck: Instant,
    var previousBlockTxId: MessageId,
) {
    constructor(
        flushTimeout: Duration, tableCatalog: TableCatalog
    ) : this(
        flushTimeout, Instant.now(),
        previousBlockTxId = tableCatalog.latestCompletedTx?.txId ?: -1
    )

    fun checkBlockTimeout(now: Instant, currentBlockTxId: MessageId): Boolean =
        when {
            lastFlushCheck + flushTimeout >= now -> false

            // A block landed by some other route since we last looked — the row-count path, or an
            // explicit FlushBlock. Re-arm rather than cutting a second one straight after it.
            currentBlockTxId != previousBlockTxId -> {
                lastFlushCheck = now
                previousBlockTxId = currentBlockTxId
                false
            }

            else -> {
                lastFlushCheck = now
                true
            }
        }

    fun checkBlockTimeout(tableCatalog: TableCatalog) =
        checkBlockTimeout(Instant.now(), currentBlockTxId = tableCatalog.latestCompletedTx?.txId ?: -1)
}
