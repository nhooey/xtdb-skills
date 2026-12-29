#!/usr/bin/env bb
;; xtdb-skills: the repository's commands, one tool with a command per job.
;;
;;   xtdb-skills test                              unit tests (no XTDB, Docker or network)
;;   xtdb-skills verify [--target-release v2.2.0]  offline citena citation and ledger audit
;;   xtdb-skills sync-ledgers [--check]            sync citena/ledgers/*.yaml from evals/
;;   xtdb-skills node start|stop                   the eval's XTDB container
;;   xtdb-skills eval seed|prompt|score|examples|storage SUITE...
;;   xtdb-skills releases SUITE... [--storage] [--tags REGEX]
;;   xtdb-skills drift [--to TAG] [--report FILE] [--log-url URL]
;;
;; Every command takes --help. It runs from the checkout holding the current
;; directory, so the dev shell and `nix run .#xtdb-skills` act on the same
;; files. Each command except `drift` builds one process plan, a pure value
;; that --dry-run prints instead of running.
;;
;; Exit status: 0 success, 1 failure (or, for `drift`, a cited span
;; differs), 2 bad usage, 3 `citena` or `git` itself failed.

(ns xtdb-skills
  (:require [babashka.cli :as cli]
            [babashka.fs :as fs]
            [babashka.process :as p]
            [cheshire.core :as json]
            [clj-yaml.core :as yaml]
            [clojure.edn :as edn]
            [clojure.string :as str]))

;; ---------------------------------------------------------------------------
;; The commands, as data: usage, help and options for each.

(def default-port 15432)
(def default-target-release "v2.2.0")
(def container "xtdb-eval")
(def xtdb-repo-url "https://github.com/xtdb/xtdb.git")
(def tag-re #"^v(2\.\d+\.\d+)(?:-((?:beta|rc)\d+(?:\.\d+)?))?$")

(def port-opt {:port {:desc "Host port of the eval's XTDB node (default: XTDB_PORT, else 15432)" :coerce :long}})
(def dry-run-opt {:dry-run {:desc "Print the command instead of running it" :coerce :boolean}})

(def commands
  {["test"]
   {:usage "xtdb-skills test"
    :summary "Run the unit tests"
    :help "Run the unit tests: the eval's pure parts, the release script's tag
ordering and merging, this tool's plans, skill layout, and footnote-to-citena
parity. None needs XTDB, Docker or the network; `nix flake check` runs them too."
    :spec dry-run-opt}

   ["verify"]
   {:usage "xtdb-skills verify [--target-release v2.2.0]"
    :summary "Run offline citena verification across citations and ledgers"
    :help "Run `citena verify --strict --public-only --full-audit` against
citena/ and citena/snapshots/ with zero network I/O."
    :spec (merge dry-run-opt
                 {:target-release {:desc "XTDB release tag for ledger release_range checks (default: v2.2.0)"}})}

   ["sync-ledgers"]
   {:usage "xtdb-skills sync-ledgers [--check]"
    :summary "Sync citena/ledgers/*.yaml from evals/*/releases.edn"
    :help "Update citena/ledgers/*.yaml and experiment witness artifact_hashes
