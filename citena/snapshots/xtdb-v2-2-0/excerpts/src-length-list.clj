(defmethod codegen-call [:length :list] [expr]
  (codegen-call (assoc expr :f :cardinality)))
