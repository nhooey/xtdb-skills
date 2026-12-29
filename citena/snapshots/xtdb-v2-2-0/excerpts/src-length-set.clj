(defmethod codegen-call [:length :set] [_]
  {:return-type #xt/type :i32
   :->call-code #(do `(.size ~@%))})
