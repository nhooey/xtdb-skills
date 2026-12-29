(defmethod parse-tx-op :call [_]
  (throw (err/unsupported :xtdb/tx-fns-removed
                          (str/join ["tx-fns are no longer supported, as of 2.0.0-beta7. "
                                     "Please use ASSERTs and SQL DML statements instead - "
                                     "see the release notes for more information."]))))
