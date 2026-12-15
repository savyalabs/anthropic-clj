(ns anthropic.organization-plugins-test
  (:require [anthropic.organization :as organization]
            [anthropic.organization-test-support :as support]
            [clojure.test :refer [deftest is]])
  (:import (java.io ByteArrayInputStream)
           (java.nio.charset StandardCharsets)
           (java.time OffsetDateTime)))

(def ^:private now (OffsetDateTime/parse "2026-09-30T12:00:00Z"))

(defn- plugin []
  (-> (com.anthropic.models.beta.organization.plugins.BetaPlugin/builder)
      (.id "plg_weather")
      (.components [])
      (.contentScan
       (-> (com.anthropic.models.beta.organization.plugins.BetaPluginContentScan/builder)
           (.assessment
            (com.anthropic.models.beta.organization.plugins.BetaPluginContentScan$Assessment/of "pass"))
           (.status
            (com.anthropic.models.beta.organization.plugins.BetaPluginContentScan$Status/of "completed"))
           (.reason
            (com.anthropic.models.beta.organization.plugins.BetaPluginContentScan$Reason/of
             "none"))
           (.build)))
      (.createdAt now)
      (.apiCreatedBy "apikey_admin")
      (.description "Shows the local forecast")
      (.displayName "Weather")
      (.latestVersionId "plgv_2")
      (.manifestVersion "1.2.0")
      (.marketplaceId "pm_weather")
      (.name "weather")
      (.organizationInstallationPreference
       (com.anthropic.models.beta.organization.plugins.BetaPluginInstallationPreference/of
        "available"))
      (.organizationInstallationPreferenceInherited false)
      (.userOwner "usr_ada")
      (.reach (com.anthropic.models.beta.organization.plugins.BetaPluginReach/of "remote"))
      (.servedVersionId "plgv_2")
      (.servedVersionPinned true)
      (.updatedAt now)
      (.build)))

(defn- installation-setting []
  (-> (com.anthropic.models.beta.organization.plugins.installationsettings.BetaPluginInstallationSetting/builder)
      (.createdAt now)
      (.installationPreference
       (com.anthropic.models.beta.organization.plugins.BetaPluginInstallationPreference/of
        "required"))
      (.pluginId "plg_weather")
      (.target
       (com.anthropic.models.beta.organization.plugins.BetaPluginInstallationTarget/ofRbacGroup
        "grp_engineering"))
      (.updatedAt now)
      (.build)))

(defn- marketplace []
  (-> (com.anthropic.models.beta.organization.pluginmarketplaces.BetaPluginMarketplace/builder)
      (.id "pm_weather")
      (.createdAt now)
      (.defaultInstallationPreference
       (com.anthropic.models.beta.organization.plugins.BetaPluginInstallationPreference/of
        "available"))
      (.lastSyncEndedAt now)
      (.lastSyncReadSha "abc123")
      (.name "Weather plugins")
      (.userOwner "usr_ada")
      (.source
       (com.anthropic.models.beta.organization.pluginmarketplaces.BetaPluginMarketplaceSource/of
        "github"))
      (.syncStatus
       (com.anthropic.models.beta.organization.pluginmarketplaces.BetaPluginMarketplace$SyncStatus/of
        "success"))
      (.build)))

(defn- validation-report []
  (-> (com.anthropic.models.beta.organization.pluginmarketplaces.BetaPluginMarketplaceValidationReport/builder)
      (.commitSha "abc123")
      (.manifestError "")
      (.manifestErrorCode "")
      (.pluginErrors [])
      (.pluginWarnings [])
      (.ref "main")
      (.totalPluginCount 2)
      (.valid true)
      (.build)))

(defn- stable-model [class-name]
  (support/sdk-model class-name))

(defn- exercise-single-with!
  [root interface response invoke]
  (let [captured (atom nil)
        service (support/leaf-service interface response captured)]
    [(invoke (support/beta-client {root service})) @captured]))

