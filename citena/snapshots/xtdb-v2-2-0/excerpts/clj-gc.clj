(defmethod apply-config! :garbage-collector [config _ opts]
  (apply-config! config :xtdb/garbage-collector opts))
