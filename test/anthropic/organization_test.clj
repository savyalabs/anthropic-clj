(ns anthropic.organization-test
  (:require [clojure.test :refer [deftest is testing]]
            [anthropic.organization]
            [anthropic.organization-test-support :as support])
  (:import
           (com.anthropic.models.organization.users OrganizationUser)
           (com.anthropic.models.organization OrganizationRole)
           (com.anthropic.models.organization.workspaces AllowedInferenceGeo
                                                              DataResidency
                                                              DataResidency$DefaultInferenceGeo
                                                              DataResidency$WorkspaceGeo
                                                              Workspace
                                                              Workspace$Tags
                                                              WorkspaceMember
                                                              WorkspaceRole)
           (com.anthropic.models.beta.organization.federation.rules BetaServiceAccountTarget
                                                                    BetaFederationRuleMatch)
           (java.time OffsetDateTime)
           (java.util Optional)))

(defn- private-fn [sym]
  (let [v (ns-resolve 'anthropic.organization sym)]
    (when v @v)))

(deftest analytics-user-activity-includes-claude-apps-tagged-request-count
  (let [obj->clj (private-fn 'obj->clj)
        mapper (com.anthropic.core.ObjectMappers/jsonMapper)
        activity {"chat_metrics" {"connectors_used_count" 0
                                               "distinct_artifacts_created_count" 0
                                               "distinct_projects_created_count" 0
                                               "message_count" 0}
                               "claude_code_metrics" {"core_metrics" {"acceptance_rate" 0
                                                                       "lines_added" 0
                                                                       "lines_deleted" 0
                                                                       "suggestion_events_count" 0}
                                                      "tool_actions" {"edit_tool_count" 0
                                                                      "notebook_edit_tool_count" 0
                                                                      "write_tool_count" 0}}
                               "cowork_metrics" {"action_count" 0
                                                 "artifacts_created_count" 0
                                                 "connectors_used_count" 0
                                                 "dispatch_turn_count" 0
                                                 "message_count" 0
                                                 "skills_used_count" 0}
                               "design_metrics" {"distinct_projects_created_count" 0
                                                 "message_count" 0}
                               "office_metrics" {}
                               "science_metrics" {"delegation_count" 0
                                                  "message_count" 0
                                                  "remote_compute_job_count" 0
                                                  "skills_used_count" 0}
                               "web_search_count" 0
                               "claude_apps_tagged_request_count" 7}]
    (doseq [activity-class
            [com.anthropic.models.organization.analytics.AnalyticsUserActivity
             com.anthropic.models.beta.organization.analytics.BetaAnalyticsUserActivity]]
      (is (= 7 (:claude-apps-tagged-request-count
                (obj->clj (.convertValue mapper activity activity-class))))))))

(deftest workspace-list-params-support-include-default
  (let [build-params (private-fn '->workspace-list-params)
        true-params (build-params {:include-default true})
        false-params (build-params {:include-default false})
        absent-params (build-params {})]
    (is (= true (.orElse (.includeDefault true-params) nil)))
    (is (= false (.orElse (.includeDefault false-params) nil)))
    (is (= nil (.orElse (.includeDefault absent-params) nil)))))

(deftest list-workspaces-filters-reach-stable-and-beta-params
  (let [build-params (private-fn '->workspace-list-params)
        beta-params (private-fn '->dynamic-params)
        params (build-params {:ids ["ws_1" "ws_2"] :user-profile-ids ["up_1" "up_2"]})
        beta (beta-params
              "com.anthropic.models.beta.organization.workspaces.WorkspaceListParams"
              {:ids ["ws_1" "ws_2"] :user-profile-ids ["up_1" "up_2"]})]
    (is (= ["ws_1" "ws_2"] (vec (.orElse (.ids params) nil))))
    (is (= ["ws_1" "ws_2"] (vec (.orElse (.ids beta) nil))))
    (is (= ["up_1" "up_2"] (vec (.orElse (.userProfileIds params) nil))))
    (is (= ["up_1" "up_2"] (vec (.orElse (.userProfileIds beta) nil))))))

(deftest academy-and-claude-tag-request-maps-reach-sdk-builders
  (let [build-params (private-fn '->dynamic-params)
        academy (build-params
                 "com.anthropic.models.organization.academy.enrollments.EnrollmentListParams"
                 {:limit 25 :page "next"})
        beta-academy (build-params
                      "com.anthropic.models.beta.organization.academy.enrollments.EnrollmentListParams"
                      {:limit 25 :page "next" :betas ["academy-2026-01-01"]})
        credential (build-params
                    "com.anthropic.models.beta.organization.claudetag.bundles.credentials.CredentialCreateParams"
                    {:bundle-id "bundle_1" :display-name "Example" :allowed-hosts ["api.example.com"]
                     :auth {:type :basic :username "user" :password "pass"}})]
    (is (= 25 (.orElse (.limit academy) nil)))
    (is (= "next" (.orElse (.page academy) nil)))
    (is (= 25 (.orElse (.limit beta-academy) nil)))
    (is (= ["academy-2026-01-01"]
           (mapv #(.asString %) (.orElse (.betas beta-academy) nil))))
    (is (= "bundle_1" (.orElse (.bundleId credential) nil)))
    (is (= "user" (.username (.asBasic (.auth credential)))))))

(deftest workspace-rate-limit-list-params-support-inherited-rates
  (let [build-params (private-fn '->workspace-rate-limit-list-params)]
    (is (some? build-params))
    (when build-params
      (let [params (build-params "ws_1" {:include-inherited true})]
        (is (true? (.orElse (.includeInherited params) false)))))))

(deftest compliance-settings-conversion
  (let [->params (private-fn '->compliance-update-params)
        convert (private-fn 'compliance-settings->map)
        ^com.anthropic.models.organization.compliancesettings.ComplianceSettingUpdateParams p
        (->params {:state :enabled})
        enabled (.build (com.anthropic.models.organization.compliancesettings.ComplianceSettingsStateEnabled/builder))
        response (-> (com.anthropic.models.organization.compliancesettings.OrganizationComplianceSettings/builder)
                     (.state (com.anthropic.models.organization.compliancesettings.ComplianceSettingsState/ofEnabled enabled))
                     (.build))]
    (is (.isEnabled (.state p)))
    (is (= {:state :enabled} (convert response)))
    (is (= {:state :disabled}
           (convert
            (-> (com.anthropic.models.organization.compliancesettings.OrganizationComplianceSettings/builder)
                (.state (com.anthropic.models.organization.compliancesettings.ComplianceSettingsState/ofDisabled
                         (.build (com.anthropic.models.organization.compliancesettings.ComplianceSettingsStateDisabled/builder))))
                (.build)))))))

;; ---- enum coercion --------------------------------------------------------

(deftest ->wire-produces-lower-snake
  (let [->wire (private-fn '->wire)]
    (is (= "primary_owner" (->wire :primary-owner)))
    (is (= "workspace_admin" (->wire :workspace-admin)))
    (is (= "admin" (->wire :admin)))))

(deftest check-enum!-accepts-and-rejects
  (let [check-enum! (private-fn 'check-enum!)
        roles (private-fn 'ws-roles)]
    (is (= :workspace-admin (check-enum! :workspace-admin roles :role)))
    (is (= :workspace-user (check-enum! "workspace_user" roles :role)) "coerces string to keyword")
    (is (thrown? clojure.lang.ExceptionInfo (check-enum! :nope roles :role)))
    (try (check-enum! :nope roles :role)
         (catch clojure.lang.ExceptionInfo e
           (is (= :invalid-enum-value (:anthropic/error (ex-data e))))))))

;; ---- federation target/match builders from maps ---------------------------

(deftest ->target-builds-from-map
  (let [->target (private-fn '->target)
        ^BetaServiceAccountTarget t (->target {:service-account-id "sa_1"
                                               :service-account-name "svc"})]
    (is (= "sa_1" (.serviceAccountId t)))
    (is (= "svc" (.orElse (.serviceAccountName t) nil)))))

(deftest ->target-passes-through-sdk-object
  (let [->target (private-fn '->target)
        obj (-> (BetaServiceAccountTarget/builder) (.serviceAccountId "sa_2") (.build))]
    (is (identical? obj (->target obj)) "an SDK target is used as-is")))

(deftest ->match-builds-scalars
  (let [->match (private-fn '->match)
        ^BetaFederationRuleMatch m (->match {:audience "aud" :condition "cond"
                                             :subject-prefix "pre"})]
    (is (= "aud" (.orElse (.audience m) nil)))
    (is (= "cond" (.orElse (.condition m) nil)))
    (is (= "pre" (.orElse (.subjectPrefix m) nil)))))

;; ---- response converters --------------------------------------------------

(deftest org-user->map-shape
  (let [conv (private-fn 'org-user->map)
        now (OffsetDateTime/parse "2026-08-26T00:00:00Z")
        u (-> (OrganizationUser/builder)
              (.id "user_1")
              (.addedAt now)
              (.email "a@b.c")
              (.name "Ada")
              (.role (OrganizationRole/of "primary_owner"))
              (.build))
        m (conv u)]
    (is (= "user_1" (:id m)))
    (is (= "a@b.c" (:email m)))
    (is (= "Ada" (:name m)))
    (is (= :primary-owner (:role m)) "wire enum decoded to kebab keyword")
    (is (string? (:added-at m)))))

(deftest workspace-member->map-shape
  (let [conv (private-fn 'workspace-member->map)
        wm (-> (WorkspaceMember/builder)
               (.userId "user_9")
               (.workspaceId "wrkspc_9")
               (.workspaceRole (WorkspaceRole/of "workspace_developer"))
               (.build))
        m (conv wm)]
    (is (= "user_9" (:user-id m)))
    (is (= "wrkspc_9" (:workspace-id m)))
    (is (= :workspace-developer (:workspace-role m)))))

(deftest workspace-data-residency-enums-are-keywords
  (let [convert (private-fn 'workspace->map)
        data-residency (-> (DataResidency/builder)
                           (.allowedInferenceGeosOfGeos
                            [(AllowedInferenceGeo/of "global")
                             (AllowedInferenceGeo/of "us")])
                           (.defaultInferenceGeo
                            (DataResidency$DefaultInferenceGeo/of "global"))
                           (.workspaceGeo (DataResidency$WorkspaceGeo/of "us"))
                           .build)
        workspace (-> (Workspace/builder)
                      (.id "wrkspc_1")
                      (.archivedAt (Optional/empty))
                      (.compartmentId "compartment_1")
                      (.createdAt (OffsetDateTime/parse "2026-09-16T00:00:00Z"))
                      (.dataResidency data-residency)
                      (.displayColor "#123456")
                      (.externalKeyId (Optional/empty))
                      (.name "US workspace")
                      (.tags (.build (Workspace$Tags/builder)))
                      (.userProfileId "usr_profile_1")
                      .build)]
    (is (= {:allowed-inference-geos [:global :us]
            :default-inference-geo :global
            :workspace-geo :us}
           (:data-residency (convert workspace))))))

(deftest rate-limit-group-roundtrips-through-custom-conversion
  (let [rate-limit->map (private-fn 'rate-limit->map)
        rate-limit (-> (com.anthropic.models.organization.ratelimits.OrganizationRateLimit/builder)
                       (.id "rl_1")
                       (.group (-> (com.anthropic.models.organization.ratelimits.OrganizationRateLimitModelGroup/builder)
                                   (.id "model-group-1")
                                   (.displayName "Claude models")
                                   (.build)))
                       (.limits [])
                       (.models [])
                       (.build))]
    (is (= {:id "model-group-1"
            :display-name "Claude models"
            :type "model-group"}
           (:group (rate-limit->map rate-limit))))))

;; ---- public surface -------------------------------------------------------

(deftest public-api-covers-every-service
  (testing "one idiomatic fn per Organization operation is present"
    (doseq [s '[get-organization
                get-org-user update-org-user list-org-users remove-org-user sign-out-org-user
                get-api-key update-api-key list-api-keys
                create-external-key get-external-key update-external-key
                list-external-keys delete-external-key validate-external-key
                create-invite get-invite list-invites delete-invite
                list-rate-limits
                create-service-account get-service-account update-service-account
                list-service-accounts archive-service-account
                add-service-account-workspace list-service-account-workspaces
                remove-service-account-workspace
                create-workspace get-workspace update-workspace list-workspaces
                archive-workspace
                get-workspace-member update-workspace-member list-workspace-members
                add-workspace-member remove-workspace-member
                list-workspace-rate-limits
                get-workspace-service-account update-workspace-service-account
                list-workspace-service-accounts add-workspace-service-account
                remove-workspace-service-account
                create-federation-issuer get-federation-issuer update-federation-issuer
                list-federation-issuers archive-federation-issuer
                create-federation-rule get-federation-rule update-federation-rule
                list-federation-rules archive-federation-rule
                add-federation-rule-workspace list-federation-rule-workspaces
                remove-federation-rule-workspace
                update-workspace-rate-limit update-beta-workspace-rate-limit
                create-beta-workspace get-beta-workspace update-beta-workspace
                list-beta-workspaces archive-beta-workspace
                list-analytics-projects list-analytics-usage list-analytics-cost
                get-project-tags update-project-tags list-project-tag-keys get-project-tag-key
                list-project-tag-values create-project-tag-value
                add-rbac-group-member list-rbac-group-members remove-rbac-group-member
                list-rbac-role-permissions list-effective-spend-limits
                list-spend-limit-increase-requests get-spend-limit-increase-request
                approve-spend-limit-increase-request deny-spend-limit-increase-request
                create-stable-plugin get-stable-plugin update-stable-plugin list-stable-plugins
                delete-stable-plugin create-stable-plugin-version get-stable-plugin-version
                list-stable-plugin-versions download-stable-plugin-version
                list-stable-plugin-shares update-stable-plugin-installation-setting
                list-stable-plugin-installation-settings remove-stable-plugin-installation-setting
                get-stable-plugin-marketplace update-stable-plugin-marketplace
                list-stable-plugin-marketplaces validate-stable-plugin-marketplace-archive
                validate-stable-plugin-marketplace-repository
                update-plugin-installation-setting
                list-academy-enrollments list-beta-academy-enrollments
                list-claude-tag-bundles create-claude-tag-bundle get-claude-tag-bundle update-claude-tag-bundle
                create-claude-tag-bundle-credential get-claude-tag-bundle-credential
                update-claude-tag-bundle-credential list-claude-tag-bundle-credentials
                delete-claude-tag-bundle-credential
                create-claude-tag-bundle-domain get-claude-tag-bundle-domain
                update-claude-tag-bundle-domain list-claude-tag-bundle-domains
                delete-claude-tag-bundle-domain
                create-claude-tag-bundle-target get-claude-tag-bundle-target
                list-claude-tag-bundle-targets delete-claude-tag-bundle-target
                create-claude-tag-slack-channel get-claude-tag-slack-channel
                list-claude-tag-slack-channels update-claude-tag-slack-channel
                delete-claude-tag-slack-channel
                list-claude-tag-slack-workspaces get-claude-tag-slack-workspace
                update-claude-tag-slack-workspace
                create-telemetry-destination get-telemetry-destination
                list-telemetry-destinations update-telemetry-destination
                delete-telemetry-destination test-telemetry-destination
                add-telemetry-destination-workspace list-telemetry-destination-workspaces
                remove-telemetry-destination-workspace
                create-webhook-endpoint get-webhook-endpoint list-webhook-endpoints
                update-webhook-endpoint delete-webhook-endpoint
                regenerate-webhook-signing-secret]]
      (is (ifn? (ns-resolve 'anthropic.organization s))
          (str s " must be a public fn")))))

(deftest get-rbac-group-round-trips-params-and-response
  (let [[result params]
        (support/exercise-single! :rbac-groups
                          "com.anthropic.services.blocking.organization.RbacGroupService"
                          "com.anthropic.models.organization.rbacgroups.RbacGroup"
                          #(anthropic.organization/get-rbac-group % "grp_42"))]
    (is (= "grp_42" (.orElse (.rbacGroupId params) nil)))
    (is (= "stub" (:id result)))
    (is (= :stub (:source-type result)))))

(deftest dynamic-static-call-picks-overload-by-argument-type
  ;; String/valueOf has eight one-arg overloads; getMethods order is unspecified,
  ;; so picking by arity alone returns a different one from run to run.
  (let [call #'anthropic.organization/dynamic-static-call]
    (is (= "ab" (call String "valueOf" (char-array "ab"))))
    (is (= "true" (call String "valueOf" true)))
    (is (re-find #"^java.lang.Object@" (call String "valueOf" (Object.))))))

(deftest sdk-3-19-organization-admin-params-preserve-every-field
  (let [->params (private-fn '->dynamic-params)
        connectors (->params "com.anthropic.models.beta.organization.connectors.ConnectorListParams"
                             {:created-at-gt "2026-01-01T00:00:00Z"
                              :created-at-gte "2026-01-02T00:00:00Z"
                              :created-at-lt "2026-01-03T00:00:00Z"
                              :created-at-lte "2026-01-04T00:00:00Z"
                              :directory-connector-ids ["dc_1"] :enabled false
                              :installation-source :admin :limit 10 :organization-id "org_1"
                              :page "page_1" :betas ["beta"]})
        approve (->params "com.anthropic.models.beta.organization.connectorrequests.ConnectorRequestApproveParams"
                           {:directory-connector-id "dc_1" :betas ["beta"]})
        block (->params "com.anthropic.models.beta.organization.connectorrequestblocks.ConnectorRequestBlockSetParams"
                         {:directory-connector-id "dc_1" :betas ["beta"]})
        allowlist (->params "com.anthropic.models.beta.organization.ipallowlist.IpAllowlistUpdateParams"
                             {:ip-ranges ["10.0.0.0/8"] :ip-ranges-version "v1" :betas ["beta"]})]
    (is (= false (.orElse (.enabled connectors) nil)))
    (is (= :admin (keyword (.asString (.orElse (.installationSource connectors) nil)))))
    (is (= "dc_1" (.orElse (.directoryConnectorId approve) nil)))
    (is (= "dc_1" (.orElse (.directoryConnectorId block) nil)))
    (is (= ["10.0.0.0/8"] (vec (.ipRanges allowlist))))
    (is (= "v1" (.ipRangesVersion allowlist)))))

(deftest sdk-3-19-organization-admin-operations-reach-sdk-services
  (let [connector-options {:created-at-gt "2026-01-01T00:00:00Z"
                           :created-at-gte "2026-01-02T00:00:00Z"
                           :created-at-lt "2026-01-03T00:00:00Z"
                           :created-at-lte "2026-01-04T00:00:00Z"
                           :directory-connector-ids ["dc_1"] :enabled false
                           :installation-source :admin :limit 10 :organization-id "org_1"
                           :page "page_1" :betas ["beta"]}
        [connectors connector-params]
        (support/exercise-path-list!
         :connectors []
         "com.anthropic.services.blocking.beta.organization.ConnectorService"
         "com.anthropic.models.beta.organization.connectors.ConnectorListPage"
         "com.anthropic.models.beta.organization.connectors.ConnectorListPageResponse"
         [(support/sdk-model "com.anthropic.models.beta.organization.connectors.BetaConnector")]
         #(anthropic.organization/list-connectors % connector-options))
        [connector retrieve-params]
        (support/exercise-path!
         :connectors [] "com.anthropic.services.blocking.beta.organization.ConnectorService"
         (support/sdk-model "com.anthropic.models.beta.organization.connectors.BetaConnector")
         #(anthropic.organization/get-connector % "con_1" {:organization-id "org_1" :betas ["beta"]}))
        [roles roles-params]
        (support/exercise-path-list!
         :connectors ["com.anthropic.services.blocking.beta.organization.ConnectorService"]
         "com.anthropic.services.blocking.beta.organization.connectors.RbacRoleService"
         "com.anthropic.models.beta.organization.connectors.rbacroles.RbacRoleListPage"
         "com.anthropic.models.beta.organization.connectors.rbacroles.RbacRoleListPageResponse"
         [(support/sdk-model "com.anthropic.models.beta.organization.connectors.rbacroles.BetaConnectorRbacRole")]
         #(anthropic.organization/list-connector-rbac-roles % "con_1" {:limit 10 :page "page_1" :betas ["beta"]}))]
    (is (= false (.orElse (.enabled connector-params) nil)))
    (is (= ["dc_1"] (vec (.orElse (.directoryConnectorIds connector-params) nil))))
    (is (= "con_1" (.orElse (.connectorId retrieve-params) nil)))
    (is (= "con_1" (.orElse (.connectorId roles-params) nil)))
    (is (map? (first connectors)))
    (is (keyword? (:installation-source (first connectors))))
    (is (map? connector))
    (is (keyword? (:permission (first roles))))))

(deftest sdk-3-19-connector-request-and-block-operations-reach-sdk-services
  (let [[requests request-list-params]
        (support/exercise-path-list!
         :connector-requests []
         "com.anthropic.services.blocking.beta.organization.ConnectorRequestService"
         "com.anthropic.models.beta.organization.connectorrequests.ConnectorRequestListPage"
         "com.anthropic.models.beta.organization.connectorrequests.ConnectorRequestListPageResponse"
         [(support/sdk-model "com.anthropic.models.beta.organization.connectorrequests.BetaConnectorRequest")]
         #(anthropic.organization/list-connector-requests % {:actor-ids ["usr_1"]
                                                              :directory-connector-ids ["dc_1"]
                                                              :status [:pending] :limit 10
                                                              :organization-id "org_1" :page "page_1" :betas ["beta"]}))
        [approved [approve-method [approve-id approve-params]]]
        (support/exercise-path-args!
         :connector-requests [] "com.anthropic.services.blocking.beta.organization.ConnectorRequestService"
         (support/sdk-model "com.anthropic.models.beta.organization.connectorrequests.BetaConnectorRequest")
         #(anthropic.organization/approve-connector-request % "cr_1" {:directory-connector-id "dc_1" :betas ["beta"]}))
        [denied [deny-method [deny-id deny-params]]]
        (support/exercise-path-args!
         :connector-requests [] "com.anthropic.services.blocking.beta.organization.ConnectorRequestService"
         (support/sdk-model "com.anthropic.models.beta.organization.connectorrequests.BetaConnectorRequest")
         #(anthropic.organization/deny-connector-request % "cr_1" {:directory-connector-id "dc_1" :block false :betas ["beta"]}))
        [requesters requester-params]
        (support/exercise-path-list!
         :connector-requests ["com.anthropic.services.blocking.beta.organization.ConnectorRequestService"]
         "com.anthropic.services.blocking.beta.organization.connectorrequests.RequesterService"
         "com.anthropic.models.beta.organization.connectorrequests.requesters.RequesterListPage"
         "com.anthropic.models.beta.organization.connectorrequests.requesters.RequesterListPageResponse"
         [(support/sdk-model "com.anthropic.models.beta.organization.connectorrequests.requesters.BetaConnectorRequestRequester")]
         #(anthropic.organization/list-connector-request-requesters % "dc_1" {:actor-ids ["usr_1"]
                                                                                :resolution-ids ["res_1"]
                                                                                :status [:pending] :limit 10
                                                                                :organization-id "org_1" :page "page_1" :betas ["beta"]}))
        [block [set-method [set-id block-params]]]
        (support/exercise-path-args!
         :connector-request-blocks [] "com.anthropic.services.blocking.beta.organization.ConnectorRequestBlockService"
         (support/sdk-model "com.anthropic.models.beta.organization.connectorrequestblocks.BetaConnectorRequestBlock")
         #(anthropic.organization/set-connector-request-block % "block_1" {:directory-connector-id "dc_1" :betas ["beta"]}))
        [deleted [delete-method [delete-id delete-params]]]
        (support/exercise-path-args!
         :connector-request-blocks [] "com.anthropic.services.blocking.beta.organization.ConnectorRequestBlockService"
         (support/sdk-model "com.anthropic.models.beta.organization.connectorrequestblocks.BetaDeletedConnectorRequestBlock")
         #(anthropic.organization/delete-connector-request-block % "block_1" {:directory-connector-id "dc_1" :betas ["beta"]}))]
    (is (= ["usr_1"] (vec (.orElse (.actorIds request-list-params) nil))))
    (is (= [:pending] (mapv #(keyword (.asString %)) (.orElse (.status request-list-params) nil))))
    (is (= ["approve" "cr_1"] [approve-method approve-id]))
    (is (= "dc_1" (.orElse (.directoryConnectorId approve-params) nil)))
    (is (= ["deny" "cr_1"] [deny-method deny-id]))
    (is (= false (.orElse (.block deny-params) nil)))
    (is (= ["res_1"] (vec (.orElse (.resolutionIds requester-params) nil))))
    (is (= ["set" "block_1"] [set-method set-id]))
    (is (= "dc_1" (.orElse (.directoryConnectorId block-params) nil)))
    (is (= ["delete" "block_1"] [delete-method delete-id]))
    (is (= "dc_1" (.orElse (.directoryConnectorId delete-params) nil)))
    (is (keyword? (:status (first requests))))
    (is (keyword? (:status (first requesters))))
    (is (map? approved))
    (is (map? denied))
    (is (map? block))
    (is (map? deleted))))

(deftest sdk-3-19-ip-allowlist-and-claude-tag-operations-reach-sdk-services
  (let [[allowlist retrieve-params]
        (support/exercise-path!
         :ip-allowlist [] "com.anthropic.services.blocking.beta.organization.IpAllowlistService"
         (support/sdk-model "com.anthropic.models.beta.organization.ipallowlist.BetaIpAllowlist")
         #(anthropic.organization/get-ip-allowlist % {:betas ["beta"]}))
        [updated update-params]
        (support/exercise-path!
         :ip-allowlist [] "com.anthropic.services.blocking.beta.organization.IpAllowlistService"
         (support/sdk-model "com.anthropic.models.beta.organization.ipallowlist.BetaIpAllowlist")
         #(anthropic.organization/update-ip-allowlist % {:ip-ranges ["10.0.0.0/8"]
                                                          :ip-ranges-version "v1" :betas ["beta"]}))
        [repositories repo-params]
        (support/exercise-path!
         :claude-tag ["com.anthropic.services.blocking.beta.organization.ClaudeTagService"
                      "com.anthropic.services.blocking.beta.organization.claudetag.BundleService"]
         "com.anthropic.services.blocking.beta.organization.claudetag.bundles.RepositoryService"
         (support/sdk-model "com.anthropic.models.beta.organization.claudetag.bundles.repositories.BetaClaudeTagBundleRepositories")
         #(anthropic.organization/update-claude-tag-bundle-repositories % "bundle_1" {:repositories ["repo_1"] :betas ["beta"]}))
        [plugins plugin-params]
        (support/exercise-path!
         :claude-tag ["com.anthropic.services.blocking.beta.organization.ClaudeTagService"
                      "com.anthropic.services.blocking.beta.organization.claudetag.BundleService"]
         "com.anthropic.services.blocking.beta.organization.claudetag.bundles.PluginService"
         (support/sdk-model "com.anthropic.models.beta.organization.claudetag.bundles.plugins.BetaClaudeTagBundlePlugins")
         #(anthropic.organization/update-claude-tag-bundle-plugins % "bundle_1" {:plugin-ids ["plugin_1"] :betas ["beta"]}))]
    (is (= ["beta"] (mapv str (.orElse (.betas retrieve-params) nil))))
    (is (= ["10.0.0.0/8"] (vec (.ipRanges update-params))))
    (is (= "v1" (.ipRangesVersion update-params)))
    (is (= "bundle_1" (.orElse (.bundleId repo-params) nil)))
    (is (= ["repo_1"] (vec (.orElse (.repositories repo-params) nil))))
    (is (= "bundle_1" (.orElse (.bundleId plugin-params) nil)))
    (is (= ["plugin_1"] (vec (.orElse (.pluginIds plugin-params) nil))))
    (is (map? allowlist))
    (is (map? updated))
    (is (map? repositories))
    (is (map? plugins))))

(deftest sdk-3-19-compliance-refusal-action-round-trips
  (let [->params (private-fn '->dynamic-params)
        case->map (private-fn 'compliance-review-case->map)
        params (->params "com.anthropic.models.beta.compliance.review.cases.CaseRespondParams"
                         {:case-id "case_1" :determination :violation
                          :verdicts [{:item-id "item_1" :determination :violation}]})
        refusal (-> (com.anthropic.models.beta.compliance.review.cases.BetaComplianceReviewRefusalAction/builder)
                    (.type (com.anthropic.core.JsonValue/from "refusal")) (.build))
        review-case (-> (com.anthropic.models.beta.compliance.review.cases.BetaComplianceReviewCase/builder)
                        (.id "case_1")
                        (.createdAt (OffsetDateTime/parse "2026-12-09T00:00:00Z"))
                        (.enforcementAction refusal)
                        (.organizationId "org_1") (.policyCategories [])
                        (.status (com.anthropic.models.beta.compliance.review.cases.BetaComplianceReviewCaseStatus/ofOpen
                                  (-> (com.anthropic.models.beta.compliance.review.cases.BetaComplianceReviewCaseOpen/builder)
                                      (.type (com.anthropic.core.JsonValue/from "open")) (.build))))
                        (.transcripts []) (.type (com.anthropic.core.JsonValue/from "compliance_review_case"))
                        (.updatedAt (OffsetDateTime/parse "2026-12-09T00:00:00Z"))
                        (.workspaceId (Optional/empty)) (.build))]
    (is (= "case_1" (.orElse (.caseId params) nil)))
    (is (= :violation (keyword (.asString (.determination params)))))
    (is (= :refusal (get-in (case->map review-case) [:enforcement-action :type])))))
