(defmethod xtn/apply-config! :flight-sql [^Xtdb$Config config _ {:keys [host port transaction-idle-timeout prepared-statement-idle-timeout session-idle-timeout session-unclaimed-timeout]}]
  (cond-> (.getFlightSql config)
    (some? host) (.host host)
    (some? port) (.port port)
    (some? transaction-idle-timeout) (.transactionIdleTimeout (time/->duration transaction-idle-timeout))
    (some? prepared-statement-idle-timeout) (.preparedStatementIdleTimeout (time/->duration prepared-statement-idle-timeout))
    (some? session-idle-timeout) (.sessionIdleTimeout (time/->duration session-idle-timeout))
    (some? session-unclaimed-timeout) (.sessionUnclaimedTimeout (time/->duration session-unclaimed-timeout))))
