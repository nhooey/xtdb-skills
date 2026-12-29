(defmethod apply-config! :log [config _ opts]
  (apply-config! config :xtdb/log opts))
