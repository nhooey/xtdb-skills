(defmethod ->log-factory :kafka [_ opts] (->log-factory :xtdb.kafka/kafka opts))