in citena/sources.yaml from evals/*/examples.edn and evals/*/releases.edn.
Pass --check to fail if any ledger or witness hash is out of date."
    :spec (merge dry-run-opt
                 {:check {:desc "Verify ledgers are up to date without writing" :coerce :boolean}})}

   ["node" "start"]
   {:usage "xtdb-skills node start [--port 15432] [--version 2.2.0]"
    :summary "Start the eval's XTDB node in Docker"
    :help "Start the eval's XTDB node in Docker, as container `xtdb-eval`, at the
version evals/deps.edn pins for the client unless --version names another."
    :spec (merge port-opt dry-run-opt
                 {:version {:desc "XTDB image tag (default: evals/deps.edn's xtdb-api version)"}})}

   ["node" "stop"]
   {:usage "xtdb-skills node stop"
    :summary "Stop the eval's XTDB node"
    :help "Stop the eval's XTDB container, which removes it."
    :spec dry-run-opt}

   ["eval" "seed"]
   {:usage "xtdb-skills eval seed SUITE [--port 15432]"
    :summary "Load a suite's seed.edn into the node"
    :help "Submit SUITE/seed.edn, the suite's fixture, to the eval's node."
    :args [1 1] :spec (merge port-opt dry-run-opt)}

   ["eval" "prompt"]
   {:usage "xtdb-skills eval prompt SUITE"
    :summary "Print a suite's task sheet"
    :help "Print SUITE/tasks.edn as the task sheet an answerer gets."
    :args [1 1] :spec dry-run-opt}

   ["eval" "score"]
   {:usage "xtdb-skills eval score SUITE ANSWERS.edn... [--port 15432]"
    :summary "Score answer files against a suite's tasks"
    :help "Score answer files, each a map of task id to query string, against
SUITE/tasks.edn on the eval's node."
    :args [2 nil] :spec (merge port-opt dry-run-opt)}

   ["eval" "examples"]
   {:usage "xtdb-skills eval examples SUITE... [--port 15432]"
    :summary "Run suites' examples on the node"
    :help "Run each suite's examples.edn on the eval's node."
    :args [1 nil] :spec (merge port-opt dry-run-opt)}

   ["eval" "storage"]
   {:usage "xtdb-skills eval storage SUITE [ID...]"
    :summary "Run a suite's storage checks on nodes of its own"
    :help "Run SUITE's storage checks, or only the examples named, on nodes of
their own. xtdb-storage-gc and xtdb-write-path need Docker."
    :args [1 nil] :spec dry-run-opt}

   ["releases"]
   {:usage "xtdb-skills releases SUITE... [--storage] [--tags REGEX] [--port 15432]"
    :summary "Run suites on every XTDB 2.x tag, write releases.edn"
    :help "Run suites against every XTDB 2.x tag with an image and a client on
Maven Central, and write evals/SUITE/releases.edn, which `xtdb-skills
sync-ledgers` projects into citena/ledgers/*.yaml. --tags narrows the tags and
merges into the file."
    :args [1 nil]
    :spec (merge port-opt dry-run-opt
                 {:storage {:desc "Run the storage suites instead of the examples" :coerce :boolean}
                  :tags {:desc "Only the tags this regex finds"}})}

   ["drift"]
   {:usage "xtdb-skills drift [--to latest] [--report FILE] [--log-url URL]"
    :summary "Check citena citations against a newer xtdb/xtdb tag"
    :help "Run `citena drift` against xtdb/xtdb at --to (default: latest 2.x tag)
for every primary xtdb/xtdb source in citena/sources.yaml, printing drifted
citations and diffs. --report writes an issue body cut to fit GitHub's limit.
Exits 1 when any cited span drifts."
    :args [0 0]
    :spec {:to {:desc "XTDB tag to compare against" :default "latest"}
           :report {:desc "Write the issue body here"}
           :log-url {:desc "Link the issue body gives for the full diffs"}}}})

(def groups
  {["node"] "The eval's XTDB node in Docker."
   ["eval"] "The skill evals, run from evals/ with the XTDB client."})

;; ---------------------------------------------------------------------------
;; Pure core: parsing, plans and the drift report.

(defn parse
  "What `args` asks for: {:help path}, {:error msg path}, or {:command path
  :opts opts :args positional}."
  [args]
  (let [[path cmd] (or (some (fn [n] (let [path (vec (take n args))]
                                       (when-let [cmd (commands path)] [path cmd])))
                             [2 1])
                       [nil nil])
        prefix (vec (take 1 args))]
    (cond
      (or (empty? args) (#{"-h" "--help" "help"} (first args))) {:help []}
      (nil? cmd) (if (groups prefix)
                   (if (or (= 1 (count args)) (#{"-h" "--help"} (second args)))
                     {:help prefix}
                     {:error (str "unknown command: " (str/join " " (take 2 args))) :path prefix})
                   {:error (str "unknown command: " (first args)) :path []})
      :else
      (let [rest-args (drop (count path) args)]
        (if (some #{"-h" "--help"} rest-args)
          {:help path}
          (try
            (let [{:keys [opts args]} (cli/parse-args rest-args {:spec (:spec cmd) :restrict true})
                  [lo hi] (or (:args cmd) [0 0])
                  n (count args)]
              (if (or (< n lo) (and hi (> n hi)))
                {:error (str "expected " (if (= lo hi) lo (str lo (if hi (str " to " hi) " or more")))
                             " argument" (when (not= 1 (or hi lo)) "s") ", got " n)
                 :path path}
                {:command path :opts opts :args (vec args)}))
            (catch clojure.lang.ExceptionInfo e
              {:error (ex-message e) :path path})))))))

(defn help-text
  "Help for `path`: the tool's commands at [], a group's, or one command's
usage, help and options."
  [path]
  (if-let [cmd (commands path)]
    (str "Usage: " (:usage cmd) "\n\n" (:help cmd) "\n"
         (when (seq (:spec cmd))
           (str "\nOptions:\n" (cli/format-opts {:spec (:spec cmd)}) "\n")))
    (let [under (sort-by #(str/join " " %) (filter #(= path (vec (take (count path) %))) (keys commands)))]
      (str "Usage: xtdb-skills " (str/join " " (concat path ["<command>"])) " [options]\n\n"
           (or (groups path) "The xtdb-skills repository's commands.") "\n\nCommands:\n"
           (str/join "\n" (for [k under]
                            (format "  %-15s %s" (str/join " " k) (:summary (commands k)))))
           "\n\nRun any command with --help for its arguments and options.\n"))))

(defn client-version
  "The xtdb-api version in `deps-edn`, evals/deps.edn's text."
  [deps-edn]
  (get-in (edn/read-string deps-edn) [:deps 'com.xtdb/xtdb-api :mvn/version]))

(defn resolve-invocation
  "`parsed` with what the caller's shell supplies: for a command that takes
--port and wasn't given one, `env-port` (XTDB_PORT, which the eval and the
release script read too) or else 15432; and score's answer files resolved
against `cwd`, the caller's directory, since the eval runs from evals/."
  [{:keys [command] :as parsed} {:keys [cwd env-port]}]
  (cond-> parsed
    (contains? (:spec (commands command)) :port)
    (update-in [:opts :port] #(or % env-port default-port))

    (= ["eval" "score"] command)
    (update :args (fn [[suite & answers]]
                    (into [suite] (map #(str (fs/path cwd %))) answers)))))

(defn plan
  "The process `command` runs: {:cmd [...] :dir dir :env {...}}. `root` is
the checkout; `version` is the client version evals/deps.edn pins."
  [root version {:keys [command opts args]}]
  (let [evals (str (fs/path root "evals"))
        port-env (when (:port opts) {"XTDB_PORT" (str (:port opts))})]
    (case command
      ["test"] {:cmd ["bb" "test"] :dir root}
      ["verify"] {:cmd ["citena" "verify" "--strict" "--public-only"
                        "--target-release" (or (:target-release opts) default-target-release)
                        "--full-audit" "--format" "human"]
                  :dir root}
      ["sync-ledgers"] {:cmd (cond-> ["bb" (str (fs/path root "scripts" "sync-ledgers.clj"))]
                               (:check opts) (conj "--check"))
                        :dir root}
      ["node" "start"] {:cmd ["docker" "run" "-d" "--rm" "--name" container
                              "-p" (str (:port opts) ":5432")
                              (str "ghcr.io/xtdb/xtdb:" (or (:version opts) version))]
                        :dir root}
      ["node" "stop"] {:cmd ["docker" "stop" container] :dir root}
      ["releases"] {:cmd (cond-> (into ["bb" (str (fs/path root "scripts" "eval-releases.clj"))] args)
                           (:storage opts) (conj "--storage")
                           (:tags opts) (conj "--tags" (:tags opts)))
                    :dir root :env port-env}
      ;; every `eval` command
      {:cmd (into ["clojure" "-M:eval" (second command)] args) :dir evals :env port-env})))

(defn latest-2x-tag
  "Latest XTDB 2.x tag among `names` (given in creatordate order): sorted by
  numeric version, prereleases before releases, then original order."
  [names]
  (->> names
       (keep-indexed (fn [i t]
                       (when-let [[_ v pre] (re-matches tag-re t)]
                         {:tag t
                          :order [(mapv parse-long (str/split v #"\.")) (if pre 0 1) i]})))
       (sort-by :order)
       last
       :tag))

(defn format-drift-items
  "Group failed `citena drift` JSON result items by skill prefix
  (`xtdb-clojure:...` -> `skills/xtdb-clojure`) and render compact summary
  lines without raw unified diff hunks."
  [results]
  (let [failed (filter :failed results)
        skill-of (fn [cid]
                   (if (and cid (str/includes? cid ":"))
                     (str "skills/" (first (str/split cid #":" 2)))
                     "citena"))]
    (->> failed
         (group-by #(skill-of (:citation_id %)))
         (sort-by key)
         (mapv (fn [[skill items]]
                 [skill
                  (str/join "\n"
                            (for [item (sort-by :citation_id items)]
                              (str "  [" (:status item) "/" (:reason item) "] "
                                   (or (:citation_id item) (:source_id item))
                                   (when-let [p (:path item)] (str " (" p ")"))
                                   (when-let [m (:message item)] (str " — " m)))))])))))

(def report-limit
  "GitHub caps an issue body at 65,536 characters by its own count; stop
well short of it."
  50000)

(defn drift-report
  "The issue body for `drifted`, [[skill summary]...]: the steps to bump, a
link to the full diffs, then each skill's summary, cut at `report-limit` on a
line boundary with its code block closed."
  [drifted log-url]
  (let [body (str "A newer XTDB tag changes spans the skills cite. For each skill:\n\n"
                  "1. Update claims whose spans changed, refresh `citena/snapshots/`, and re-pin changed anchors in `citena/sources.yaml` and `citena/ir.yaml` via `citena pin`.\n"
                  "2. Move the eval to the same version: the `ghcr.io/xtdb/xtdb` image and the client in `evals/deps.edn`.\n"
                  "3. Re-run `xtdb-skills eval examples`, `xtdb-skills eval storage`, `xtdb-skills releases`, and `xtdb-skills sync-ledgers`, then run `nix flake check`.\n\n"
                  "The diffs of each changed span are in "
                  (if log-url (str "[the run's log](" log-url ")") "the run's log")
                  ", or from `xtdb-skills drift --to latest`.\n\n"
                  (str/join (for [[skill out] drifted]
                              (str "## " skill "\n\n```\n" out "\n```\n\n"))))]
    (if (<= (count body) report-limit)
      body
      (let [cut (subs body 0 report-limit)
            kept (subs cut 0 (inc (str/last-index-of cut "\n")))
            open? (odd? (count (re-seq #"(?m)^```" kept)))]
        (str kept
             (when open? "```\n")
             "\nCut at 50,000 characters; the whole report is in the run's log.\n")))))

;; ---------------------------------------------------------------------------
;; Shell: the checkout, running processes, printing and exiting.

(defn root
  "The checkout holding the current directory."
  []
  (let [{:keys [exit out]} (p/shell {:out :string :err :string :continue true}
                                    "git" "rev-parse" "--show-toplevel")
        dir (if (zero? exit) (str/trim out) (System/getenv "PRJ_ROOT"))]
    (when-not (and dir (fs/exists? (fs/path dir "skills")) (fs/exists? (fs/path dir "evals")))
      (binding [*out* *err*] (println "xtdb-skills: run it inside an xtdb-skills checkout"))
      (System/exit 1))
    dir))

(defn exec! [{:keys [cmd dir env]}]
  (:exit (apply p/shell {:dir dir :extra-env (or env {}) :continue true} cmd)))

(defn- fetch-xtdb-cache!
  []
  (let [git-dir (str (or (System/getenv "XDG_CACHE_HOME") (str (fs/home) "/.cache"))
                     "/xtdb-skills/github.com/xtdb/xtdb.git")]
    (when-not (fs/exists? git-dir)
      (fs/create-dirs (fs/parent git-dir))
      (p/shell {:out :string :err :string} "git" "init" "--bare" "--quiet" git-dir))
    (let [{:keys [exit err]} (p/shell {:out :string :err :string :continue true}
                                      "git" "--git-dir" git-dir "fetch" "--quiet" "--tags" "--force" xtdb-repo-url)]
      (when-not (zero? exit)
        (throw (ex-info (str "git fetch failed: " err) {:exit 3})))
      git-dir)))

(defn drift!
  [root {:keys [opts]}]
  (try
    (let [git-dir (fetch-xtdb-cache!)
          tag (if (= "latest" (:to opts))
                (let [{:keys [out]} (p/shell {:out :string}
                                             "git" "--git-dir" git-dir "for-each-ref"
                                             "--sort=creatordate" "--format=%(refname:short)" "refs/tags")]
                  (or (latest-2x-tag (str/split-lines out))
                      (throw (ex-info "no XTDB 2.x tags found" {:exit 3}))))
                (:to opts))
          sources-doc (yaml/parse-string (slurp (str (fs/path root "citena" "sources.yaml"))))
          primary-sources (for [[sid entry] (:sources sources-doc)
                                :when (= "xtdb-v2-2-0" (get-in entry [:witness :work_id]))]
                            [(name sid) (get-in entry [:witness :path])])
          tmp-dir (fs/create-temp-dir {:prefix "xtdb-skills-drift-"})]
      (try
        (doseq [rel (distinct (map second primary-sources))]
          (let [{:keys [exit out]} (p/shell {:out :bytes :err :string :continue true}
                                            "git" "--git-dir" git-dir "show" (str tag ":" rel))]
            (when (zero? exit)
              (let [target (fs/path tmp-dir rel)]
                (fs/create-dirs (fs/parent target))
                (fs/write-bytes target out)))))
        (let [source-flags (mapcat (fn [[sid _]] ["--source" (str sid "=" tmp-dir)]) primary-sources)
              {:keys [exit out err]} (apply p/shell {:dir root :out :string :err :string :continue true}
                                            "citena" "drift" "--no-strict" "--format" "json" source-flags)]
          (when-not (#{0 1} exit)
            (binding [*out* *err*] (println (str "citena drift failed: " err out)))
            3)
          (if (#{0 1} exit)
            (let [report (json/parse-string out true)
                  drifted (format-drift-items (:results report))]
              (println (str "xtdb/xtdb " tag ": "
                            "total=" (get-in report [:summary :total])
                            " fresh=" (get-in report [:summary :fresh])
                            " ambient_update=" (get-in report [:summary :ambient_update])
                            " context_drift=" (get-in report [:summary :context_drift])
                            " quote_drift=" (get-in report [:summary :quote_drift])
                            " failed=" (get-in report [:summary :failed])))
              (doseq [[skill summary] drifted]
                (println (str "\n" skill "\n" summary)))
              (doseq [item (:results report)
                      :when (and (:failed item) (get-in item [:diff :diff]))]
                (println (str "\n--- " (or (:citation_id item) (:source_id item)) "\n" (get-in item [:diff :diff]))))
              (when (:report opts)
                (spit (:report opts) (drift-report drifted (:log-url opts))))
              (if (seq drifted) 1 0))
            3))
        (finally
          (fs/delete-tree tmp-dir))))
    (catch clojure.lang.ExceptionInfo e
      (binding [*out* *err*] (println (str "xtdb-skills drift: " (ex-message e))))
      (or (:exit (ex-data e)) 3))))

(defn -main [args]
  (let [{:keys [help error command opts] :as parsed} (parse args)]
    (cond
      help (do (print (help-text help)) (flush) 0)
      error (do (binding [*out* *err*]
                  (println (str "xtdb-skills: " error))
                  (print (help-text (:path parsed))) (flush))
                2)
      (= ["drift"] command) (drift! (root) parsed)
      :else (let [r (root)
                  invocation (resolve-invocation
                              parsed
                              {:cwd (str (fs/cwd))
                               :env-port (some-> (System/getenv "XTDB_PORT") parse-long)})
                  pl (plan r (client-version (slurp (str (fs/path r "evals" "deps.edn")))) invocation)]
              (if (:dry-run opts)
                (do (println (str (when (seq (:env pl))
                                    (str (str/join " " (for [[k v] (:env pl)] (str k "=" v))) " "))
                                  (str/join " " (:cmd pl))
                                  "  (in " (:dir pl) ")"))
                    0)
                (if (zero? (exec! pl)) 0 1))))))

(when (= *file* (System/getProperty "babashka.file"))
  (System/exit (-main *command-line-args*)))
