(defn ->factory ^xtdb.compactor.Compactor$Factory []
  (reify Compactor$Factory
    (create [_ meter-registry threads]
      (if (pos? threads)
        (Compactor$Impl. (Compactor$Driver/real *page-size* *recency-partition*)
                         meter-registry
                         (jc/->JobCalculator)
                         *ignore-signal-block?* threads)
        Compactor/NOOP))))
