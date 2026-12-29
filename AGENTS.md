# xtdb-skills

Agent skills for XTDB 2.x, built and installed through the Nix flake.

## Rules

- **No SQL and no Python in this repository.**
  Scripts are Babashka; code that talks to XTDB is Clojure through the XTDB client (`xt/q` with XTQL data, `xt/submit-tx` with `:put-docs` ops); data files are EDN for eval suites and YAML 1.2 for the `citena/` catalog, except where Nix must read them (JSON).
  Skills cover XTQL and XTDB 2.x only, not XTDB's SQL, so every example and eval runs XTQL through the client the skills teach.
  The one exception is a conditional write's guard: an `[:sql "ASSERT [NOT] EXISTS (XTQL ($$ … $$, ?))" args]` op whose predicate is an XTQL query, since nothing else checks a query inside a transaction.
- **Every claim in a skill carries a footnote backed by `citena/`.**
  Upstream source spans are pinned in `citena/sources.yaml` and `citena/ir.yaml` against offline snapshots in `citena/snapshots/`, and live-node observations are recorded in `citena/ledgers/*.yaml` backed by `evals/*/examples.edn` and `evals/*/releases.edn`.
  Run `citena verify --strict --public-only --target-release v2.2.0 --full-audit` (or `xtdb-skills verify`) and `bb test` after editing a skill or eval suite: `nix flake check` fails while the footnotes, `citena/` catalog, snapshots, or observation ledgers disagree.
- **Keep footnotes actionable and provenance out of `SKILL.md`.**
  A footnote holds only what an agent using the skill can act on: where the claim was read, or what it was observed on and since which tag.
  What backs it—snapshots, hashes, examples, expected results, and per-tag release matrices—stays in `citena/` and `evals/`, never in `SKILL.md`.