(defn- exercise-list-with!
  [root interfaces leaf-interface page-class response-class items invoke]
  (let [captured (atom nil)
        page-service (support/proxy-service (Class/forName leaf-interface) (fn [_ _] nil))
        service (support/leaf-service
                 leaf-interface
                 (fn [[params]]
                   (support/list-page page-class response-class page-service params items))
                 captured)
        root-service (support/path-service interfaces service)]
    [(invoke (support/beta-client {root root-service})) @captured]))

(defn- exercise-plugin-installation-single-with!
  [response invoke]
  (let [captured (atom nil)
        service (support/leaf-service
                 "com.anthropic.services.blocking.beta.organization.plugins.InstallationSettingService"
                 response captured)
        plugins (support/path-service
                 ["com.anthropic.services.blocking.beta.organization.PluginService"] service)]
    [(invoke (support/beta-client {:plugins plugins})) @captured]))

(deftest create-plugin-round-trips
  (let [archive-a (.getBytes "plugin-a" StandardCharsets/UTF_8)
        archive-b (.getBytes "plugin-b" StandardCharsets/UTF_8)
        [result params]
        (exercise-single-with!
         :plugins
         "com.anthropic.services.blocking.beta.organization.PluginService"
         (plugin)
         #(organization/create-plugin % {:files [(ByteArrayInputStream. archive-a)
                                                 (ByteArrayInputStream. archive-b)]
                                         :marketplace-id "pm_weather"
                                         :release-notes "Add hourly forecasts"}))]
    (is (= ["plugin-a" "plugin-b"]
           (mapv #(String. (.readAllBytes %) StandardCharsets/UTF_8) (.files params))))
    (is (= "pm_weather" (.orElse (.marketplaceId params) nil)))
    (is (= "Add hourly forecasts" (.orElse (.releaseNotes params) nil)))
    (is (= #{:id :created-at :created-by :description :display-name :latest-version-id
             :manifest-version :marketplace-id :name
             :organization-installation-preference
             :content-scan :organization-installation-preference-inherited :owner :reach
             :served-version-id :served-version-pinned :type :updated-at :components}
           (set (keys result))))
    (is (= "plg_weather" (:id result)))
    (is (= "Weather" (:display-name result)))
    (is (= :available (:organization-installation-preference result)))))

(deftest get-plugin-round-trips
  (let [[result params]
        (exercise-single-with!
         :plugins
         "com.anthropic.services.blocking.beta.organization.PluginService"
         (plugin)
         #(organization/get-plugin % "plg_weather"))]
    (is (= "plg_weather" (.orElse (.pluginId params) nil)))
    (is (= #{:id :created-at :created-by :description :display-name :latest-version-id
             :manifest-version :marketplace-id :name
             :organization-installation-preference
             :content-scan :organization-installation-preference-inherited :owner :reach
             :served-version-id :served-version-pinned :type :updated-at :components}
           (set (keys result))))
    (is (= "weather" (:name result)))
    (is (= :available (:organization-installation-preference result)))))

(deftest update-plugin-round-trips
  (let [[result params]
        (exercise-single-with!
         :plugins
         "com.anthropic.services.blocking.beta.organization.PluginService"
         (plugin)
         #(organization/update-plugin % "plg_weather" {:served-version-id "plgv_2"}))]
    (is (= "plg_weather" (.orElse (.pluginId params) nil)))
    (is (= "plgv_2" (.servedVersionId params)))
    (is (= #{:id :created-at :created-by :description :display-name :latest-version-id
             :manifest-version :marketplace-id :name
             :organization-installation-preference
             :content-scan :organization-installation-preference-inherited :owner :reach
             :served-version-id :served-version-pinned :type :updated-at :components}
           (set (keys result))))
    (is (= "plgv_2" (:served-version-id result)))
    (is (= :available (:organization-installation-preference result)))))

(deftest list-plugins-round-trips
  (let [created-gt "2026-01-01T00:00:00Z"
        created-gte "2026-02-01T00:00:00Z"
        created-lt "2026-03-01T00:00:00Z"
        created-lte "2026-04-01T00:00:00Z"
        [result params]
        (exercise-list-with!
         :plugins []
         "com.anthropic.services.blocking.beta.organization.PluginService"
         "com.anthropic.models.beta.organization.plugins.PluginListPage"
         "com.anthropic.models.beta.organization.plugins.PluginListPageResponse"
         [(plugin) (plugin)]
         #(organization/list-plugins % {:created-at-gt created-gt
                                         :created-at-gte created-gte
                                         :created-at-lt created-lt
                                         :created-at-lte created-lte
                                         :limit 25
                                         :marketplace-id "pm_weather"
                                         :organization-id "org_1"
                                         :owner-type :user
                                         :owner-user-id "usr_ada"
                                         :page "page_2"}))]
    (is (= (OffsetDateTime/parse created-gt) (.orElse (.createdAtGt params) nil)))
    (is (= (OffsetDateTime/parse created-gte) (.orElse (.createdAtGte params) nil)))
    (is (= (OffsetDateTime/parse created-lt) (.orElse (.createdAtLt params) nil)))
    (is (= (OffsetDateTime/parse created-lte) (.orElse (.createdAtLte params) nil)))
    (is (= 25 (.orElse (.limit params) nil)))
    (is (= "pm_weather" (.orElse (.marketplaceId params) nil)))
    (is (= "org_1" (.orElse (.organizationId params) nil)))
    (is (= "user" (.asString (.orElse (.ownerType params) nil))))
    (is (= "usr_ada" (.orElse (.ownerUserId params) nil)))
    (is (= "page_2" (.orElse (.page params) nil)))
    (is (= 2 (count result)))
    (is (= #{:id :created-at :created-by :description :display-name :latest-version-id
             :manifest-version :marketplace-id :name
             :organization-installation-preference
             :content-scan :organization-installation-preference-inherited :owner :reach
             :served-version-id :served-version-pinned :type :updated-at :components}
           (set (keys (first result)))))
    (is (= "plg_weather" (:id (first result))))
    (is (= :available (:organization-installation-preference (first result))))))

