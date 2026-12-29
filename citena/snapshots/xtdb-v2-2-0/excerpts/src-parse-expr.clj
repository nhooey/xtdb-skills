(defn parse-expr [expr {:keys [params] :as env}]
  (cond
    (nil? expr) ast/null-expr
    (true? expr) ast/true-expr
    (false? expr) ast/false-expr
    (int? expr) (ast/->LongExpr (long expr))
    (double? expr) (ast/->DoubleExpr (double expr))
    (symbol? expr) (if (= 'xtdb/end-of-time expr)
                     (ast/->ObjExpr 'xtdb/end-of-time)
                     (if-let [param (get params expr)]
                       (ast/->ParamExpr (str param))
                       (ast/->LogicVarExpr (str expr))))
    (keyword? expr) (ast/->ObjExpr expr)
    (vector? expr) (ast/->ListExpr (mapv #(parse-expr % env) expr))
    (set? expr) (ast/->SetExpr (mapv #(parse-expr % env) expr))
    (map? expr) (ast/->MapExpr (into {} (map (juxt (comp #(subs % 1) str key) (comp #(parse-expr % env) val))) expr))

    (seq? expr) (do
                  (when (empty? expr)
                    (throw (err/incorrect :xtql/malformed-call "Malformed call" {:call expr})))

                  (let [[f & args] expr]
                    (when-not (symbol? f)
                      (throw (err/incorrect :xtql/malformed-call "Malformed call" {:call expr})))

                    (case f
                      .
                      (do
                        (when-not (and (= (count args) 2)
                                       (first args)
                                       (symbol? (second args)))
                          (throw (err/incorrect :xtql/malformed-get "Malformed get" {:expr expr})))

                        (ast/->GetExpr (parse-expr (first args) env) (str (second args))))

                      (exists? q pull pull*)
                      (do
                        (when-not (and (<= 1 (count args) 2)
                                       (or (nil? (second args))
                                           (map? (second args))))
                          (throw (err/incorrect :xtql/malformed-subquery "Malformed subquery" {:expr expr})))

                        (let [[query+args] args
                              [query args] (if (vector? query+args)
                                             [(first query+args) (rest query+args)]
                                             [query+args nil])
                              parsed-query (parse-subquery query env)
                              arg-bindings (sq-arg-bindings parsed-query args env)]

                          (case f
                            exists? (ast/->ExistsExpr parsed-query arg-bindings)
                            q (ast/->SubqueryExpr parsed-query arg-bindings)
                            pull (ast/->PullExpr parsed-query arg-bindings)
                            pull* (ast/->PullManyExpr parsed-query arg-bindings))))

                      (ast/->CallExpr (str f) (mapv #(parse-expr % env) args)))))

    :else (ast/->ObjExpr expr)))

;;NOTE out-specs and arg-specs are currently indentical structurally, but one is an input binding,
;;the other an output binding.
;;I could see remerging these into a single binding-spec,
;;that being said, its possible we don't want arbitrary exprs in the from of arg specs, only plain vars
;;
;;TODO binding-spec-errs
