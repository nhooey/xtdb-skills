(defn- xtql->sql [xtql]
  (format "XTQL ($$ %s $$ %s)"
          (pr-str xtql)
          (->> (repeat (or (when (seq? xtql)
                             (let [[op params & _] xtql]
                               (when (and (or (= 'fn op) (= 'fn* op))
                                          (vector? params))
                                 (count params))))
                           0)
                       ", ?")
               (str/join ""))))
