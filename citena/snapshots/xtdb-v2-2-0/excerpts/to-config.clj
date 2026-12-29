(defn ->config ^xtdb.api.Xtdb$Config [opts]
  (cond
    (instance? Xtdb$Config opts) opts
    (instance? Path opts) (Xtdb/readConfig ^Path opts)
    (instance? File opts) (->config (.toPath ^File opts))
    (map? opts) (doto (Xtdb$Config.)
                  (as-> config (reduce-kv (fn [config k v]
                                            (doto config
                                              (apply-config! k v)))
                                          config
                                          opts)))))
