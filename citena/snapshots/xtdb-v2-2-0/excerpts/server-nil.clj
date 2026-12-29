(defmethod xtn/apply-config! ::server [^Xtdb$Config config, _ {:keys [port read-only-port num-threads ssl] :as server}]
  (if server
    (let [host (:host server ::absent)]
      (cond-> (.getServer config)
        ;; .host wants an InetAddress; "*" means "all interfaces" (nil). Accept
        ;; either a host string (coerced via getByName, as the YAML + healthz
        ;; paths do) or an already-constructed InetAddress.
        (not= host ::absent) (.host (cond
                                      (or (nil? host) (= "*" host)) nil
                                      (instance? InetAddress host) host
                                      :else (InetAddress/getByName host)))
        (some? port) (.port port)
        (some? read-only-port) (.readOnlyPort read-only-port)
        (some? num-threads) (.numThreads num-threads)
        (some? ssl) (.ssl (util/->path (:keystore ssl)) (:keystore-password ssl))))

    (.setServer config nil)))
