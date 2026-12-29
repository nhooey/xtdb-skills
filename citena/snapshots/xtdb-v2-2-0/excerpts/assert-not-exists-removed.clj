(defmethod parse-tx-op :assert-not-exists [_]
  (throw (err/unsupported :xtdb/xtql-dml-removed
                          (str/join ["XTQL DML is no longer supported, as of 2.0.0-beta7. "
                                     "Please use SQL DML statements instead - "
                                     "see the release notes for more information."]))))
