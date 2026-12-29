---
name: xtdb-storage-growth
description: Manage XTDB 2.x storage, history, delete/erase, volatile-field schemas, write-path blocks, garbage collection, logs, and disk growth.
---

# Why XTDB storage grows (XTDB 2.x)

This router directs XTDB 2.x storage, history, write-path, and garbage-collection tasks to the reference file that covers each topic, with that file's citations.
For disk-growth diagnosis, most real cases have more than one cause, so check every branch under `Sort the growth`, not only the first that fits.

## Core invariants

- **Verify the project's XTDB version first:** check `com.xtdb/xtdb-api` / `com.xtdb/xtdb-core` or the `ghcr.io/xtdb/xtdb` image tag against the footnotes in `references/` before applying any claim.
- **Every put or patch stores a whole document version:** even an identical put adds a new version; split high-churn volatile fields into a separate table sharing `:xt/id` and join on `:xt/id` with matching temporal filters.
- **Distinguish `delete-docs` from `erase-docs`:** `delete-docs` hides the current version while preserving full history, whereas `erase-docs` removes an id across all valid and system time in queries and frees compacted disk space only after compaction and GC run.
- **Know what GC deletes and what it never deletes:** GC runs at block boundaries (not on `approxRunInterval`) and deletes superseded level-1+ tries and old block files, but never deletes level-0 tries, source/replica logs, or detached databases' storage.
- **Account for idle replica-log growth and disk caches:** every read-write database leader appends no-op records to its replica log even with zero client writes, and remote-storage disk caches default to `0.75` of filesystem capacity (`diskCache.maxSizeRatio`).
- **Check every branch of `Sort the growth`:** real growth cases commonly combine version churn, GC/compaction settings, log retention, and cache sizing.

## Route by task

| Task | Reference |
| --- | --- |
| Reading row history, `:system-time`, or `delete-docs`/`erase-docs` | [erase-and-history.md](references/erase-and-history.md) |
| Splitting volatile fields or designing schemas for history cost (`unify`) | [history-cost-design.md](references/history-cost-design.md) |
| Configuring `rowsPerBlock`, `flushDuration`, `DETACH DATABASE`, or write-path lag | [write-path.md](references/write-path.md) |
| Configuring `garbageCollector`, `:approx-run-interval`, or disk-growth GC | [storage-gc.md](references/storage-gc.md) |

## Sort the growth

1. **Is it new versions?**
   Do writes repeat unchanged documents, or rewrite a large document to change a few fields?
   Read [erase-and-history.md](references/erase-and-history.md) for what each write keeps in history, and [history-cost-design.md](references/history-cost-design.md) for splitting volatile fields into their own table.
2. **Is it files the collector hasn't deleted, or never will?**
   Is the garbage collector on, and what are `blocksToKeep` and `garbageLifetime`?
   Is compaction running?
   Read [storage-gc.md](references/storage-gc.md), and [write-path.md](references/write-path.md) for what a block and a level-0 file are.
   Is the growth in the disk cache's directory, or in a database that was detached?
   Read [storage-gc.md](references/storage-gc.md) for both.
3. **Is it the logs?**
   Is the growth in the source or replica log, a local `LOG` or `REPLICA_LOG` file or a Kafka topic, not the object store?
   Does it grow while the node takes no writes?
   Read [storage-gc.md](references/storage-gc.md), which covers what deletes the logs, what the replica log takes with no writes, and Kafka's retention.
4. **Is it data that should have been erased?**
   Was the data deleted rather than erased, or erased but still on disk?
   Read [erase-and-history.md](references/erase-and-history.md) for delete against erase, and [storage-gc.md](references/storage-gc.md) for when erased data leaves disk.

Answer from the reference files, with their footnotes, not from memory.

## References

- [erase-and-history.md](references/erase-and-history.md): what each put, patch, delete and erase keeps in history, reading history, and setting `:system-time`.
- [history-cost-design.md](references/history-cost-design.md): splitting volatile fields into their own table so history grows more slowly.
- [storage-gc.md](references/storage-gc.md): what the garbage collector deletes and never deletes, the logs, caches, detached databases, and erased data on disk.
- [write-path.md](references/write-path.md): how writes reach storage, what a block and a level-0 file are, and what each block writes.

## Related skills

When one of these applies and it's in your skill listing, load it without asking.
If it isn't in your listing, tell the user which skill is missing and ask whether to install it from the same collection this skill came from; don't apply it from memory.

- `xtdb-clojure`: writing XTQL queries, migrating XTDB 1 Clojure code to 2.x, and running an embedded XTDB 2.x node.