(deftest delete-plugin-round-trips
  (let [[result params]
        (exercise-single-with!
         :plugins
         "com.anthropic.services.blocking.beta.organization.PluginService"
         (-> (com.anthropic.models.beta.organization.plugins.BetaDeletedPlugin/builder)
             (.id "plg_weather") (.pluginId "plg_weather") (.build))
         #(organization/delete-plugin % "plg_weather"))]
    (is (= "plg_weather" (.orElse (.pluginId params) nil)))
    (is (= {:id "plg_weather" :type "plugin_deleted"} result))))

(deftest list-plugin-installation-settings-round-trips
  (let [[result params]
        (exercise-list-with!
         :plugins ["com.anthropic.services.blocking.beta.organization.PluginService"]
         "com.anthropic.services.blocking.beta.organization.plugins.InstallationSettingService"
         "com.anthropic.models.beta.organization.plugins.installationsettings.InstallationSettingListPage"
         "com.anthropic.models.beta.organization.plugins.installationsettings.InstallationSettingListPageResponse"
         [(installation-setting) (installation-setting)]
         #(organization/list-plugin-installation-settings
           % "plg_weather" {:limit 10 :organization-id "org_1"
                             :page "page_2" :target-type :organization-member}))]
    (is (= "plg_weather" (.orElse (.pluginId params) nil)))
    (is (= 10 (.orElse (.limit params) nil)))
    (is (= "org_1" (.orElse (.organizationId params) nil)))
    (is (= "page_2" (.orElse (.page params) nil)))
    (is (= "organization_member" (.asString (.orElse (.targetType params) nil))))
    (is (= 2 (count result)))
    (is (= #{:created-at :installation-preference :plugin-id :target :type :updated-at}
           (set (keys (first result)))))
    (is (= "plg_weather" (:plugin-id (first result))))
    (is (= :required (:installation-preference (first result))))))

(deftest remove-plugin-installation-setting-round-trips
  (let [[result params]
        (exercise-plugin-installation-single-with!
         (-> (com.anthropic.models.beta.organization.plugins.installationsettings.BetaDeletedPluginInstallationSetting/builder)
             (.pluginId "plg_weather")
             (.target
              (com.anthropic.models.beta.organization.plugins.BetaPluginInstallationTarget/ofRbacGroup
               "grp_engineering"))
             (.build))
         #(organization/remove-plugin-installation-setting % "plg_weather" "usr_ada"))]
    (is (= "plg_weather" (.pluginId params)))
    (is (= "usr_ada" (.orElse (.target params) nil)))
    (is (= #{:plugin-id :target :type} (set (keys result))))
    (is (= "plg_weather" (:plugin-id result)))))

(deftest set-plugin-installation-setting-round-trips
  (let [[result params]
        (exercise-plugin-installation-single-with!
         (installation-setting)
         #(organization/set-plugin-installation-setting
           % "plg_weather" {:target "usr_ada" :installation-preference :required}))]
    (is (= "plg_weather" (.pluginId params)))
    (is (= "usr_ada" (.orElse (.target params) nil)))
    (is (= "required" (.asString (.installationPreference params))))
    (is (= #{:created-at :installation-preference :plugin-id :target :type :updated-at}
           (set (keys result))))
    (is (= "plg_weather" (:plugin-id result)))
    (is (= :required (:installation-preference result)))))

(deftest get-plugin-marketplace-round-trips
  (let [[result params]
        (exercise-single-with!
         :plugin-marketplaces
         "com.anthropic.services.blocking.beta.organization.PluginMarketplaceService"
         (marketplace)
         #(organization/get-plugin-marketplace % "pm_weather"))]
    (is (= "pm_weather" (.orElse (.marketplaceId params) nil)))
    (is (= #{:id :created-at :default-installation-preference :last-sync-ended-at
             :last-sync-read-sha :name :owner :source :sync-status :type}
           (set (keys result))))
    (is (= "pm_weather" (:id result)))
    (is (= :available (:default-installation-preference result)))
    (is (= :github (:source result)))
    (is (= :success (:sync-status result)))))

(deftest update-plugin-marketplace-round-trips
  (let [[result params]
        (exercise-single-with!
         :plugin-marketplaces
         "com.anthropic.services.blocking.beta.organization.PluginMarketplaceService"
         (marketplace)
         #(organization/update-plugin-marketplace
           % "pm_weather" {:default-installation-preference :available}))]
    (is (= "pm_weather" (.orElse (.marketplaceId params) nil)))
    (is (= "available" (.asString (.defaultInstallationPreference params))))
    (is (= #{:id :created-at :default-installation-preference :last-sync-ended-at
             :last-sync-read-sha :name :owner :source :sync-status :type}
           (set (keys result))))
    (is (= "Weather plugins" (:name result)))
    (is (= :available (:default-installation-preference result)))))

(deftest list-plugin-marketplaces-round-trips
  (let [[result params]
        (exercise-list-with!
         :plugin-marketplaces []
         "com.anthropic.services.blocking.beta.organization.PluginMarketplaceService"
         "com.anthropic.models.beta.organization.pluginmarketplaces.PluginMarketplaceListPage"
         "com.anthropic.models.beta.organization.pluginmarketplaces.PluginMarketplaceListPageResponse"
         [(marketplace) (marketplace)]
         #(organization/list-plugin-marketplaces
           % {:limit 20 :organization-id "org_1" :owner-type :user
               :page "page_2" :source :github}))]
    (is (= 20 (.orElse (.limit params) nil)))
    (is (= "org_1" (.orElse (.organizationId params) nil)))
    (is (= "user" (.asString (.orElse (.ownerType params) nil))))
    (is (= "page_2" (.orElse (.page params) nil)))
    (is (= "github" (.asString (.orElse (.source params) nil))))
    (is (= 2 (count result)))
    (is (= #{:id :created-at :default-installation-preference :last-sync-ended-at
             :last-sync-read-sha :name :owner :source :sync-status :type}
           (set (keys (first result)))))
    (is (= "pm_weather" (:id (first result))))
    (is (= :github (:source (first result))))))

(deftest validate-plugin-marketplace-archive-round-trips
  (let [payload (.getBytes "PK\\003\\004plugin archive" StandardCharsets/UTF_8)
        [result params]
        (exercise-single-with!
         :plugin-marketplaces
         "com.anthropic.services.blocking.beta.organization.PluginMarketplaceService"
         (validation-report)
         #(organization/validate-plugin-marketplace-archive % (ByteArrayInputStream. payload)))]
    (is (= "PK\\003\\004plugin archive"
           (String. (.readAllBytes (.archive params)) StandardCharsets/UTF_8)))
    (is (= #{:commit-sha :manifest-error :manifest-error-code :plugin-errors :plugin-warnings
             :ref :total-plugin-count :valid :type}
           (set (keys result))))
    (is (= "abc123" (:commit-sha result)))
    (is (= 2 (:total-plugin-count result)))
    (is (true? (:valid result)))))

(deftest validate-plugin-marketplace-repository-round-trips
  (let [[result params]
        (exercise-single-with!
         :plugin-marketplaces
         "com.anthropic.services.blocking.beta.organization.PluginMarketplaceService"
         (validation-report)
         #(organization/validate-plugin-marketplace-repository
           % "https://github.com/acme/weather-plugins" {:ref "main"}))]
    (is (= "https://github.com/acme/weather-plugins" (.repositoryUrl params)))
    (is (= "main" (.orElse (.ref params) nil)))
    (is (= #{:commit-sha :manifest-error :manifest-error-code :plugin-errors :plugin-warnings
             :ref :total-plugin-count :valid :type}
           (set (keys result))))
    (is (= "main" (:ref result)))
    (is (true? (:valid result)))))

