---
name: xtdb-clojure
description: Write XTDB 2.x XTQL queries, conditional ASSERT writes, XTDB 1 migrations, or embedded Clojure nodes and uberjars.
---

# XTDB 2.x for Clojure

This router directs XTDB 2.x Clojure tasks to the reference file that covers each topic, with its pinned `xtdb/xtdb` `v2.2.0` citations and live-node observations.
Read every reference file that applies and answer from those files, with their footnotes, not from memory.

## Core invariants

- **Verify the project's XTDB version first:** check `com.xtdb/xtdb-api` / `com.xtdb/xtdb-core` or the `ghcr.io/xtdb/xtdb` image tag against the footnotes in `references/` before applying any claim.
- **Write XTQL lists, never XTDB 1 Datalog:** `xt/q` rejects map queries (`{:find …}`), `:rules`, `get-attr`, `not-exists?`, and `or`/`not` unify clauses; write `from`/`rel`/`unify` pipelines, `(or …)`/`(not …)` inside `where`, and `(not (exists? …))`.
- **Use XTDB 2.x transaction ops and `ASSERT` guards:** `::xt/put`, `::xt/match`, `::xt/evict`, `::xt/fn`, `:put-fn`, `:call`, and beta XTQL DML ops are removed; write `:put-docs`/`:patch-docs`/`:delete-docs`/`:erase-docs`, and guard conditional writes with `[:sql "ASSERT [NOT] EXISTS (XTQL ($$ … $$, ?))" args]`.
- **Never wrap `aggregate` specs in a vector or use `[*]` inside `unify`:** pass group-by symbols and aggregate maps as separate arguments to `aggregate`, and spell out columns inside `unify`.
- **Pass Arrow/Netty JVM options for embedded nodes:** include all four `:jvm-opts` (`--add-opens`, `--enable-native-access`, `tryReflectionSetAccessible`, and `noUnsafe=false` on JDK 25+) because omission fails late on the first block flush rather than at startup.
- **Close embedded nodes and disable unused servers explicitly:** wrap `xtdb.node/start-node` in `with-open`, pass `:server nil` to disable Postgres-wire, and clear Flight SQL via `(.setFlightSql nil)` on `xtn/->config` (`:flight-sql nil` is ignored in `v2.2.0`).

## Pick a reference

1. **Writing, reading, or debugging XTQL queries?**
   Read [xtql-queries.md](references/xtql-queries.md) for `from`, `rel`, `unify`, `->` pipelines, binding specs, joins, temporal filters, subqueries (`q`, `exists?`, `pull`, `pull*`), graph traversals without recursion, lengths, nested fields, and `xt/q` options.
2. **Porting XTDB 1 or early 2.x beta code, or writing a conditional `ASSERT` guard?**
   Read [xtdb-1-to-2.md](references/xtdb-1-to-2.md) for XTDB 1 APIs, Datalog maps, rules, `or`/`not`, `xt/db`, `entity-history`, `with-tx`, transaction functions, removed 2.x DML ops, and conditional writes with `ASSERT`.
3. **Starting an embedded, in-process XTDB 2.x node or building an xtdb-core uberjar?**
   Read [embedded-node.md](references/embedded-node.md) for xtdb-core on the classpath, required Arrow/Netty JVM options, `xtdb.node/start-node`, turning off Postgres-wire and Flight SQL servers, uberjar `META-INF/license` and `BufferLedger` conflicts, and `v06` storage across releases.

## References

- [xtql-queries.md](references/xtql-queries.md): XTQL query grammar, joins, temporal filters, subqueries, graph traversals, and query options.
- [xtdb-1-to-2.md](references/xtdb-1-to-2.md): what XTDB 1 and early 2.x betas offered that 2.x removed, and what to write instead.
- [embedded-node.md](references/embedded-node.md): running an in-process XTDB 2.x node from Clojure, JVM options, server toggles, uberjars, and storage versions.

## Related skills

When one of these applies and it's in your skill listing, load it without asking.
If it isn't in your listing, tell the user which skill is missing and ask whether to install it from the same collection this skill came from; don't apply it from memory.

- `xtdb-storage-growth`: why an XTDB 2.x node's storage grows, covering history versions, splitting volatile fields, the write path, blocks, level-0 files, garbage collection, and logs.
