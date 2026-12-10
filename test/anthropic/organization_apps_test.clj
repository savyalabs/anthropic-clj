(ns anthropic.organization-apps-test
  (:require [anthropic.organization :as organization]
            [anthropic.organization-test-support :as support]
            [clojure.test :refer [deftest is]]))

(def ^:private apps "com.anthropic.services.blocking.beta.organization.AppService")
(def ^:private projects "com.anthropic.services.blocking.beta.organization.apps.ProjectService")
(def ^:private tags "com.anthropic.services.blocking.beta.organization.apps.projects.TagService")
(def ^:private project-tag-keys "com.anthropic.services.blocking.beta.organization.apps.ProjectTagKeyService")
(def ^:private values "com.anthropic.services.blocking.beta.organization.apps.projecttagkeys.ValueService")

(defn- invoke-public [sym & args]
  (if-let [f (ns-resolve (-> #'organization/get-organization meta :ns) sym)]
    (apply f args)
    ::missing-public-function))

(defn- project-tags []
  (support/from-json
   "com.anthropic.models.beta.organization.apps.projects.tags.BetaProjectTags"
   {"claude_project_id" "proj_1"
    "tags" {"environment" "production" "team" "ml"}}))

(defn- tag-key []
  (support/from-json
   "com.anthropic.models.beta.organization.apps.projecttagkeys.BetaProjectTagKey"
   {"id" "ptk_1" "allow_any_value" false "created_at" "2026-12-10T00:00:00Z"
    "key" "environment"}))

(defn- tag-value []
  (support/from-json
   "com.anthropic.models.beta.organization.apps.projecttagkeys.values.BetaProjectTagValue"
   {"project_tag_key_id" "ptk_1" "value" "production"
    "created_at" "2026-12-10T00:00:00Z"}))

(deftest project-tag-admin-operations-round-trip
  (let [[get-result get-params]
        (support/exercise-path! :apps [apps projects] tags (project-tags)
                                #(invoke-public 'get-project-tags % "proj_1" {:betas ["apps-test"]}))
        [update-result update-params]
        (support/exercise-path! :apps [apps projects] tags (project-tags)
                                #(invoke-public 'update-project-tags % "proj_1"
                                                {:tags {"environment" "production" "team" "ml"}
                                                 :betas ["apps-test"]}))
        [keys-result keys-params]
        (support/exercise-path-list! :apps [apps] project-tag-keys
                                     "com.anthropic.models.beta.organization.apps.projecttagkeys.ProjectTagKeyListPage"
                                     "com.anthropic.models.beta.organization.apps.projecttagkeys.ProjectTagKeyListPageResponse"
                                     [(tag-key) (tag-key)]
                                     #(invoke-public 'list-project-tag-keys %
                                                     {:include-archived true :limit 2 :page "keys-page"
                                                      :betas ["apps-test"]}))
        [key-result key-params]
        (support/exercise-path! :apps [apps] project-tag-keys (tag-key)
                                #(invoke-public 'get-project-tag-key % "ptk_1" {:betas ["apps-test"]}))
        [values-result values-params]
        (support/exercise-path-list! :apps [apps project-tag-keys] values
                                     "com.anthropic.models.beta.organization.apps.projecttagkeys.values.ValueListPage"
                                     "com.anthropic.models.beta.organization.apps.projecttagkeys.values.ValueListPageResponse"
                                     [(tag-value) (tag-value)]
                                     #(invoke-public 'list-project-tag-values % "ptk_1"
                                                     {:include-archived true :limit 2 :page "values-page"
                                                      :prefix "prod" :betas ["apps-test"]}))
        [value-result value-params]
        (support/exercise-path! :apps [apps project-tag-keys] values (tag-value)
                                #(invoke-public 'create-project-tag-value % "ptk_1" "production"
                                                {:betas ["apps-test"]}))]
    (is (= {:claude-project-id "proj_1"
            :tags {:environment "production" :team "ml"}}
           get-result))
    (is (= get-result update-result))
    (is (= [{:id "ptk_1" :allow-any-value false :created-at "2026-12-10T00:00:00Z"
             :key "environment"}
            {:id "ptk_1" :allow-any-value false :created-at "2026-12-10T00:00:00Z"
             :key "environment"}]
           keys-result))
    (is (= {:id "ptk_1" :allow-any-value false :created-at "2026-12-10T00:00:00Z"
            :key "environment"}
           key-result))
    (is (= [{:project-tag-key-id "ptk_1" :value "production"
             :created-at "2026-12-10T00:00:00Z"}
            {:project-tag-key-id "ptk_1" :value "production"
             :created-at "2026-12-10T00:00:00Z"}]
           values-result))
    (is (= {:project-tag-key-id "ptk_1" :value "production"
            :created-at "2026-12-10T00:00:00Z"}
           value-result))
    (when-not (= ::missing-public-function get-result)
      (is (= "proj_1" (.orElse (.claudeProjectId get-params) nil)))
      (doseq [params [get-params update-params keys-params key-params values-params value-params]]
        (is (= "apps_test" (.asString (first (.orElse (.betas params) nil))))))
      (is (= "proj_1" (.orElse (.claudeProjectId update-params) nil)))
      (is (= {"environment" "production" "team" "ml"}
             (into {} (map (fn [[k v]] [k (str v)])
                           (._additionalProperties (.tags update-params))))))
      (is (= true (.orElse (.includeArchived keys-params) nil)))
      (is (= 2 (.orElse (.limit keys-params) nil)))
      (is (= "keys-page" (.orElse (.page keys-params) nil)))
      (is (= "ptk_1" (.orElse (.projectTagKeyId key-params) nil)))
      (is (= "ptk_1" (.orElse (.projectTagKeyId values-params) nil)))
      (is (= true (.orElse (.includeArchived values-params) nil)))
      (is (= 2 (.orElse (.limit values-params) nil)))
      (is (= "values-page" (.orElse (.page values-params) nil)))
      (is (= "prod" (.orElse (.prefix values-params) nil)))
      (is (= "ptk_1" (.orElse (.projectTagKeyId value-params) nil)))
      (is (= "production" (.value value-params))))))
