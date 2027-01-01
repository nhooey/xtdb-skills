#!/usr/bin/env bb
;; Synchronize `citena/ledgers/*.yaml` and `eval-*` experiment witness
;; `artifact_hashes` in `citena/sources.yaml` from `evals/*/examples.edn` and
;; `evals/*/releases.edn`.
;;
;;   bb scripts/sync_ledgers.clj [--check]
;;
;; With `--check`, verifies that every observation ledger entry and experiment
;; witness matches the current eval suites on disk and exits 1 on drift.

(ns sync-ledgers
  (:require [babashka.fs :as fs]
            [clj-yaml.core :as yaml]
            [clojure.edn :as edn]
            [clojure.string :as str])
  (:import [java.security MessageDigest]))

(defn sha256-bytes
  [^bytes bs]
  (let [md (MessageDigest/getInstance "SHA-256")]
    (.update md bs)
    (str "sha256:" (apply str (map #(format "%02x" (bit-and % 0xff)) (.digest md))))))

(defn sha256-file
  [path]
  (sha256-bytes (fs/read-all-bytes path)))

(defn continuous-pass-since
  "Earliest tag of the trailing contiguous `:pass` suffix in `history`
  (`[[tag status] ...]`), or `nil` when the latest tag did not pass."
  [history]
  (first (last (take-while #(= :pass (second %)) (reverse history)))))

(defn load-suite-facts
  "Read `evals/<suite>/{examples,releases}.edn` for every suite directory under
  `evals/` into `{suite {:examples #{...} :results {...} :hashes {...}}}`."
  [root]
  (let [evals-dir (fs/path root "evals")]
    (into (sorted-map)
          (for [dir (sort (fs/list-dir evals-dir))
                :when (fs/directory? dir)
                :let [ex-file (fs/path dir "examples.edn")
                      rel-file (fs/path dir "releases.edn")]
                :when (and (fs/exists? ex-file) (fs/exists? rel-file))
                :let [suite (fs/file-name dir)
                      ex-rel (str "evals/" suite "/examples.edn")
                      rel-rel (str "evals/" suite "/releases.edn")
                      ex-data (edn/read-string {:default (fn [_ v] v)} (slurp (str ex-file)))
                      rel-data (edn/read-string (slurp (str rel-file)))]]
            [suite {:examples (set (map :id (:example ex-data)))
                    :results (:results rel-data)
                    :hashes (sorted-map ex-rel (sha256-file ex-file)
                                        rel-rel (sha256-file rel-file))}]))))

(defn expected-ledger-entry
  "Compute the updated string-keyed ledger `entry` against `suite-facts`,
  returning `{:entry updated :errors [...]}`."
  [entry suite-facts]
  (let [suite (get-in entry ["details" "suite"])
        example (or (get-in entry ["details" "example"]) (get entry "subject"))
        facts (get suite-facts suite)]
    (cond
      (nil? facts)
      {:entry entry
       :errors [(str (get entry "id") ": unknown eval suite " (pr-str suite))]}

      (not (contains? (:examples facts) example))
      {:entry entry
       :errors [(str (get entry "id") ": example " (pr-str example) " missing from evals/" suite "/examples.edn")]}

      :else
      (let [since (continuous-pass-since (get (:results facts) example))
            updated (cond-> (assoc entry "artifact_hashes" (:hashes facts))
                      since (assoc "release_range" {"since" since})
                      (nil? since) (dissoc "release_range"))]
        {:entry updated :errors []}))))

(defn expected-sources
  "Return `{:sources updated :diffs [...]}` with every `eval-*` experiment
  witness updated to the current `suite-facts` `artifact_hashes`."
  [sources-doc suite-facts]
  (reduce-kv
   (fn [acc sid entry]
     (let [w (get entry "witness")
           exp-id (get w "experiment_id")]
       (if (and (= "experiment" (get w "kind")) (contains? suite-facts exp-id))
         (let [expected-hashes (get-in suite-facts [exp-id :hashes])
               actual-hashes (get w "artifact_hashes")
               changed? (not= expected-hashes actual-hashes)]
           (cond-> (assoc-in acc [:sources "sources" sid "witness" "artifact_hashes"] expected-hashes)
             changed? (update :diffs conj (str "sources." sid ".witness.artifact_hashes"))))
         acc)))
   {:sources sources-doc :diffs []}
   (get sources-doc "sources")))

(defn check-or-sync!
  [root check?]
  (let [suite-facts (load-suite-facts root)
        citena-dir (fs/path root "citena")
        sources-path (fs/path citena-dir "sources.yaml")
        sources-doc (yaml/parse-string (slurp (str sources-path)) :keywords false)
        {:keys [sources diffs]} (expected-sources sources-doc suite-facts)
        ledger-paths (sort (fs/glob (fs/path citena-dir "ledgers") "*.yaml"))
        ledger-results
        (doall
         (for [lp ledger-paths
               :let [doc (yaml/parse-string (slurp (str lp)) :keywords false)
                     checked (mapv #(expected-ledger-entry % suite-facts) (get doc "entries"))
                     errs (vec (mapcat :errors checked))
                     new-entries (mapv :entry checked)
                     changed? (not= (vec (get doc "entries")) new-entries)]]
           {:path lp
            :rel (str (fs/relativize root lp))
            :doc (assoc doc "entries" new-entries)
            :errors errs
            :changed? changed?}))
        all-errors (vec (mapcat :errors ledger-results))
        changed-files (cond-> (vec (keep #(when (:changed? %) (:rel %)) ledger-results))
                        (seq diffs) (conj "citena/sources.yaml"))]
    (cond
      (seq all-errors)
      (do
        (binding [*out* *err*]
          (doseq [e all-errors]
            (println "sync-ledgers error:" e)))
        1)

      check?
      (if (seq changed-files)
        (do
          (binding [*out* *err*]
            (println "sync-ledgers: out of date:" (str/join ", " changed-files)))
          1)
        (do
          (println "sync-ledgers: OK")
          0))

      :else
      (do
        (when (seq diffs)
          (spit (str sources-path)
                (yaml/generate-string sources :dumper-options {:flow-style :block}))
          (println "updated citena/sources.yaml"))
        (doseq [{:keys [path rel doc changed?]} ledger-results
                :when changed?]
          (spit (str path)
                (yaml/generate-string doc :dumper-options {:flow-style :block}))
          (println "updated" rel))
        (when (empty? changed-files)
          (println "sync-ledgers: already up to date"))
        0))))

(defn -main
  [args]
  (let [root (str (fs/parent (fs/parent (fs/absolutize *file*))))
        check? (boolean (some #{"--check"} args))
        unknown (remove #{"--check"} args)]
    (if (seq unknown)
      (do
        (binding [*out* *err*]
          (println "usage: bb scripts/sync_ledgers.clj [--check]"))
        2)
      (check-or-sync! root check?))))

(when (= *file* (System/getProperty "babashka.file"))
  (System/exit (-main *command-line-args*)))
