(defmethod apply-config! :flight-sql [config _ opts]
  (apply-config! config :xtdb.flight-sql/server opts))
