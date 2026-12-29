(defmethod parse-tx-op :sql [[_ sql & arg-rows]]
  (if-not (string? sql)
    (throw (err/incorrect :xtdb.tx/expected-sql "Expected SQL query" {:sql sql}))

    {:op :sql, :sql sql, :arg-rows (when (seq arg-rows) (vec arg-rows))}))
