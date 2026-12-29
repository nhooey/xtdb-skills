(defmethod codegen-call [:cardinality :list] [_]
  {:return-type #xt/type :i32
   :->call-code #(do `(.size ~@%))})
