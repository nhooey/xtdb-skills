(defn q
  "query an XTDB node/connection.

  - query: either an XTQL or SQL query.
  - opts:
    - `:snapshot-token`: see 'Transaction Basis'
    - `:snapshot-time`: see 'Transaction Basis'
    - `:current-time`: override wall-clock time to use in functions that require it
    - `:default-tz`: overrides the default time zone for the query

  For example:

  (q conn '(from ...))

  (q conn ['(fn [a b] (from :foo [a b])) a-value b-value])
  (q conn ['#(from :foo [{:a %1, :b %2}]) a-value b-value])
  (q conn ['#(from :foo [{:a %} b]) a-value])

  (q conn \"SELECT foo.id, foo.v FROM foo WHERE foo.id = 'my-foo'\")
  (q conn [\"SELECT foo.id, foo.v FROM foo WHERE foo.id = ?\" foo-id])

  Please see XTQL/SQL query language docs for more details.

  This function returns the results of its query as a vector of maps

  Transaction Basis:

  In XTDB there are a number of ways to control at what point in time a query is run -
  this is done via a snapshot-token basis optionally supplied as part of the query map.

  In the case a basis is not provided the query is guaranteed to run sometime after
  the latest transaction submitted by this connection/node.

  Alternatively a specific snapshot-token can be supplied,
  in this case the query will be run exactly at that basis, ensuring the repeatability of queries.

  Providing a `:snapshot-time` sets an additional upper bound on the transactions visible to the query -
  transactions will not be visible if they are after either the snapshot-token or the snapshot-time.

  (q conn '(from ...)
     {:snapshot-token \"ChAKBHh0ZGISCAoGCIDCr/AF\"}))"
  ([node query] (q node query {}))

  ([node query opts]
   (into [] (plan-q node query opts))))