;; ---- Stable plugin administration ----------------------------------------

(defn- exercise-stable-single-with!
  [interfaces leaf-interface response invoke]
  (let [captured (atom nil)
        service (support/leaf-service leaf-interface response captured)
        organization (support/path-service interfaces service)]
    [(invoke (support/stable-client {:organization organization})) @captured]))

(defn- exercise-stable-list-with!
  [interfaces leaf-interface page-class response-class items invoke]
  (let [captured (atom nil)
        page-service (support/proxy-service (Class/forName leaf-interface) (fn [_ _] nil))
        service (support/leaf-service
                 leaf-interface
                 (fn [[params]]
                   (support/list-page page-class response-class page-service params items))
                 captured)
        organization (support/path-service interfaces service)]
    [(invoke (support/stable-client {:organization organization})) @captured]))

(deftest stable-plugin-operations-round-trip
  (let [archive (.getBytes "stable-plugin" StandardCharsets/UTF_8)
        interfaces ["com.anthropic.services.blocking.OrganizationService"]
        service "com.anthropic.services.blocking.organization.PluginService"
        [created create-params]
        (exercise-stable-single-with!
         interfaces service (stable-model "com.anthropic.models.organization.plugins.Plugin")
         #(organization/create-stable-plugin % {:files [(ByteArrayInputStream. archive)]
                                                :marketplace-id "pm_weather"
                                                :release-notes "Initial release"}))
        [retrieved retrieve-params]
        (exercise-stable-single-with!
         interfaces service (stable-model "com.anthropic.models.organization.plugins.Plugin")
         #(organization/get-stable-plugin % "plg_weather"))
        [updated update-params]
        (exercise-stable-single-with!
         interfaces service (stable-model "com.anthropic.models.organization.plugins.Plugin")
         #(organization/update-stable-plugin % "plg_weather" {:served-version-id "plgv_3"}))
        [listed list-params]
        (exercise-stable-list-with!
         interfaces service
         "com.anthropic.models.organization.plugins.PluginListPage"
         "com.anthropic.models.organization.plugins.PluginListPageResponse"
         [(stable-model "com.anthropic.models.organization.plugins.Plugin")]
         #(organization/list-stable-plugins
           % {:created-at-gt "2026-01-01T00:00:00Z"
              :created-at-gte "2026-02-01T00:00:00Z"
              :created-at-lt "2026-03-01T00:00:00Z"
              :created-at-lte "2026-04-01T00:00:00Z"
              :limit 10 :marketplace-id "pm_weather" :organization-id "org_1"
              :owner-type :user :owner-user-id "usr_ada" :page "page_2"}))
        [deleted delete-params]
        (exercise-stable-single-with!
         interfaces service (stable-model "com.anthropic.models.organization.plugins.DeletedPlugin")
         #(organization/delete-stable-plugin % "plg_weather"))]
    (is (= "stable-plugin" (String. (.readAllBytes (first (.files create-params))) StandardCharsets/UTF_8)))
    (is (= "pm_weather" (.orElse (.marketplaceId create-params) nil)))
    (is (= "Initial release" (.orElse (.releaseNotes create-params) nil)))
    (is (= "plg_weather" (.orElse (.pluginId retrieve-params) nil)))
    (is (= "plg_weather" (.orElse (.pluginId update-params) nil)))
    (is (= "plgv_3" (.servedVersionId update-params)))
    (is (= (OffsetDateTime/parse "2026-01-01T00:00:00Z") (.orElse (.createdAtGt list-params) nil)))
    (is (= (OffsetDateTime/parse "2026-02-01T00:00:00Z") (.orElse (.createdAtGte list-params) nil)))
    (is (= (OffsetDateTime/parse "2026-03-01T00:00:00Z") (.orElse (.createdAtLt list-params) nil)))
    (is (= (OffsetDateTime/parse "2026-04-01T00:00:00Z") (.orElse (.createdAtLte list-params) nil)))
    (is (= 10 (.orElse (.limit list-params) nil)))
    (is (= "pm_weather" (.orElse (.marketplaceId list-params) nil)))
    (is (= "org_1" (.orElse (.organizationId list-params) nil)))
    (is (= "user" (.asString (.orElse (.ownerType list-params) nil))))
    (is (= "usr_ada" (.orElse (.ownerUserId list-params) nil)))
    (is (= "page_2" (.orElse (.page list-params) nil)))
    (is (map? created))
    (is (map? retrieved))
    (is (map? updated))
    (is (map? (first listed)))
    (is (= "plg_weather" (.orElse (.pluginId delete-params) nil)))
    (is (= "plugin_deleted" (:type deleted)))))

(deftest stable-plugin-version-share-and-installation-operations-round-trip
  (let [base ["com.anthropic.services.blocking.OrganizationService"
              "com.anthropic.services.blocking.organization.PluginService"]
        [created create-params]
        (exercise-stable-single-with!
         base "com.anthropic.services.blocking.organization.plugins.VersionService"
         (stable-model "com.anthropic.models.organization.plugins.versions.PluginVersion")
         #(organization/create-stable-plugin-version
           % "plg_weather" {:files [(ByteArrayInputStream. (.getBytes "version"))]
                             :release-notes "v2"}))
        [retrieved retrieve-params]
        (exercise-stable-single-with!
         base "com.anthropic.services.blocking.organization.plugins.VersionService"
         (stable-model "com.anthropic.models.organization.plugins.versions.PluginVersion")
         #(organization/get-stable-plugin-version % "plg_weather" "plgv_2" {:organization-id "org_1"}))
        [listed list-params]
        (exercise-stable-list-with!
         base "com.anthropic.services.blocking.organization.plugins.VersionService"
         "com.anthropic.models.organization.plugins.versions.VersionListPage"
         "com.anthropic.models.organization.plugins.versions.VersionListPageResponse"
         [(stable-model "com.anthropic.models.organization.plugins.versions.PluginVersion")]
         #(organization/list-stable-plugin-versions % "plg_weather"
                                                     {:limit 20 :organization-id "org_1" :page "page_2"}))
        [shares share-params]
        (exercise-stable-list-with!
         base "com.anthropic.services.blocking.organization.plugins.ShareService"
         "com.anthropic.models.organization.plugins.shares.ShareListPage"
         "com.anthropic.models.organization.plugins.shares.ShareListPageResponse"
         [(stable-model "com.anthropic.models.organization.plugins.shares.PluginShare")]
         #(organization/list-stable-plugin-shares % "plg_weather"
                                                   {:limit 30 :organization-id "org_1" :page "page_3"
                                                    :target-type :rbac-group}))
        [installed installation-params]
        (exercise-stable-single-with!
         base "com.anthropic.services.blocking.organization.plugins.InstallationSettingService"
         (stable-model "com.anthropic.models.organization.plugins.installationsettings.PluginInstallationSetting")
         #(organization/update-stable-plugin-installation-setting
           % "plg_weather" {:target "grp_engineering" :installation-preference :required}))
        [installation-list installation-list-params]
        (exercise-stable-list-with!
         base "com.anthropic.services.blocking.organization.plugins.InstallationSettingService"
         "com.anthropic.models.organization.plugins.installationsettings.InstallationSettingListPage"
         "com.anthropic.models.organization.plugins.installationsettings.InstallationSettingListPageResponse"
         [(stable-model "com.anthropic.models.organization.plugins.installationsettings.PluginInstallationSetting")]
         #(organization/list-stable-plugin-installation-settings
           % "plg_weather" {:limit 40 :organization-id "org_1" :page "page_4" :target-type :rbac-group}))
        [_ remove-params]
        (exercise-stable-single-with!
         base "com.anthropic.services.blocking.organization.plugins.InstallationSettingService"
         (stable-model "com.anthropic.models.organization.plugins.installationsettings.DeletedPluginInstallationSetting")
         #(organization/remove-stable-plugin-installation-setting % "plg_weather" "grp_engineering"))]
    (is (= "plg_weather" (.orElse (.pluginId create-params) nil)))
    (is (= "v2" (.orElse (.releaseNotes create-params) nil)))
    (is (= "plg_weather" (.pluginId retrieve-params)))
    (is (= "plgv_2" (.orElse (.version retrieve-params) nil)))
    (is (= "org_1" (.orElse (.organizationId retrieve-params) nil)))
    (is (= "plg_weather" (.orElse (.pluginId list-params) nil)))
    (is (= 20 (.orElse (.limit list-params) nil)))
    (is (= "org_1" (.orElse (.organizationId list-params) nil)))
    (is (= "page_2" (.orElse (.page list-params) nil)))
    (is (= "plg_weather" (.orElse (.pluginId share-params) nil)))
    (is (= 30 (.orElse (.limit share-params) nil)))
    (is (= "org_1" (.orElse (.organizationId share-params) nil)))
    (is (= "page_3" (.orElse (.page share-params) nil)))
    (is (= "rbac_group" (.asString (.orElse (.targetType share-params) nil))))
    (is (= "plg_weather" (.pluginId installation-params)))
    (is (= "grp_engineering" (.orElse (.target installation-params) nil)))
    (is (= "required" (.asString (.installationPreference installation-params))))
    (is (= "plg_weather" (.orElse (.pluginId installation-list-params) nil)))
    (is (= 40 (.orElse (.limit installation-list-params) nil)))
    (is (= "org_1" (.orElse (.organizationId installation-list-params) nil)))
    (is (= "page_4" (.orElse (.page installation-list-params) nil)))
    (is (= "rbac_group" (.asString (.orElse (.targetType installation-list-params) nil))))
    (is (= "plg_weather" (.pluginId remove-params)))
    (is (= "grp_engineering" (.orElse (.target remove-params) nil)))
    (is (map? created)) (is (map? retrieved)) (is (vector? listed))
    (is (vector? shares)) (is (map? installed)) (is (vector? installation-list))))

