(defmethod codegen-call [:length :utf8] [expr]
  (codegen-call (assoc expr :f :character_length)))
