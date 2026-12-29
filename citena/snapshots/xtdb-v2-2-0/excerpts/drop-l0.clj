(defn- drop-superseded-l0 [tries, ^long block-idx]
  ;; L0 files become irrelevant to the catalog the moment they're superseded by an L1C —
  ;; we keep them on the object store as a recovery substrate (see `reset-compactor!`),
  ;; but tracking them in the catalog (live or garbage) serves no purpose, so drop outright.
  (let [{:keys [live] :as tries} (or tries (empty-shared block-idx))
        to-drop (filter (fn [{^long other-block-idx :block-idx}]
                          (<= other-block-idx block-idx))
                        live)]
    (assoc tries :live (reduce disj live to-drop))))
