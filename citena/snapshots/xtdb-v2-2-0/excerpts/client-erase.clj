(defn- erase-docs! [{:keys [table-name doc-ids]} conn]
  (with-open [stmt (jdbc/prepare conn [(format "ERASE FROM \"%s\".\"%s\" WHERE _id = ?"
                                               (namespace table-name) (name table-name))])]
    (jdbc/execute-batch! stmt (mapv vector doc-ids))))
