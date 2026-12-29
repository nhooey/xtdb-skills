(defn plan-q
  "General query execution function for controlling the realized result set.

  Returns a reducible that, when reduced (with an initial value), runs the query and yields the result.
  `plan-q` returns an IReduceInit object so you must provide an initial value when calling reduce on it.

  The main use case for `plan-q` is to stream large results sets without having the entire result set in memory.
  A common way to do this is to call run! together with a side-effecting function process-row!
  (which could for example write the row to a file):

  (run! process-row! (xt/plan-q node ...))

  The arguments are the same as for `q`."

  (^clojure.lang.IReduceInit [connectable query+args] (plan-q connectable query+args {}))
  (^clojure.lang.IReduceInit [connectable query+args opts]
   (let [[query args] (if (vector? query+args)
                        [(first query+args) (rest query+args)]
                        [query+args []])
         query (cond
                 (string? query) query
                 (seq? query) (xtql->sql query)
                 :else (throw (err/incorrect :unknown-query-type "Unknown query type"
                                             {:query query, :type (type query)})))]
     (xtp/-plan-q connectable query args opts))))
