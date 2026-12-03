# xtdb-skills

A collection of [Agent Skills](https://www.anthropic.com/engineering/agent-skills) for [XTDB](https://xtdb.com), compatible with Claude Code, Codex, Gemini CLI, Cursor, and the `npx skills` / `gh skill` CLIs.

## Install

```sh
# via npx
npx skills add nhooey/xtdb-skills

# via gh CLI extension
gh skill install nhooey/xtdb-skills

# manually
git clone https://github.com/nhooey/xtdb-skills.git
cp -r xtdb-skills/skills/* ~/.claude/skills/
```

This repo also works as a [Claude Code plugin marketplace](https://docs.claude.com/en/docs/claude-code/plugins). Add it with:

```sh
/plugin install xtdb-skills --marketplace nhooey/xtdb-skills   # Claude Code 2.1.275+
/plugin marketplace add nhooey/xtdb-skills                      # older versions, then /plugin install
```

### Install via Nix flake

The repo is also a Nix flake built with [`nhooey/agent-skills-nix`](https://github.com/nhooey/agent-skills-nix). The top-level flake aggregates every skill under `skills/`.

The default `nix run` is a **read-only preview** — it lists what would be installed and where, without touching your filesystem. To actually install, use the explicit `#install` app.

```sh
# Preview what would be installed (no side effects)
nix run github:nhooey/xtdb-skills -- --scope=personal

# Actually install
nix run github:nhooey/xtdb-skills#install -- --scope=personal   # into ~/.claude/skills/
nix run github:nhooey/xtdb-skills#install -- --scope=project    # into <project>/.claude/skills/

# Or build a derivation containing the skill files (no install side-effect)
nix build github:nhooey/xtdb-skills                             # all skills, symlinkJoined
```

Home Manager users can install the aggregate declaratively with `agent-skills-nix`'s `homeManagerModules.default`; see its README.

## Development

`nix develop` (or direnv) enters the `xtdb-skills` devShell. On startup it reconciles the skill set pinned in the `skills-devshell/` sub-flake, agent-skills-nixpkgs' `skill-collections` combination with no additions, into `.claude/skills/` at project scope, so those skills never become inputs of the root flake.

`nix fmt` formats with treefmt (nixfmt, shfmt, yamlfmt).

`xtdb-skills` (`scripts/xtdb-skills.clj`) runs the repository's commands; `xtdb-skills --help` lists them, and each takes `--help`, and every one but `drift` takes `--dry-run`. Outside the dev shell, `nix run .#xtdb-skills --` runs the same tool.

`xtdb-skills test` runs the unit tests, which need no XTDB, Docker or network. They cover:

- the eval's row comparison, private-table rewriting and skill-block parsing (`evals/src/xtdb_eval/compare.clj`, tested in `evals/test/`)
- the tag ordering and record merging in `scripts/eval-releases.clj`
- the `xtdb-skills` tool's argument parsing, the commands it plans and the drift issue it writes
- that each skill folder holds the skill its frontmatter names, every skill a skill names in backticks exists, and every eval suite points at its skill (`test/`)

`nix flake check` runs them as `checks.<system>.unit-tests`.

`menu` lists the dev shell's commands:

| Command | What it does |
| --- | --- |
| `xtdb-skills` | Run the unit tests, the evals and their XTDB node, the release sweep or the drift report (see [Measuring a skill](#measuring-a-skill)) |
| `check` | `nix flake check`, the same checks CI runs |
| `fmt` | `nix fmt` |
| `update-flake` | Update every flake input and rewrite `flake.lock` |
| `skill-citations` | Lock, verify or drift-check a skill's citations (see [Citing XTDB sources](#citing-xtdb-sources)) |
| `update-skills-devshell` | Bump the `skills-devshell/` sub-flake's lock, which pins agent-skills-nixpkgs' `skill-collections` combination |
| `reap-skills` | Remove every skill this dev shell installed into `.claude/skills/` |

## Skills in this repo

| Name | Description | Link |
| --- | --- | --- |
| xtdb-1-to-2 | What XTDB 1 offered that XTDB 2.x no longer has, and what to write instead: Datalog maps, rules, `or` and `not` clauses, the db value, history and speculative APIs, and transaction functions. | [skills/xtdb-1-to-2](skills/xtdb-1-to-2) |
| xtdb-embedded-node | Run XTDB 2.x in-process from Clojure: the node map, the JVM options it needs, turning off its servers, building an uberjar of xtdb-core, and storage across releases. | [skills/xtdb-embedded-node](skills/xtdb-embedded-node) |
| xtdb-erase-and-history | What put, patch, delete and erase keep in XTDB 2.x history, and how to drop a row's history but keep the row. | [skills/xtdb-erase-and-history](skills/xtdb-erase-and-history) |
| xtdb-history-cost-design | Split a document's volatile fields into their own table so history doesn't store the whole document per change. | [skills/xtdb-history-cost-design](skills/xtdb-history-cost-design) |
| xtdb-storage-gc | Tune XTDB 2.x's storage garbage collector, on by default since v2.2.0, and what it never deletes. | [skills/xtdb-storage-gc](skills/xtdb-storage-gc) |
| xtdb-storage-growth | Sort a question about XTDB 2.x storage growing into its causes, and load the skill for each. | [skills/xtdb-storage-growth](skills/xtdb-storage-growth) |
| xtdb-write-path | How a write reaches storage in XTDB 2.x: the source log, the live index, blocks, and the level-0 files each block writes. | [skills/xtdb-write-path](skills/xtdb-write-path) |
| xtdb-xtql-queries | Write, read and debug XTQL queries for XTDB 2.x. | [skills/xtdb-xtql-queries](skills/xtdb-xtql-queries) |

Each is pinned to XTDB v2.2.0, except `xtdb-storage-growth`, which holds no facts and only routes to the others. `xtdb-1-to-2` also cites 1.24.5, the last XTDB 1 release, for what XTDB 1 did.

## Citing XTDB sources

Every claim in a skill carries a footnote, of one of two kinds, so a new XTDB release can be checked against only the parts the skill relies on:

- **A span of the upstream docs or source at a Git tag.** `citations.edn` (written by hand) names the repo and tag, the paths to watch, and one `:cite` per footnote id with a path and an anchor: a Markdown `:heading`, the start of a top-level Clojure `:form`, or a unique `:line`. `citations.lock.json` (generated; JSON so Nix can read it) records the commit the tag resolved to, the hash of each cited file, and the lines and hash of each span.
- **A span of a second upstream**, for a claim about software XTDB depends on, such as Kafka's defaults. The `:cite` adds its own `:source`, a map like the top-level one (`{:repo "apache/kafka" :tag "4.0.0"}`). The lock records that source's commit and file hashes under `"sources"`, keyed `repo@tag`, and the footnote names the repo beside the tag. `drift` and `bump` move only the skill's own source; a second source stays at its tag until its `:source` is edited and the skill re-locked.
- **An observed result**, for behaviour no source states, such as a form XTDB silently ignores. An `:observed` entry names an example in the eval's `examples.edn`, which the eval re-runs against a live node; `:observed-on "XTDB"` makes its footnote read "Observed on XTDB …".

The dev shell's `skill-citations` command does the work. It comes from [`nhooey/skill-authoring-skills`](https://github.com/nhooey/skill-authoring-skills), a flake input, whose README documents it in full:

```sh
skill-citations lock   skills/<skill>                # resolve anchors, write the lock, regenerate footnotes
skill-citations verify skills/<skill>                # lock, footnotes and anchors agree at the pinned tag
skill-citations drift  skills/<skill> --to latest    # each citation unchanged / changed / moved / missing, with diffs
skill-citations bump   skills/<skill> --to <tag>     # move the pin after updating the passages drift named
skill-citations pairs  skills/<skill>                # each citing passage beside what it cites, for a reviewer
```

`nix flake check` runs `verify` for every skill with a lock, as `checks.<system>.citations-<skill>` from that flake's `lib.citationChecks`, fetching only the cited files at the locked commits. GitHub Actions runs it on every push to `master` and every pull request (`.github/workflows/ci.yml`).

Every Monday, `.github/workflows/citation-drift.yml` runs `xtdb-skills drift` through the flake's `xtdb-skills` app, which runs `skill-citations drift --to latest` for each skill, pre-release tags included. While any cited span differs, it keeps one open issue holding the latest report and the steps to bump. `drift` skips the observed footnotes, so a bump also moves the eval's XTDB image and client to the new version and re-runs `xtdb-skills eval examples` and `xtdb-skills eval storage`.

## Measuring a skill

A citation check proves a cited span is unchanged, not that the skill reads it correctly. `evals/` measures each skill against a real XTDB instead, with one suite directory per skill. It is Clojure and talks to the node through the XTDB client. Every suite has an `examples.edn` holding the expected result of every example in the skill plus the observations its footnotes cite; an example's `:setup` transactions run first, in tables private to that example. `xtdb-xtql-queries` also has `seed.edn`, its fixture as transactions, and `tasks.edn`, 60 tasks with their expected rows, 9 of the newest marked `:holdout` so no revision of the skill is tuned to them.

`xtdb-skills node start` runs the eval's node in Docker, at the version `evals/deps.edn` pins for the client (`--port` and `--version` change them), and `xtdb-skills node stop` removes it. The `xtdb-skills eval` commands run `evals/` against it, on port 15432 unless `--port` or `XTDB_PORT` names another:

| Command | What it does |
| --- | --- |
| `xtdb-skills eval seed SUITE` | Load the suite's `seed.edn` |
| `xtdb-skills eval prompt SUITE` | Print the task sheet an answerer gets |
| `xtdb-skills eval score SUITE ANSWERS.edn...` | Score answer files, each `{task-id query-string}` |
| `xtdb-skills eval examples SUITE...` | Run each suite's `examples.edn` |
| `xtdb-skills eval storage SUITE` | Run the storage checks: `xtdb-storage-gc` about 2 minutes, `xtdb-write-path` under one, both with Docker; `xtdb-embedded-node` about a minute, without |

`storage` starts nodes of its own. For `xtdb-storage-gc` it starts two, one with the garbage collector on and one with it off, writes the same rows to both, and compares their storage directories. For `xtdb-write-path` it starts one that cuts a block every 50 rows, writes in three steps, and lists the files each step leaves. For `xtdb-embedded-node` it starts nodes in its own JVM and in new ones, from Clojure node maps, and runs `clojure -M:uber` (`evals/src/xtdb_eval/uber.clj`), which builds uberjars of xtdb-core with tools.build in a JVM of its own. The `:eval` alias gives the JVM the options XTDB's docs give for an in-process node.

`xtdb-skills releases SUITE...` (`scripts/eval-releases.clj`) runs suites against every XTDB 2.x tag that has an image and a client on Maven Central, betas and release candidates included (`--storage` for the storage suites, `--tags REGEX` to narrow it), and writes `evals/SUITE/releases.edn`. `skill-citations lock` turns that, and each cited span's history across tags, into the footnotes: "unchanged since v2.0.0-beta7", "holds on every tag the eval ran since …", and "differs in" or "fails on" for later tags off that line. Each skill's "Versions" section tells the agent to check the project's XTDB version against them.

An example in `examples.edn` with `:tx` is a transaction that must fail with its `:expect-error`, and one with `:absent-vars` names client functions that must not resolve; `xtdb-1-to-2` uses both to show XTDB 2.2.0 rejecting XTDB 1 code.

Every ```` ```clojure ```` block in the skill is preceded by `<!-- xtql-example: id… -->`, one id per top-level form; `examples` fails on an unmarked block, so a new example can't go untested. `skill-citations pairs` feeds a reviewer who checks each claim against only what it cites. That catches misreadings, while running queries catches errors in the sources themselves, such as the docs' `exists`.

On 2026-10-31, fresh answerers took all 60 tasks, three runs per model, each run either from memory or with the skill as of `9d2be2c`. None could read other files or run queries. Their answer files and the scores are in [`evals/xtdb-xtql-queries/answers-2026-10-31/`](evals/xtdb-xtql-queries/answers-2026-10-31/):

| Model | From memory, per run | With the skill, per run | Held-out tasks, from memory | Held-out tasks, with the skill |
|---|---|---|---|---|
| Claude Opus 5.5 | 40, 40, 43 | 60, 60, 60 | 5, 5, 6 of 9 | 9, 9, 9 of 9 |
| Claude Sonnet 5.5 | 35, 40, 40 | 58, 60, 59 | 5, 5, 5 of 9 | 9, 9, 9 of 9 |
| Claude Haiku 5.5 | 26, 22, 34 | 48, 60, 60 | 3, 2, 5 of 9 | 6, 9, 9 of 9 |

Of the 15 misses with the skill, 12 were one Haiku run wrapping every `aggregate`'s specs in a vector, which the skill rules out: `aggregate` takes its specs as separate arguments, never in a vector. The other 3 were 2 extra returned columns and a call to `starts-with?`, which XTDB v2.2.0 rejects for two strings ("not applicable to types utf8 and utf8"). From memory, all 9 runs failed the subquery tasks t09, t10, t31–t37 and t40, the nested-field tasks t22, t33, t41–t43, the parameter task t49 and `pull` task t59.

## Adding a new skill

Each skill lives in its own folder under `skills/`, named with `lowercase-with-hyphens`. The folder must contain a `SKILL.md` whose YAML frontmatter `name` field matches the folder name.

```
skills/
└── my-skill/
    ├── SKILL.md          # required — frontmatter + instructions
    ├── references/       # optional — long-form docs
    └── scripts/          # optional — executable helpers
```

The frontmatter requires two fields:

```yaml
---
name: my-skill
description: What the skill does, and when the model should invoke it.
---
```

Write the `description` so an agent can decide whether to invoke the skill from that one line — describe both *what it does* and *when to use it*.

The top-level flake auto-discovers any subdirectory of `skills/` that contains a `SKILL.md`, so the aggregate package picks up new skills without further changes.

## License

[Apache-2.0](LICENSE)
