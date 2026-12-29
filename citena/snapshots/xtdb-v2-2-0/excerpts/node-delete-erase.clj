(defn- op->tx-ops
  "Converts one parsed tx-op map to core `TxOp`s. put/patch build native doc ops; delete/erase/sql
  become a single `TxOp.Sql` (indexed as SQL DML, as the pgwire path does) whose arg-rows are one
  multi-row `RelationReader` — a batch, matching how the connection's own DML coalescing works."
  [^BufferAllocator al {:keys [op table-name docs doc-ids valid-from valid-to sql arg-rows]}]
  (let [[schema table] (when table-name [(namespace table-name) (name table-name)]) ; nil for :sql
        for-vt (when (or valid-from valid-to) "FOR VALID_TIME FROM ? TO ?")]
    (case op
      :put-docs [(TxOp$PutDocs/openFromRows al schema table docs valid-from valid-to)]
      :patch-docs [(TxOp$PatchDocs/openFromRows al schema table docs valid-from valid-to)]

      :delete-docs (when (seq doc-ids)
                     (let [dsql (format "DELETE FROM \"%s\".\"%s\" %s WHERE _id = ?" schema table (or for-vt ""))]
                       [(TxOp$Sql. dsql (apply vw/open-args al (map #(if for-vt [valid-from valid-to %] [%]) doc-ids)))]))

      :erase-docs (when (seq doc-ids)
                    (let [esql (format "ERASE FROM \"%s\".\"%s\" WHERE _id = ?" schema table)]
                      [(TxOp$Sql. esql (apply vw/open-args al (map vector doc-ids)))]))

      :sql (cond
             (nil? arg-rows) [(TxOp$Sql. sql nil)]
             (empty? arg-rows) []
             :else [(TxOp$Sql. sql (apply vw/open-args al arg-rows))]))))
