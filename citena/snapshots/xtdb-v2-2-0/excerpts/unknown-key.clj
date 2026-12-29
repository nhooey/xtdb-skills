(defmethod apply-config! ::default [_ k _]
  (log/warn "Unknown configuration key:" k))
