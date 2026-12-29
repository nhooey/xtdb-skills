(defmethod codegen-call [:character_length :utf8] [_]
  {:return-type #xt/type :i32
   :->call-code #(do `(StringUtil/utf8Length (resolve-utf8-buf ~(first %))))})
