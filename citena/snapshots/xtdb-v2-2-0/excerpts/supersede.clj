(defn- supersede-by-block-idx [tries, ^long block-idx {:keys [as-of]}]
  ;; if there is no partition yet we intialize empty but set the max-block-idx from the level above
  (let [{:keys [live garbage] :as tries} (or tries (empty-shared block-idx))
        new-garbage (->> live
                         (map (fn [{^long other-block-idx :block-idx, :as trie}]
                                (cond-> trie
                                  (<= other-block-idx block-idx) (-> (assoc :state :garbage
                                                                            :garbage-as-of as-of)
                                                                     (dissoc :trie-metadata)))))
                         (filter (comp #{:garbage} :state)))]
    (-> tries
        (assoc :live (reduce disj live new-garbage))
        (assoc :garbage (into garbage new-garbage)))))
