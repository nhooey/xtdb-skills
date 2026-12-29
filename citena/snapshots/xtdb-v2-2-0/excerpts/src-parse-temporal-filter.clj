(defn parse-temporal-filter [v k query env]
  (let [ctx {:v v, :filter k, :query query}]
    (if (= :all-time v)
      ast/all-time

      (do
        (when-not (and (seq? v) (not-empty v))
          (throw (err/incorrect :xtql/malformed-temporal-filter "Malformed temporal filter" ctx)))

        (let [[tag & args] v]
          (when-not (symbol? tag)
            (throw (err/incorrect :xtql/malformed-temporal-filter "Malformed temporal filter" ctx)))

          (letfn [(assert-arg-count [expected args]
                    (when-not (= expected (count args))
                      (throw (err/incorrect :xtql/malformed-temporal-filter "Malformed temporal filter" (into ctx {:tag tag, :at args}))))

                    args)]
            (case tag
              at (let [[at] (assert-arg-count 1 args)]
                   (ast/->At (parse-expr at env)))

              in (let [[from to] (assert-arg-count 2 args)]
                   (ast/->In (parse-expr from env) (parse-expr to env)))

              from (let [[from] (assert-arg-count 1 args)]
                     (ast/->In (parse-expr from env) nil))

              to (let [[to] (assert-arg-count 1 args)]
                   (ast/->In nil (parse-expr to env)))

              (throw (err/incorrect :xtql/malformed-temporal-filter "Malformed temporal filter" (into ctx {:tag tag}))))))))))
