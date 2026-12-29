(defmethod parse-query 'union-all [[_ & queries :as this] env]
  (when (> 1 (count queries))
    (throw (err/incorrect :xtql/malformed-union "Union must contain at least one sub query" {:union this})))
  (->UnionAll (mapv #(parse-query % env) queries)))
