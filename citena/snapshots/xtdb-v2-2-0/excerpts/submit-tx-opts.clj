(defn submit-tx
  "Writes transactions to the log for processing

  tx-ops: XTQL/SQL style transactions.
    [[:put-docs :table {:xt/id \"my-id\", ...}]
     [:delete-docs :table \"my-id\"]

     [\"INSERT INTO foo (_id, a, b) VALUES ('foo', ?, ?)\" 0 1]

     ;; batches
     [:sql \"INSERT INTO foo (_id, a, b) VALUES ('foo', ?, ?)\"
      [2 3] [4 5] [6 7]]

     \"UPDATE foo SET b = 1\"]

  Returns a map:
   - :tx-id (long)
     transaction ID of the submitted transaction

  opts (map):
   - :database (keyword/string)
     the database to execute the transaction on, defaults to `:xtdb`
     throws if the database does not exist, or if a Connection is provided (because the database is already selected)

     The transaction resolves table names only within this database - unlike a query, which may name another:
       - `a.b` is schema `a` of this database, never a database,
         so `INSERT INTO other_db.foo` writes to schema `other_db` here
       - a table in another database is unreachable;
         referring to one reports that the table was not found

   - :system-time
     overrides system-time for the transaction,
     mustn't be earlier than any previous system-time

   - :default-tz
     overrides the default time zone for the transaction,
     should be an instance of java.time.ZoneId

   - :metadata (v2.1+)
     attaches arbitrary metadata to the transaction.
     This is then added to the `xt.txs` table in the `user_metadata` column.
     For example, you might use this to attach upstream request IDs, correlation IDs, or other data lineage information."
  ([connectable, tx-ops] (submit-tx connectable tx-ops {}))

  ([connectable, tx-ops tx-opts]
   (xtp/-submit-tx connectable (parse-tx-ops tx-ops) tx-opts)))
