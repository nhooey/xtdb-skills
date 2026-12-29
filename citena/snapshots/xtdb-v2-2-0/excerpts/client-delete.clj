(defn- delete-docs! [{:keys [table-name doc-ids valid-from valid-to]} conn]
  (with-open [stmt (jdbc/prepare conn [(format "DELETE FROM \"%s\".\"%s\" %s WHERE _id = ?"
                                               (namespace table-name) (name table-name)
                                               (for-valid-time-sql valid-from valid-to))])]
    (jdbc/execute-batch! stmt (mapv (fn [doc-id]
                                      (if (or valid-from valid-to)
                                        [valid-from valid-to doc-id]
                                        [doc-id]))
                                    doc-ids))))
