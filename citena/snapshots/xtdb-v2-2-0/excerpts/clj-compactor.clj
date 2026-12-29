(defmethod apply-config! :compactor [^Xtdb$Config config _ {:keys [threads]}]
  (cond-> (.getCompactor config)
    (some? threads) (.threads threads)))
