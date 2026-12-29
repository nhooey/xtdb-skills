(defn open-q
  "lazily q[uery] an XTDB db.
  query param is a datalog query in map, vector or string form.

  This function returns a Cursor of result tuples - once you've consumed
  as much of the sequence as you need to, you'll need to `.close` the sequence.
  A common way to do this is using `with-open`:

  (with-open [res (xt/open-q db '{:find [...]
                                    :where [...]})]
    (doseq [row (iterator-seq res)]
      ...))

  Once the sequence is closed, attempting to consume it is undefined (e.g. may
  cause a JVM segfault crash when using RocksDB). Therefore, be cautious with
  lazy evaluation."
  ^xtdb.api.ICursor [db q & args]
  (open-q* db q (object-array args)))
