(defmethod apply-config! :indexer [^Xtdb$Config config _ {:keys [rows-per-block page-limit log-limit flush-duration skip-txs enabled?]}]
  (cond-> (.getIndexer config)
    rows-per-block (.rowsPerBlock rows-per-block)
    page-limit (.pageLimit page-limit)
    log-limit (.logLimit log-limit)
    flush-duration (.flushDuration (time/->duration flush-duration))
    skip-txs (.skipTxs skip-txs)
    (some? enabled?) (.enabled enabled?)))