(deftest stable-plugin-marketplace-operations-round-trip
  (let [interfaces ["com.anthropic.services.blocking.OrganizationService"]
        service "com.anthropic.services.blocking.organization.PluginMarketplaceService"
        [retrieved retrieve-params]
        (exercise-stable-single-with!
         interfaces service
         (stable-model "com.anthropic.models.organization.pluginmarketplaces.PluginMarketplace")
         #(organization/get-stable-plugin-marketplace % "pm_weather"))
        [updated update-params]
        (exercise-stable-single-with!
         interfaces service
         (stable-model "com.anthropic.models.organization.pluginmarketplaces.PluginMarketplace")
         #(organization/update-stable-plugin-marketplace
           % "pm_weather" {:default-installation-preference :available}))
        [listed list-params]
        (exercise-stable-list-with!
         interfaces service
         "com.anthropic.models.organization.pluginmarketplaces.PluginMarketplaceListPage"
         "com.anthropic.models.organization.pluginmarketplaces.PluginMarketplaceListPageResponse"
         [(stable-model "com.anthropic.models.organization.pluginmarketplaces.PluginMarketplace")]
         #(organization/list-stable-plugin-marketplaces
           % {:limit 50 :organization-id "org_1" :owner-type :user
              :page "page_2" :source :github}))
        archive (.getBytes "PK\\003\\004stable archive" StandardCharsets/UTF_8)
        [archive-report archive-params]
        (exercise-stable-single-with!
         interfaces service
         (stable-model "com.anthropic.models.organization.pluginmarketplaces.PluginMarketplaceValidationReport")
         #(organization/validate-stable-plugin-marketplace-archive
           % (ByteArrayInputStream. archive)))
        [repository-report repository-params]
        (exercise-stable-single-with!
         interfaces service
         (stable-model "com.anthropic.models.organization.pluginmarketplaces.PluginMarketplaceValidationReport")
         #(organization/validate-stable-plugin-marketplace-repository
           % "https://github.com/acme/weather" {:ref "main"}))]
    (is (= "pm_weather" (.orElse (.marketplaceId retrieve-params) nil)))
    (is (= "pm_weather" (.orElse (.marketplaceId update-params) nil)))
    (is (= "available" (.asString (.defaultInstallationPreference update-params))))
    (is (= 50 (.orElse (.limit list-params) nil)))
    (is (= "org_1" (.orElse (.organizationId list-params) nil)))
    (is (= "user" (.asString (.orElse (.ownerType list-params) nil))))
    (is (= "page_2" (.orElse (.page list-params) nil)))
    (is (= "github" (.asString (.orElse (.source list-params) nil))))
    (is (= "PK\\003\\004stable archive"
           (String. (.readAllBytes (.archive archive-params)) StandardCharsets/UTF_8)))
    (is (= "https://github.com/acme/weather" (.repositoryUrl repository-params)))
    (is (= "main" (.orElse (.ref repository-params) nil)))
    (is (map? retrieved)) (is (map? updated)) (is (vector? listed))
    (is (map? archive-report)) (is (map? repository-report))))

