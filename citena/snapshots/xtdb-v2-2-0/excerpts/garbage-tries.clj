(defn garbage-tries [{:keys [tries]} as-of]
  (->> (mapcat (comp :garbage val) tries)
       (filter (garbage-fn as-of))))
