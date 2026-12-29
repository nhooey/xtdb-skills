(defmethod codegen-call [:nth :list :int] [{[^VectorType list-type _n-type] :arg-types}]
  (let [list-el-vec-type (types/unnest-type list-type)
        return-type (types/merge-types list-el-vec-type #xt/type :null)]
    {:return-type return-type
     :continue-call (fn [f [list-code n-code]]
                      (let [list-sym (gensym 'list)
                            n-sym (gensym 'n)]
                        `(let [~list-sym ~list-code
                               ~n-sym ~n-code]
                           (if (and (>= ~n-sym 0) (< ~n-sym (.size ~list-sym)))
                             (do
                               ~(continue-read f list-el-vec-type `(.nth ~list-sym ~n-sym)))
                             ~(f #xt/type :null nil)))))}))