(deftest plugin-version-download-and-api-key-deletes-round-trip
  (let [response (support/proxy-service
                  (Class/forName "com.anthropic.core.http.HttpResponse")
                  (fn [method _]
                    (case method
                      "body" (ByteArrayInputStream. (.getBytes "plugin zip"))
                      nil)))
        [bytes download-params]
        (exercise-stable-single-with!
         ["com.anthropic.services.blocking.OrganizationService"
          "com.anthropic.services.blocking.organization.PluginService"]
         "com.anthropic.services.blocking.organization.plugins.VersionService"
         response
         #(organization/download-stable-plugin-version % "plg_weather" "plgv_2"
                                                     {:organization-id "org_1"}))
        [stable-deleted stable-params]
        (exercise-stable-single-with!
         ["com.anthropic.services.blocking.OrganizationService"]
         "com.anthropic.services.blocking.organization.ApiKeyService"
         (stable-model "com.anthropic.models.organization.apikeys.DeletedApiKey")
         #(organization/delete-api-key % "ak_stable"))
        [beta-deleted beta-params]
        (exercise-single-with!
         :api-keys
         "com.anthropic.services.blocking.beta.organization.ApiKeyService"
         (stable-model "com.anthropic.models.beta.organization.apikeys.BetaDeletedApiKey")
         #(organization/delete-beta-api-key % "ak_beta"))]
    (is (= "plugin zip" (String. bytes StandardCharsets/UTF_8)))
    (is (= "plg_weather" (.pluginId download-params)))
    (is (= "plgv_2" (.orElse (.version download-params) nil)))
    (is (= "org_1" (.orElse (.organizationId download-params) nil)))
    (is (= "ak_stable" (.orElse (.apiKeyId stable-params) nil)))
    (is (= "ak_beta" (.orElse (.apiKeyId beta-params) nil)))
    (is (map? stable-deleted))
    (is (map? beta-deleted))))
