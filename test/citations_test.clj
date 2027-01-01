(ns citations-test
  "Offline parity checks between shipped skill footnotes, `citena/ir.yaml`,
  `citena/ledgers/*.yaml`, `citena/sources.yaml`, and `evals/*/releases.edn`."
  (:require [babashka.fs :as fs]
            [clj-yaml.core :as yaml]
            [clojure.string :as str]
            [clojure.test :refer [deftest is testing]]))

(def ^:private root (fs/parent (fs/parent (fs/absolutize *file*))))

(load-file (str (fs/path root "scripts" "sync_ledgers.clj")))

(def ^:private load-suite-facts (resolve 'sync-ledgers/load-suite-facts))
(def ^:private expected-ledger-entry (resolve 'sync-ledgers/expected-ledger-entry))
(def ^:private expected-sources (resolve 'sync-ledgers/expected-sources))

(defn- skill-footnotes
  [skill-dir]
  (let [md-files (sort (fs/glob skill-dir "**/*.md"))]
    (reduce (fn [{:keys [refs defs]} f]
              (let [text (slurp (str f))]
                {:refs (into refs (map second (re-seq #"\[\^([a-zA-Z0-9_-]+)\](?!:)" text)))
                 :defs (into defs (map second (re-seq #"(?m)^\[\^([a-zA-Z0-9_-]+)\]:" text)))}))
            {:refs #{} :defs #{}}
            md-files)))

(deftest no-legacy-skill-citation-files
  (is (empty? (fs/glob root "skills/**/citations.edn")))
  (is (empty? (fs/glob root "skills/**/citations.lock.json"))))

(deftest skill-footnotes-match-citena-ir
  (let [ir (yaml/parse-string (slurp (str (fs/path root "citena" "ir.yaml"))) :keywords false)
        sections (into {} (map (fn [n] [(get n "id") n])) (get ir "nodes"))
        skill-dirs (sort (fs/list-dir (fs/path root "skills") fs/directory?))]
    (is (seq skill-dirs))
    (doseq [dir skill-dirs
            :let [skill (fs/file-name dir)
                  prefix (str skill ":")
                  section (get sections skill)
                  {:keys [refs defs]} (skill-footnotes dir)
                  cite-ids (set (map (fn [c]
                                       (let [cid (get c "id")]
                                         (is (str/starts-with? cid prefix))
                                         (subs cid (count prefix))))
                                     (get section "citations")))
                  obs-ids (set (map #(get % "entry_id") (get section "children")))
                  declared (into cite-ids obs-ids)]]
      (testing skill
        (is (some? section) (str "missing IR section for " skill))
        (is (= refs defs) "footnote references and definitions must match")
        (is (= refs declared) "skill footnotes must match citena/ir.yaml 1:1")))))

(deftest observation-ledgers-and-witnesses-match-evals
  (let [suite-facts (load-suite-facts root)
        ir (yaml/parse-string (slurp (str (fs/path root "citena" "ir.yaml"))) :keywords false)
        sources-doc (yaml/parse-string (slurp (str (fs/path root "citena" "sources.yaml"))) :keywords false)
        {:keys [diffs]} (expected-sources sources-doc suite-facts)]
    (is (empty? diffs) (str "experiment witnesses out of date with evals/: " diffs))
    (doseq [section (get ir "nodes")
            :let [skill (get section "id")
                  ledger-file (fs/path root "citena" "ledgers" (str skill ".yaml"))]]
      (testing skill
        (is (fs/exists? ledger-file))
        (let [ledger (yaml/parse-string (slurp (str ledger-file)) :keywords false)
              ledger-ids (set (map #(get % "id") (get ledger "entries")))
              ir-obs-ids (set (map #(get % "entry_id") (get section "children")))]
          (is (= skill (get ledger "ledger_id")))
          (is (= ir-obs-ids ledger-ids))
          (doseq [entry (get ledger "entries")
                  :let [{:keys [errors] updated :entry} (expected-ledger-entry entry suite-facts)]]
            (testing (str skill "/" (get entry "id"))
              (is (empty? errors))
              (is (= updated entry)))))))))
