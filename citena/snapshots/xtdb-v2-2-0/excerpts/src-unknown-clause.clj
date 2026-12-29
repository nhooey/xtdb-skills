(defmethod parse-unify-clause :default [[op] _env]
  (throw (err/incorrect :xtql/unknown-unify-clause "Unknown unify clause" {:op op})))
