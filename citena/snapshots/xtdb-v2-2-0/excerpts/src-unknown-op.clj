(defmethod parse-query :default [[op] _env]
  (throw (err/incorrect :xtql/unknown-query-op "Unknown query op" {:op op})))
