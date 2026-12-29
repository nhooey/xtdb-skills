(defmethod apply-config! :server [config _ opts]
  (apply-config! config :xtdb.pgwire/server opts))
