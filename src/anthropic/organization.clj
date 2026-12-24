(ns anthropic.organization
  "Clojure wrappers over the GA Organization API and beta-only administration APIs of the
  official Anthropic Java SDK: the organization itself plus users, API keys,
  external keys, invites, rate limits, service accounts, workspaces, workspace
  members/rate-limits/service-accounts, and identity federation (issuers, rules,
  and rule workspaces).

  GA operations, including analytics, RBAC, and spend-limit administration,
  use the stable client path; remaining beta-only administration operations
  stay under the beta client. Build a request as a
  Clojure map, get a Clojure map back. Errors follow `anthropic.core`'s
  contract: API/IO failures are ex-info keyed `:anthropic/error` with the SDK
  exception as cause.

  Deeply nested response sub-objects (an API key's principal/scope, an external
  key's provider config/attachment, a federation issuer's JWKS, a rule's
  match/target/attributes) are returned as full-fidelity Clojure data. For the
  matching request inputs, scalar fields are accepted as idiomatic maps; the
  richest union inputs (inline JWKS keys, Azure external-key configs, match
  claims) also accept a ready SDK object as an escape hatch."
  (:require [anthropic.core]
            [anthropic.impl.sdk :as sdk]
            [clojure.string :as str])
  (:import (com.anthropic.client AnthropicClient)
           (com.anthropic.core JsonValue ObjectMappers)
           (com.anthropic.core.http HttpResponse)
           (com.anthropic.errors AnthropicException)
           (com.anthropic.models.organization.compliancesettings
                                             OrganizationComplianceSettings
                                             ComplianceSettingUpdateParams)
           (com.anthropic.models.organization.analytics.summaries SummaryListParams)
           (com.anthropic.models.organization.analytics.users UserListParams)
           (com.anthropic.models.organization.analytics.apps.chat.projects ProjectListParams)
           (com.anthropic.models.organization.analytics.connectors ConnectorListParams)
           (com.anthropic.models.organization.analytics.plugins PluginListParams)
           (com.anthropic.models.organization.analytics.skills SkillListParams)
           (com.anthropic.models.organization.analytics.artifacts ArtifactListParams)
           (com.anthropic.models.organization.rbacgroups RbacGroupCreateParams RbacGroupRetrieveParams RbacGroupUpdateParams RbacGroupListParams RbacGroupDeleteParams)
           (com.anthropic.models.organization.rbacgroups.members MemberAddParams MemberListParams MemberRemoveParams)
           (com.anthropic.models.organization.rbacroles RbacRoleRetrieveParams RbacRoleListParams)
           (com.anthropic.models.organization.rbacroles.permissions PermissionListParams)
           (com.anthropic.models.organization.spendlimits.effective EffectiveListParams)
           (com.anthropic.models.organization.spendlimits.increaserequests IncreaseRequestListParams IncreaseRequestRetrieveParams IncreaseRequestApproveParams IncreaseRequestDenyParams)
           (java.util Optional)))

(set! *warn-on-reflection* true)

;; ---- Shared helpers -------------------------------------------------------

(def ^:private throw-normalized! @#'anthropic.core/throw-normalized!)
(def ^:private json->clj @#'anthropic.core/json->clj)

(defmacro ^:private with-api-errors [& body]
  `(try ~@body
        (catch AnthropicException e# (throw-normalized! e#))))

(defn- missing-key! [k]
  (throw (ex-info (str "Missing required key " k)
                  {:anthropic/error :missing-key :key k})))

(defn- ->keyword [x]
  (-> x str str/lower-case (str/replace "_" "-") keyword))

(defn- unopt [^Optional o]
  (when (and o (.isPresent o)) (.get o)))

(declare enum-keywords kw<-)

(defn- enum-keywords
  "Replace SDK enum values with idiomatic keywords while retaining the SDK's
  JSON-shaped maps.  Generated model classes expose their fields as accessors,
  so walking those accessors lets us distinguish an enum from an ordinary
  string such as an id or a display name."
  [o value]
  (cond
    (instance? com.anthropic.core.Enum o)
    (kw<- (clojure.lang.Reflector/invokeInstanceMethod o "asString" (object-array 0)))
    (instance? Optional o) (when (.isPresent ^Optional o)
                            (enum-keywords (.get ^Optional o) value))
    (instance? java.util.List o) (mapv enum-keywords o value)
    (and (some? o) (map? value)
         (.startsWith (.getName (class o)) "com.anthropic.models."))
    (reduce (fn [m ^java.lang.reflect.Method method]
              (let [name (.getName method)
                    key (-> name
                            (str/replace #"([a-z])([A-Z])" "$1-$2")
                            str/lower-case
                            keyword)]
                (if (and (zero? (alength (.getParameterTypes method)))
                         (contains? m key)
                         (not (str/starts-with? name "_")))
                  (assoc m key (enum-keywords (.invoke method o (object-array 0))
                                               (get m key)))
                  m)))
            value (.getMethods (class o)))
    :else value))

(defn- kebab-keys [value]
  (cond
    (map? value) (into {}
                        (map (fn [[k v]]
                               [(-> k name (str/replace "_" "-") keyword)
                                (kebab-keys v)]))
                        value)
    (sequential? value) (mapv kebab-keys value)
    :else value))

(defn- obj->clj
  "Full-fidelity Clojure data for any SDK model object, via its JSON form."
  [^Object o]
  (when (some? o)
    (enum-keywords o (kebab-keys (json->clj (JsonValue/from o))))))

(defn- kw<-
  "Wire enum string -> kebab keyword. Call sites type-hint the concrete enum
  before `.asString`, since the string accessor lives on each SDK enum type."
  [s]
  (when (some? s) (->keyword s)))

(defn- ->wire
  "Kebab keyword/string -> the SDK's lower_snake wire string."
  [value]
  (-> value name str/lower-case (str/replace "-" "_")))

(defn- check-enum! [value allowed k]
  (let [kw (if (keyword? value) value (->keyword value))]
    (when-not (contains? allowed kw)
      (throw (ex-info (str "Unknown " (name k) " " value)
                      {:anthropic/error :invalid-enum-value :key k :value value})))
    kw))

(def ^:private invite-roles #{:billing :claude-code-user :developer :managed :user})
(def ^:private user-roles #{:billing :claude-code-user :developer :managed :user})
(def ^:private sa-org-roles #{:admin :developer})
(def ^:private ws-roles
  #{:workspace-admin :workspace-billing :workspace-developer
    :workspace-restricted-developer :workspace-user})
(def ^:private no-billing-ws-roles
  #{:workspace-admin :workspace-developer :workspace-restricted-developer :workspace-user})
(def ^:private api-key-statuses #{:active :archived :expired :inactive})
(def ^:private api-key-update-statuses #{:active :archived :inactive})
(def ^:private invite-list-statuses #{:accepted :expired :pending})
(def ^:private group-types #{:batch :files :model-group :skills :token-count :web-search})
(def ^:private geos #{:us})

;; The beta-only administration APIs share a large, rapidly growing family of
;; generated parameter objects. These helpers preserve the library's map-in /
;; map-out contract while delegating field validation to the SDK builders.
(defn- dynamic-call [target method & args]
  (clojure.lang.Reflector/invokeInstanceMethod target method (to-array args)))

(defn- accepts-args?
  "True when every arg is an instance of the matching (boxed) parameter type."
  [^java.lang.reflect.Method m args]
  (every? (fn [[^Class t a]]
            (cond
              (nil? a) (not (.isPrimitive t))
              (= t Boolean/TYPE) (boolean? a)
              (.isPrimitive t) (number? a)
              :else (instance? t a)))
          (map vector (.getParameterTypes m) args)))

(defn- dynamic-static-call
  "Invoke the static `method` on `target` whose parameter types accept `args`.
  `getMethods` order is unspecified, so overloads (e.g. several one-arg `of`)
  must be chosen by type, not position."
  [^Class target method & args]
  (let [arity-matches (filter #(and (= method (.getName ^java.lang.reflect.Method %))
                                    (= (count args) (alength (.getParameterTypes ^java.lang.reflect.Method %))))
                              (.getMethods target))
        ^java.lang.reflect.Method m (or (first (filter #(accepts-args? % args) arity-matches))
                                        (first arity-matches))]
    (.invoke m nil (object-array args))))

(defn- camel-key [k]
  (let [[head & tail] (str/split (name k) #"-")]
    (apply str head (map str/capitalize tail))))

(defn- type-class [^java.lang.reflect.Type type]
  (cond
    (instance? Class type) type
    (instance? java.lang.reflect.ParameterizedType type)
    (let [raw (.getRawType ^java.lang.reflect.ParameterizedType type)]
      (when (instance? Class raw) raw))))

(defn- sdk-enum
  "Resolve a keyword or string to an instance of the SDK enum class `target`.
  Known constants match either their wire value or their Java constant name
  (so `:0-200k` and `:from-0-to-200k` both resolve to `FROM_0_TO_200K`, whose
  wire value is `0-200k`). Unknown values fall back to `of` with the
  lower_snake wire form, preserving forward compatibility."
  [^Class target value]
  (let [wanted (->keyword (name value))
        known (for [^java.lang.reflect.Field f (.getFields target)
                    :when (and (java.lang.reflect.Modifier/isStatic (.getModifiers f))
                               (= target (.getType f)))]
                [f (.get f nil)])]
    (or (some (fn [[^java.lang.reflect.Field f e]]
                (when (or (= wanted (->keyword (.getName f)))
                          (= wanted (->keyword (str (dynamic-call e "asString")))))
                  e))
              known)
        (dynamic-static-call target "of" (if (keyword? value) (->wire value) value)))))

(defn- ->sdk-json-data
  "Clojure request data -> the SDK's JSON shape. Keyword keys and values become
  lower_snake wire strings; string keys (header names, metadata keys) and
  string values are kept verbatim."
  [value]
  (cond
    (map? value) (into {}
                       (map (fn [[k v]] [(if (keyword? k) (->wire k) (str k))
                                         (->sdk-json-data v)]))
                       value)
    (sequential? value) (mapv ->sdk-json-data value)
    (keyword? value) (->wire value)
    :else value))

(defn- ->sdk-object
  "Build a nested SDK model (including `type`-discriminated unions) from a
  Clojure map through the SDK's own JSON deserializers."
  [^Class target value]
  (.convertValue (ObjectMappers/jsonMapper) (->sdk-json-data value) target))

(defn- dynamic-value [^Class target generic-type value]
  (cond
    (nil? value) nil
    (and (.isAssignableFrom com.anthropic.core.Enum target)
         (or (keyword? value) (string? value)))
    (sdk-enum target value)
    (= target String) (str value)
    (or (= target Long/TYPE) (= target Long)) (long value)
    (or (= target Integer/TYPE) (= target Integer)) (int value)
    (or (= target Boolean/TYPE) (= target Boolean)) (boolean value)
    (= target java.time.LocalDate) (if (instance? java.time.LocalDate value)
                                      value (java.time.LocalDate/parse (str value)))
    (= target java.time.OffsetDateTime) (if (instance? java.time.OffsetDateTime value)
                                           value (java.time.OffsetDateTime/parse (str value)))
    (.isAssignableFrom java.util.List target)
    (let [element-type (when (instance? java.lang.reflect.ParameterizedType generic-type)
                         (type-class (first (.getActualTypeArguments
                                             ^java.lang.reflect.ParameterizedType generic-type))))]
      (mapv #(dynamic-value (or element-type Object) nil %) value))
    ;; Non-enum SDK value types: keywords go to the wire form, but strings
    ;; (ids, URLs, free text) are handed over untouched.
    (or (keyword? value) (string? value))
    (try (dynamic-static-call target "of" (if (keyword? value) (->wire value) value))
         (catch Throwable _ value))
    (and (map? value) (.startsWith (.getName target) "com.anthropic.models."))
    (->sdk-object target value)
    :else value))

(def ^:private wrapper-param-types
  #{java.util.Optional com.anthropic.core.JsonField JsonValue com.anthropic.core.MultipartField})

(defn- declared-field-type
  "The type that the built object's `method-name` accessor declares, unwrapped
  from Optional, or nil when there is no such accessor."
  ^Class [builder method-name]
  (let [built (.getReturnType (.getMethod (class builder) "build" (make-array Class 0)))
        getter (try (.getMethod built method-name (make-array Class 0))
                    (catch NoSuchMethodException _ nil))]
    (when getter
      (let [t (.getGenericReturnType ^java.lang.reflect.Method getter)]
        (if (and (instance? java.lang.reflect.ParameterizedType t)
                 (= java.util.Optional (.getRawType ^java.lang.reflect.ParameterizedType t)))
          (type-class (first (.getActualTypeArguments ^java.lang.reflect.ParameterizedType t)))
          (type-class t))))))

(defn- builder-setter
  "Pick the builder overload for `method-name` that should receive `value`.
  Optional overloads are never used. Plain-typed overloads beat the raw
  JsonField/JsonValue/MultipartField ones (which would otherwise receive an
  unconverted or wire-mangled value), and among plain overloads one that
  already accepts `value` as-is (e.g. InputStream vs byte[] vs Path) wins,
  then the one taking the field's declared type (a union rather than one of
  its variant shortcuts)."
  ^java.lang.reflect.Method [builder method-name value]
  (let [param-type (fn [^java.lang.reflect.Method m] (aget (.getParameterTypes m) 0))
        candidates (filter #(and (= method-name (.getName ^java.lang.reflect.Method %))
                                 (= 1 (alength (.getParameterTypes ^java.lang.reflect.Method %)))
                                 (not= java.util.Optional (param-type %)))
                           (.getMethods (class builder)))
        plain (remove #(contains? wrapper-param-types (param-type %)) candidates)
        declared (when (next plain) (declared-field-type builder method-name))]
    (or (first (filter #(instance? (param-type %) value) plain))
        (first (filter #(= declared (param-type %)) plain))
        (first plain)
        (first candidates))))

(defn- ->dynamic-params [class-or-name opts]
  (let [^Class param-class (if (instance? Class class-or-name)
                             class-or-name
                             (Class/forName class-or-name))
        builder (dynamic-static-call param-class "builder")]
    (doseq [[key value] opts :when (some? value)]
      (let [method (builder-setter builder (camel-key key) value)]
        (when-not method
          (throw (ex-info (str "Unknown option " key " for " (.getName param-class))
                          {:anthropic/error :invalid-option :key key})))
        (try
          (.invoke method builder
                   (object-array
                    [(dynamic-value (aget (.getParameterTypes method) 0)
                                    (aget (.getGenericParameterTypes method) 0)
                                    value)]))
          (catch java.lang.reflect.InvocationTargetException e
            (throw (or (.getCause e) e))))))
    (dynamic-call builder "build")))

(defn- beta-organization [^AnthropicClient client]
  (-> (.beta client) (.organization)))

(defn- stable-organization [^AnthropicClient client]
  (.organization client))

(defn- dynamic-list [service params]
  (let [page (dynamic-call service "list" params)
        pager (dynamic-call page "autoPager")]
    (mapv obj->clj (iterator-seq (dynamic-call pager "iterator")))))

;; ---- Organization ---------------------------------------------------------

(defn- organization->map [r]
  (let [m (obj->clj r)]
    {:id (:id m) :name (:name m)}))

(defn get-organization
  "Retrieve the caller's organization, as `{:id ... :name ...}`."
  [^AnthropicClient client]
  (with-api-errors
    (organization->map (-> (.organization client) (.retrieve)))))

;; ---- Compliance settings --------------------------------------------------

(defn- ->compliance-state [state]
  (case (check-enum! state #{:enabled :disabled} :state)
    :enabled (com.anthropic.models.organization.compliancesettings.ComplianceSettingsStateParam/ofEnabled
              (.build (com.anthropic.models.organization.compliancesettings.ComplianceSettingsStateEnabledParam/builder)))
    :disabled (com.anthropic.models.organization.compliancesettings.ComplianceSettingsStateParam/ofDisabled
               (.build (com.anthropic.models.organization.compliancesettings.ComplianceSettingsStateDisabledParam/builder)))))

(defn- ->compliance-update-params ^ComplianceSettingUpdateParams [{:keys [state]}]
  (when-not state (missing-key! :state))
  (let [b (ComplianceSettingUpdateParams/builder)
        ^com.anthropic.models.organization.compliancesettings.ComplianceSettingsStateParam state-value
        (->compliance-state state)]
    (.state b state-value)
    (.build b)))

(defn- compliance-settings->map [^OrganizationComplianceSettings settings]
  {:state (kw<- (.asString (.type (.state settings))))})

(defn get-compliance-settings
  "Retrieve organization compliance settings as `{:state :enabled|:disabled}`."
  [^AnthropicClient client]
  (with-api-errors
    (compliance-settings->map (-> (.organization client)
                                  (.complianceSettings) (.retrieve)))))

(defn update-compliance-settings
  "Update organization compliance settings with `{:state :enabled|:disabled}`."
  [^AnthropicClient client changes]
  (with-api-errors
    (compliance-settings->map (-> (.organization client)
                                  (.complianceSettings)
                                  (.update (->compliance-update-params changes))))))

;; ---- Users ----------------------------------------------------------------

(defn- org-user->map [^com.anthropic.models.organization.users.OrganizationUser r]
  {:id (.id r)
   :added-at (str (.addedAt r))
   :email (.email r)
   :name (.name r)
   :role (kw<- (.asString ^com.anthropic.models.organization.OrganizationRole (.role r)))})

(defn get-org-user
  "Retrieve one organization user by id."
  [^AnthropicClient client ^String user-id]
  (with-api-errors
    (org-user->map (-> (.organization client) (.users) (.retrieve user-id)))))

(defn update-org-user
  "Update an organization user's `:role` (one of the organization roles)."
  [^AnthropicClient client ^String user-id {:keys [role]}]
  (with-api-errors
    (let [b (com.anthropic.models.organization.users.UserUpdateParams/builder)]
      (.userId b ^String user-id)
      (when role
        (.role b (com.anthropic.models.organization.users.UserUpdateParams$Role/of
                  (->wire (check-enum! role user-roles :role)))))
      (org-user->map (-> (.organization client) (.users) (.update (.build b)))))))

(defn list-org-users
  "List organization users. Options: `:limit`, `:after-id`, `:before-id`,
  `:email`, `:roles` (a seq of role strings)."
  ([^AnthropicClient client] (list-org-users client {}))
  ([^AnthropicClient client {:keys [limit after-id before-id email roles]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.users.UserListParams/builder)]
       (when limit (.limit b (long limit)))
       (when after-id (.afterId b ^String after-id))
       (when before-id (.beforeId b ^String before-id))
       (when email (.email b ^String email))
       (when (seq roles) (.roles b ^java.util.List (mapv str roles)))
       (mapv org-user->map (.autoPager (-> (.organization client) (.users)
                                           (.list (.build b)))))))))

(defn remove-org-user
  "Remove a user from the organization. Returns the removal response as a map."
  [^AnthropicClient client ^String user-id]
  (with-api-errors
    (obj->clj (-> (.organization client) (.users) (.remove user-id)))))

(defn sign-out-org-user
  "Sign an organization user out of every session (beta). Returns the user
  map, shaped like `get-org-user`."
  [^AnthropicClient client ^String user-id]
  (when-not user-id (missing-key! :user-id))
  (with-api-errors
    (let [^com.anthropic.models.beta.organization.users.BetaOrganizationUser r
          (-> (.beta client) (.organization) (.users)
              (.signOut (-> (com.anthropic.models.beta.organization.users.UserSignOutParams/builder)
                            (.userId user-id)
                            (.build))))]
      {:id (.id r)
       :added-at (str (.addedAt r))
       :email (.email r)
       :name (.name r)
       :role (kw<- (.asString ^com.anthropic.models.beta.organization.BetaOrganizationRole (.role r)))})))

;; ---- API keys -------------------------------------------------------------

(defn- api-key->map [^com.anthropic.models.beta.organization.apikeys.BetaApiKey r]
  {:id (.id r)
   :created-at (str (.createdAt r))
   :created-by (obj->clj (unopt (.createdBy r)))
   :expires-at (some-> (.expiresAt r) unopt str)
   :name (.name r)
   :partial-key-hint (unopt (.partialKeyHint r))
   :principal (obj->clj (unopt (.principal r)))
   :scope (obj->clj (.scope r))
   :status (kw<- (.asString ^com.anthropic.models.beta.organization.apikeys.BetaApiKey$Status (.status r)))
   :workspace-id (unopt (.workspaceId r))})

(defn get-api-key
  "Retrieve one organization API key by id."
  [^AnthropicClient client ^String api-key-id]
  (with-api-errors
    (let [b (com.anthropic.models.beta.organization.apikeys.ApiKeyRetrieveParams/builder)]
      (.apiKeyId b ^String api-key-id)
      (api-key->map (-> (.beta client) (.organization) (.apiKeys) (.retrieve (.build b)))))))

(defn update-api-key
  "Update an API key's `:name` and/or `:status` (`:active`, `:archived`,
  `:inactive`)."
  [^AnthropicClient client ^String api-key-id {:keys [name status]}]
  (with-api-errors
    (let [b (com.anthropic.models.beta.organization.apikeys.ApiKeyUpdateParams/builder)]
      (.apiKeyId b ^String api-key-id)
      (when name (.name b ^String name))
      (when status
        (.status b (com.anthropic.models.beta.organization.apikeys.ApiKeyUpdateParams$Status/of
                    (->wire (check-enum! status api-key-update-statuses :status)))))
      (api-key->map (-> (.beta client) (.organization) (.apiKeys) (.update (.build b)))))))

(defn list-api-keys
  "List organization API keys. Options: `:limit`, `:after-id`, `:before-id`,
  `:status` (`:active`/`:archived`/`:expired`/`:inactive`), `:workspace-id`,
  `:created-by-user-id`."
  ([^AnthropicClient client] (list-api-keys client {}))
  ([^AnthropicClient client {:keys [limit after-id before-id status workspace-id created-by-user-id]}]
   (with-api-errors
     (let [b (com.anthropic.models.beta.organization.apikeys.ApiKeyListParams/builder)]
       (when limit (.limit b (long limit)))
       (when after-id (.afterId b ^String after-id))
       (when before-id (.beforeId b ^String before-id))
       (when workspace-id (.workspaceId b ^String workspace-id))
       (when created-by-user-id (.createdByUserId b ^String created-by-user-id))
       (when status
         (.status b (com.anthropic.models.beta.organization.apikeys.ApiKeyListParams$Status/of
                     (->wire (check-enum! status api-key-statuses :status)))))
       (mapv api-key->map (.autoPager (-> (.beta client) (.organization) (.apiKeys)
                                          (.list (.build b)))))))))

(declare admin-call stable-admin-call)

;; ---- External keys --------------------------------------------------------

(defn- external-key->map [^com.anthropic.models.organization.externalkeys.ExternalKey r]
  {:id (.id r)
   :attachment (obj->clj (.attachment r))
   :created-at (str (.createdAt r))
   :display-name (unopt (.displayName r))
   :geo (.geo r)
   :provider-config (obj->clj (.providerConfig r))
   :updated-at (str (.updatedAt r))})

(defn create-external-key
  "Create an external key. Provide a provider config as one of
  `:aws-provider-config`/`:gcp-provider-config` (a key name string) or
  `:provider-config` (a ready SDK config object). Options: `:display-name`,
  `:geo` (`:us`)."
  [^AnthropicClient client {:keys [display-name geo aws-provider-config gcp-provider-config provider-config]}]
  (with-api-errors
    (let [b (com.anthropic.models.organization.externalkeys.ExternalKeyCreateParams/builder)]
      (cond
        aws-provider-config (.awsProviderConfig b ^String aws-provider-config)
        gcp-provider-config (.gcpProviderConfig b ^String gcp-provider-config)
        provider-config (.providerConfig b ^com.anthropic.models.organization.externalkeys.ExternalKeyCreateParams$ProviderConfig provider-config))
      (when display-name (.displayName b ^String display-name))
      (when geo
        (.geo b (com.anthropic.models.organization.externalkeys.ExternalKeyCreateParams$Geo/of
                 (->wire (check-enum! geo geos :geo)))))
      (external-key->map (-> (.organization client) (.externalKeys)
                             (.create (.build b)))))))

(defn get-external-key
  "Retrieve one external key by id."
  [^AnthropicClient client ^String external-key-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.externalkeys.ExternalKeyRetrieveParams/builder)]
      (.externalKeyId b ^String external-key-id)
      (external-key->map (-> (.organization client) (.externalKeys)
                             (.retrieve (.build b)))))))

(defn update-external-key
  "Update an external key's `:display-name`, provider config
  (`:aws-provider-config`/`:gcp-provider-config`/`:provider-config`), or `:geo`."
  [^AnthropicClient client ^String external-key-id
   {:keys [display-name geo aws-provider-config gcp-provider-config provider-config]}]
  (with-api-errors
    (let [b (com.anthropic.models.organization.externalkeys.ExternalKeyUpdateParams/builder)]
      (.externalKeyId b ^String external-key-id)
      (cond
        aws-provider-config (.awsProviderConfig b ^String aws-provider-config)
        gcp-provider-config (.gcpProviderConfig b ^String gcp-provider-config)
        provider-config (.providerConfig b ^com.anthropic.models.organization.externalkeys.ExternalKeyUpdateParams$ProviderConfig provider-config))
      (when display-name (.displayName b ^String display-name))
      (when geo
        (.geo b (com.anthropic.models.organization.externalkeys.ExternalKeyUpdateParams$Geo/of
                 (->wire (check-enum! geo geos :geo)))))
      (external-key->map (-> (.organization client) (.externalKeys)
                             (.update (.build b)))))))

(defn list-external-keys
  "List external keys. Options: `:limit`, `:page`."
  ([^AnthropicClient client] (list-external-keys client {}))
  ([^AnthropicClient client {:keys [limit page]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.externalkeys.ExternalKeyListParams/builder)]
       (when limit (.limit b (long limit)))
       (when page (.page b ^String page))
       (mapv external-key->map (.autoPager (-> (.organization client) (.externalKeys)
                                               (.list (.build b)))))))))

(defn delete-external-key
  "Delete an external key by id. Returns the delete response as a map."
  [^AnthropicClient client ^String external-key-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.externalkeys.ExternalKeyDeleteParams/builder)]
      (.externalKeyId b ^String external-key-id)
      (obj->clj (-> (.organization client) (.externalKeys) (.delete (.build b)))))))

(defn validate-external-key
  "Validate an external key by id. Returns the validation response as a map."
  [^AnthropicClient client ^String external-key-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.externalkeys.ExternalKeyValidateParams/builder)]
      (.externalKeyId b ^String external-key-id)
      (obj->clj (-> (.organization client) (.externalKeys) (.validate (.build b)))))))

;; ---- Invites --------------------------------------------------------------

(defn- invite->map [^com.anthropic.models.organization.invites.OrganizationInvite r]
  {:id (.id r)
   :accepted-at (some-> (.acceptedAt r) unopt str)
   :email (.email r)
   :expires-at (str (.expiresAt r))
   :invited-at (str (.invitedAt r))
   :rbac-group-ids (vec (.rbacGroupIds r))
   :role (kw<- (.asString ^com.anthropic.models.organization.OrganizationRole (.role r)))
   :status (kw<- (.asString ^com.anthropic.models.organization.invites.OrganizationInvite$Status (.status r)))})

(defn create-invite
  "Create an organization invite. Requires `:email` and `:role` (one of the
  invite roles). Optional `:rbac-group-ids` (a seq of strings)."
  [^AnthropicClient client {:keys [email role rbac-group-ids]}]
  (with-api-errors
    (when-not email (missing-key! :email))
    (when-not role (missing-key! :role))
    (let [b (com.anthropic.models.organization.invites.InviteCreateParams/builder)]
      (.email b ^String email)
      (.role b (com.anthropic.models.organization.invites.InviteCreateParams$Role/of
                (->wire (check-enum! role invite-roles :role))))
      (when (seq rbac-group-ids) (.rbacGroupIds b ^java.util.List (mapv str rbac-group-ids)))
      (invite->map (-> (.organization client) (.invites) (.create (.build b)))))))

(defn get-invite
  "Retrieve one invite by id."
  [^AnthropicClient client ^String invite-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.invites.InviteRetrieveParams/builder)]
      (.inviteId b ^String invite-id)
      (invite->map (-> (.organization client) (.invites) (.retrieve (.build b)))))))

(defn list-invites
  "List invites. Options: `:limit`, `:after-id`, `:before-id`, `:email`,
  `:roles` (seq of role strings), `:statuses` (seq of `:accepted`/`:expired`/
  `:pending`)."
  ([^AnthropicClient client] (list-invites client {}))
  ([^AnthropicClient client {:keys [limit after-id before-id email roles statuses]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.invites.InviteListParams/builder)]
       (when limit (.limit b (long limit)))
       (when after-id (.afterId b ^String after-id))
       (when before-id (.beforeId b ^String before-id))
       (when email (.email b ^String email))
       (when (seq roles) (.roles b ^java.util.List (mapv str roles)))
       (when (seq statuses)
         (.statuses b ^java.util.List
                    (mapv #(com.anthropic.models.organization.invites.InviteListParams$Status/of
                            (->wire (check-enum! % invite-list-statuses :status)))
                          statuses)))
       (mapv invite->map (.autoPager (-> (.organization client) (.invites)
                                         (.list (.build b)))))))))

(defn delete-invite
  "Delete an invite by id. Returns the delete response as a map."
  [^AnthropicClient client ^String invite-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.invites.InviteDeleteParams/builder)]
      (.inviteId b ^String invite-id)
      (obj->clj (-> (.organization client) (.invites) (.delete (.build b)))))))

;; ---- Rate limits (organization) -------------------------------------------

(defn- ->rate-limit-group
  "Convert OrganizationRateLimit$Group union to Clojure map."
  [^com.anthropic.models.organization.ratelimits.OrganizationRateLimit$Group group]
  (when group
    (let [group-type (kw<- (.asString (.type group)))]
      (cond-> {:id (.id group) :type (name group-type)}
        (.isModel group)
        (assoc :display-name (.displayName ^com.anthropic.models.organization.ratelimits.OrganizationRateLimitModelGroup (.asModel group)))))))


(defn- rate-limit->map
  [^com.anthropic.models.organization.ratelimits.OrganizationRateLimit r]
  (cond-> {:id (.id r)
           :group (->rate-limit-group (.group r))
           :limits (mapv (fn [^com.anthropic.models.organization.ratelimits.OrganizationRateLimitValue limit]
                           {:type (.type limit)
                            :value (.value limit)})
                        (.limits r))}
    (some? (unopt (.models r)))
    (assoc :models (vec (unopt (.models r))))))


(defn list-rate-limits
  "List organization rate limits. Options: `:limit`, `:page`, `:model`,
  `:group-type` (`:batch`/`:files`/`:model-group`/`:skills`/`:token-count`/
  `:web-search`)."
  ([^AnthropicClient client] (list-rate-limits client {}))
  ([^AnthropicClient client {:keys [limit page model group-type]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.ratelimits.RateLimitListParams/builder)]
       (when limit (.limit b (long limit)))
       (when page (.page b ^String page))
       (when model (.model b ^String model))
       (when group-type
         (.groupType b (com.anthropic.models.organization.ratelimits.RateLimitListParams$GroupType/of
                        (->wire (check-enum! group-type group-types :group-type)))))
       (mapv rate-limit->map (.autoPager (-> (.organization client) (.rateLimits)
                                      (.list (.build b)))))))))

;; ---- Service accounts -----------------------------------------------------

(defn- service-account->map
  [^com.anthropic.models.organization.serviceaccounts.ServiceAccount r]
  {:id (.id r)
   :archived-at (some-> (.archivedAt r) unopt str)
   :archived-by-actor-id (unopt (.archivedByActorId r))
   :created-at (str (.createdAt r))
   :created-by-actor-id (unopt (.createdByActorId r))
   :description (unopt (.description r))
   :name (.name r)
   :organization-role (kw<- (.asString ^com.anthropic.models.organization.serviceaccounts.ServiceAccount$OrganizationRole (.organizationRole r)))
   :updated-at (str (.updatedAt r))
   :updated-by-actor-id (unopt (.updatedByActorId r))})

(defn create-service-account
  "Create a service account. Requires `:name`. Optional `:description`,
  `:organization-role` (`:admin`/`:developer`)."
  [^AnthropicClient client {:keys [name description organization-role]}]
  (with-api-errors
    (when-not name (missing-key! :name))
    (let [b (com.anthropic.models.organization.serviceaccounts.ServiceAccountCreateParams/builder)]
      (.name b ^String name)
      (when description (.description b ^String description))
      (when organization-role
        (.organizationRole b (com.anthropic.models.organization.serviceaccounts.ServiceAccountCreateParams$OrganizationRole/of
                              (->wire (check-enum! organization-role sa-org-roles :organization-role)))))
      (service-account->map (-> (.organization client) (.serviceAccounts)
                                (.create (.build b)))))))

(defn get-service-account
  "Retrieve one service account by id."
  [^AnthropicClient client ^String service-account-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.serviceaccounts.ServiceAccountRetrieveParams/builder)]
      (.serviceAccountId b ^String service-account-id)
      (service-account->map (-> (.organization client) (.serviceAccounts)
                                (.retrieve (.build b)))))))

(defn update-service-account
  "Update a service account's `:description` and/or `:organization-role`."
  [^AnthropicClient client ^String service-account-id {:keys [description organization-role]}]
  (with-api-errors
    (let [b (com.anthropic.models.organization.serviceaccounts.ServiceAccountUpdateParams/builder)]
      (.serviceAccountId b ^String service-account-id)
      (when description (.description b ^String description))
      (when organization-role
        (.organizationRole b (com.anthropic.models.organization.serviceaccounts.ServiceAccountUpdateParams$OrganizationRole/of
                              (->wire (check-enum! organization-role sa-org-roles :organization-role)))))
      (service-account->map (-> (.organization client) (.serviceAccounts)
                                (.update (.build b)))))))

(defn list-service-accounts
  "List service accounts. Options: `:limit`, `:page`, `:include-archived`."
  ([^AnthropicClient client] (list-service-accounts client {}))
  ([^AnthropicClient client {:keys [limit page include-archived]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.serviceaccounts.ServiceAccountListParams/builder)]
       (when limit (.limit b (long limit)))
       (when page (.page b ^String page))
       (when (some? include-archived) (.includeArchived b (boolean include-archived)))
       (mapv service-account->map (.autoPager (-> (.organization client) (.serviceAccounts)
                                                  (.list (.build b)))))))))

(defn archive-service-account
  "Archive a service account by id. Returns the archived service account."
  [^AnthropicClient client ^String service-account-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.serviceaccounts.ServiceAccountArchiveParams/builder)]
      (.serviceAccountId b ^String service-account-id)
      (service-account->map (-> (.organization client) (.serviceAccounts)
                                (.archive (.build b)))))))

;; ---- Service-account workspaces -------------------------------------------

(defn- sa-workspace-member->map
  [^com.anthropic.models.organization.serviceaccounts.ServiceAccountWorkspaceMember r]
  {:service-account-id (.serviceAccountId r)
   :workspace-id (.workspaceId r)
   :workspace-role (kw<- (.asString ^com.anthropic.models.organization.workspaces.WorkspaceRole (.workspaceRole r)))
   :created-by-actor-id (unopt (.createdByActorId r))
   :implicit (unopt (.implicit r))})

(defn add-service-account-workspace
  "Add a service account to a workspace with `:workspace-role` (a non-billing
  workspace role)."
  [^AnthropicClient client ^String service-account-id {:keys [workspace-id workspace-role]}]
  (with-api-errors
    (when-not workspace-id (missing-key! :workspace-id))
    (let [b (com.anthropic.models.organization.serviceaccounts.workspaces.WorkspaceAddParams/builder)]
      (.serviceAccountId b ^String service-account-id)
      (.workspaceId b ^String workspace-id)
      (when workspace-role
        (.workspaceRole b (com.anthropic.models.organization.workspaces.NoBillingWorkspaceRole/of
                           (->wire (check-enum! workspace-role no-billing-ws-roles :workspace-role)))))
      (sa-workspace-member->map (-> (.organization client) (.serviceAccounts)
                                    (.workspaces) (.add (.build b)))))))

(defn list-service-account-workspaces
  "List the workspaces a service account belongs to. Options: `:limit`, `:page`."
  ([^AnthropicClient client ^String service-account-id]
   (list-service-account-workspaces client service-account-id {}))
  ([^AnthropicClient client ^String service-account-id {:keys [limit page]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.serviceaccounts.workspaces.WorkspaceListParams/builder)]
       (.serviceAccountId b ^String service-account-id)
       (when limit (.limit b (long limit)))
       (when page (.page b ^String page))
       (mapv sa-workspace-member->map
             (.autoPager (-> (.organization client) (.serviceAccounts) (.workspaces)
                             (.list (.build b)))))))))

(defn remove-service-account-workspace
  "Remove a service account from a workspace. Returns the removal response map."
  [^AnthropicClient client ^String service-account-id ^String workspace-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.serviceaccounts.workspaces.WorkspaceRemoveParams/builder)]
      (.serviceAccountId b ^String service-account-id)
      (.workspaceId b ^String workspace-id)
      (obj->clj (-> (.organization client) (.serviceAccounts) (.workspaces)
                    (.remove (.build b)))))))

;; ---- Workspaces -----------------------------------------------------------

(defn- data-residency->map
  [^com.anthropic.models.organization.workspaces.DataResidency r]
  (let [allowed (.allowedInferenceGeos r)]
    {:allowed-inference-geos
     (cond
       (.isGeos allowed)
       (mapv #(kw<- (.asString
                     ^com.anthropic.models.organization.workspaces.AllowedInferenceGeo %))
             (.asGeos allowed))
       (.isUnrestricted allowed) :unrestricted)
     :default-inference-geo
     (kw<- (.asString
            ^com.anthropic.models.organization.workspaces.DataResidency$DefaultInferenceGeo
            (.defaultInferenceGeo r)))
     :workspace-geo
     (kw<- (.asString
            ^com.anthropic.models.organization.workspaces.DataResidency$WorkspaceGeo
            (.workspaceGeo r)))}))

(defn- workspace->map [^com.anthropic.models.organization.workspaces.Workspace r]
  {:id (.id r)
   :archived-at (some-> (.archivedAt r) unopt str)
   :compartment-id (.compartmentId r)
   :created-at (str (.createdAt r))
   :data-residency (data-residency->map (.dataResidency r))
   :display-color (.displayColor r)
   :external-key-id (unopt (.externalKeyId r))
   :name (.name r)
   :tags (obj->clj (.tags r))})

(defn create-workspace
  "Create a workspace. Requires `:name`. Optional `:display-color`,
  `:external-key-id`, and `:data-residency`/`:tags` as ready SDK config objects."
  [^AnthropicClient client {:keys [name display-color external-key-id data-residency tags]}]
  (with-api-errors
    (when-not name (missing-key! :name))
    (let [b (com.anthropic.models.organization.workspaces.WorkspaceCreateParams/builder)]
      (.name b ^String name)
      (when display-color (.displayColor b ^String display-color))
      (when external-key-id (.externalKeyId b ^String external-key-id))
      (when data-residency (.dataResidency b ^com.anthropic.models.organization.workspaces.DataResidencyCreateConfig data-residency))
      (when tags (.tags b ^com.anthropic.models.organization.workspaces.WorkspaceCreateParams$Tags tags))
      (workspace->map (-> (.organization client) (.workspaces) (.create (.build b)))))))

(defn get-workspace
  "Retrieve one workspace by id."
  [^AnthropicClient client ^String workspace-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.WorkspaceRetrieveParams/builder)]
      (.workspaceId b ^String workspace-id)
      (workspace->map (-> (.organization client) (.workspaces) (.retrieve (.build b)))))))

(defn update-workspace
  "Update a workspace's `:name`, `:display-color`, `:external-key-id`, or
  `:data-residency`/`:tags` (ready SDK config objects)."
  [^AnthropicClient client ^String workspace-id {:keys [name display-color external-key-id data-residency tags]}]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.WorkspaceUpdateParams/builder)]
      (.workspaceId b ^String workspace-id)
      (when name (.name b ^String name))
      (when display-color (.displayColor b ^String display-color))
      (when external-key-id (.externalKeyId b ^String external-key-id))
      (when data-residency (.dataResidency b ^com.anthropic.models.organization.workspaces.DataResidencyUpdateConfig data-residency))
      (when tags (.tags b ^com.anthropic.models.organization.workspaces.WorkspaceUpdateParams$Tags tags))
      (workspace->map (-> (.organization client) (.workspaces) (.update (.build b)))))))

(defn- ->workspace-list-params
  ^com.anthropic.models.organization.workspaces.WorkspaceListParams
  [{:keys [limit after-id before-id ids user-profile-ids include-archived include-default]}]
  (let [^com.anthropic.models.organization.workspaces.WorkspaceListParams$Builder b
        (com.anthropic.models.organization.workspaces.WorkspaceListParams/builder)]
    (when limit (.limit b (long limit)))
    (when after-id (.afterId b ^String after-id))
    (when before-id (.beforeId b ^String before-id))
    (when ids (.ids b ^java.util.List (mapv str ids)))
    (when user-profile-ids (.userProfileIds b ^java.util.List (mapv str user-profile-ids)))
    (when (some? include-archived) (.includeArchived b (boolean include-archived)))
    (when (some? include-default) (.includeDefault b (boolean include-default)))
    (.build b)))

(defn list-workspaces
  "List workspaces. Options: `:limit`, `:after-id`, `:before-id`, `:ids`,
  `:user-profile-ids`, `:include-archived`, and `:include-default`."
  ([^AnthropicClient client] (list-workspaces client {}))
  ([^AnthropicClient client opts]
   (with-api-errors
     (mapv workspace->map (.autoPager (-> (.organization client) (.workspaces)
                                          (.list (->workspace-list-params opts))))))))

(defn archive-workspace
  "Archive a workspace by id. Returns the archived workspace."
  [^AnthropicClient client ^String workspace-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.WorkspaceArchiveParams/builder)]
      (.workspaceId b ^String workspace-id)
      (workspace->map (-> (.organization client) (.workspaces) (.archive (.build b)))))))

;; ---- Workspace members ----------------------------------------------------

(defn- workspace-member->map
  [^com.anthropic.models.organization.workspaces.WorkspaceMember r]
  {:user-id (.userId r)
   :workspace-id (.workspaceId r)
   :workspace-role (kw<- (.asString ^com.anthropic.models.organization.workspaces.WorkspaceRole (.workspaceRole r)))})

(defn get-workspace-member
  "Retrieve one workspace member by workspace id and user id."
  [^AnthropicClient client ^String workspace-id ^String user-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.members.MemberRetrieveParams/builder)]
      (.workspaceId b ^String workspace-id)
      (.userId b ^String user-id)
      (workspace-member->map (-> (.organization client) (.workspaces) (.members)
                                 (.retrieve (.build b)))))))

(defn update-workspace-member
  "Update a workspace member's `:workspace-role` (any workspace role)."
  [^AnthropicClient client ^String workspace-id ^String user-id {:keys [workspace-role]}]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.members.MemberUpdateParams/builder)]
      (.workspaceId b ^String workspace-id)
      (.userId b ^String user-id)
      (when workspace-role
        (.workspaceRole b (com.anthropic.models.organization.workspaces.WorkspaceRole/of
                           (->wire (check-enum! workspace-role ws-roles :workspace-role)))))
      (workspace-member->map (-> (.organization client) (.workspaces) (.members)
                                 (.update (.build b)))))))

(defn list-workspace-members
  "List a workspace's members. Options: `:limit`, `:after-id`, `:before-id`."
  ([^AnthropicClient client ^String workspace-id]
   (list-workspace-members client workspace-id {}))
  ([^AnthropicClient client ^String workspace-id {:keys [limit after-id before-id]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.workspaces.members.MemberListParams/builder)]
       (.workspaceId b ^String workspace-id)
       (when limit (.limit b (long limit)))
       (when after-id (.afterId b ^String after-id))
       (when before-id (.beforeId b ^String before-id))
       (mapv workspace-member->map
             (.autoPager (-> (.organization client) (.workspaces) (.members)
                             (.list (.build b)))))))))

(defn add-workspace-member
  "Add a user to a workspace with `:workspace-role` (a non-billing workspace
  role)."
  [^AnthropicClient client ^String workspace-id {:keys [user-id workspace-role]}]
  (with-api-errors
    (when-not user-id (missing-key! :user-id))
    (let [b (com.anthropic.models.organization.workspaces.members.MemberAddParams/builder)]
      (.workspaceId b ^String workspace-id)
      (.userId b ^String user-id)
      (when workspace-role
        (.workspaceRole b (com.anthropic.models.organization.workspaces.NoBillingWorkspaceRole/of
                           (->wire (check-enum! workspace-role no-billing-ws-roles :workspace-role)))))
      (workspace-member->map (-> (.organization client) (.workspaces) (.members)
                                 (.add (.build b)))))))

(defn remove-workspace-member
  "Remove a user from a workspace. Returns the removal response as a map."
  [^AnthropicClient client ^String workspace-id ^String user-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.members.MemberRemoveParams/builder)]
      (.workspaceId b ^String workspace-id)
      (.userId b ^String user-id)
      (obj->clj (-> (.organization client) (.workspaces) (.members)
                    (.remove (.build b)))))))


(defn- ->workspace-rate-limit-group
  "Convert WorkspaceRateLimit$Group union to Clojure map."
  [^com.anthropic.models.organization.workspaces.ratelimits.WorkspaceRateLimit$Group group]
  (when group
    (let [group-type (kw<- (.asString (.type group)))]
      (cond-> {:id (.id group) :type (name group-type)}
        (.isModel group)
        (assoc :display-name (.displayName ^com.anthropic.models.organization.ratelimits.OrganizationRateLimitModelGroup (.asModel group)))))))

(defn- workspace-rate-limit->map
  [^com.anthropic.models.organization.workspaces.ratelimits.WorkspaceRateLimit r]
  (cond-> {:rate-limit-id (.rateLimitId r)
           :workspace-id (.workspaceId r)
           :group (->workspace-rate-limit-group (.group r))
           :limits (mapv (fn [^com.anthropic.models.organization.workspaces.ratelimits.WorkspaceRateLimitValue limit]
                           (cond-> {:type (.type limit)
                                    :value (.value limit)}
                             (some? (unopt (.orgLimit limit)))
                             (assoc :org-limit (unopt (.orgLimit limit)))
                             (some? (unopt (.asKnown (._source limit))))
                             (assoc :source (obj->clj (unopt (.asKnown (._source limit)))))))
                        (.limits r))}
    (some? (unopt (.models r)))
    (assoc :models (vec (unopt (.models r))))))

;; ---- Workspace rate limits ------------------------------------------------

(defn- ->workspace-rate-limit-list-params
  [workspace-id {:keys [limit page group-type include-inherited]}]
  (let [b (com.anthropic.models.organization.workspaces.ratelimits.RateLimitListParams/builder)]
    (.workspaceId b ^String workspace-id)
    (when limit (.limit b (long limit)))
    (when page (.page b ^String page))
    (when (some? include-inherited) (.includeInherited b (boolean include-inherited)))
    (when group-type
      (.groupType b (com.anthropic.models.organization.workspaces.ratelimits.RateLimitListParams$GroupType/of
                    (->wire (check-enum! group-type group-types :group-type)))))
    (.build b)))

(defn list-workspace-rate-limits
  "List a workspace's rate limits. Options: `:limit`, `:page`, `:group-type`,
  and `:include-inherited`."
  ([^AnthropicClient client ^String workspace-id]
   (list-workspace-rate-limits client workspace-id {}))
  ([^AnthropicClient client ^String workspace-id opts]
   (with-api-errors
     (let [params (->workspace-rate-limit-list-params workspace-id opts)]
       (mapv workspace-rate-limit->map (.autoPager (-> (.organization client) (.workspaces) (.rateLimits)
                                      (.list params))))))))

(defn update-workspace-rate-limit
  "Update a workspace rate limit. Requires `:limits`, a seq of
  `{:type :requests-per-minute :value 100}` maps; a nil `:value` clears that
  override. Returns the updated rate limit map."
  [^AnthropicClient client ^String workspace-id ^String rate-limit-id {:keys [limits] :as changes}]
  (when-not (seq limits) (missing-key! :limits))
  (with-api-errors
    (let [^com.anthropic.models.organization.workspaces.ratelimits.RateLimitUpdateParams params
          (->dynamic-params "com.anthropic.models.organization.workspaces.ratelimits.RateLimitUpdateParams"
                            (assoc changes :workspace-id workspace-id :rate-limit-id rate-limit-id))]
      (workspace-rate-limit->map (-> (.organization client) (.workspaces) (.rateLimits)
                                     (.update params))))))

;; ---- Workspace service accounts -------------------------------------------

(defn get-workspace-service-account
  "Retrieve a service account's membership in a workspace."
  [^AnthropicClient client ^String workspace-id ^String service-account-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.serviceaccounts.ServiceAccountRetrieveParams/builder)]
      (.workspaceId b ^String workspace-id)
      (.serviceAccountId b ^String service-account-id)
      (sa-workspace-member->map (-> (.organization client) (.workspaces) (.serviceAccounts)
                                    (.retrieve (.build b)))))))

(defn update-workspace-service-account
  "Update a workspace service account's `:workspace-role` (a non-billing role)."
  [^AnthropicClient client ^String workspace-id ^String service-account-id {:keys [workspace-role]}]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.serviceaccounts.ServiceAccountUpdateParams/builder)]
      (.workspaceId b ^String workspace-id)
      (.serviceAccountId b ^String service-account-id)
      (when workspace-role
        (.workspaceRole b (com.anthropic.models.organization.workspaces.NoBillingWorkspaceRole/of
                           (->wire (check-enum! workspace-role no-billing-ws-roles :workspace-role)))))
      (sa-workspace-member->map (-> (.organization client) (.workspaces) (.serviceAccounts)
                                    (.update (.build b)))))))

(defn list-workspace-service-accounts
  "List a workspace's service accounts. Options: `:limit`, `:page`."
  ([^AnthropicClient client ^String workspace-id]
   (list-workspace-service-accounts client workspace-id {}))
  ([^AnthropicClient client ^String workspace-id {:keys [limit page]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.workspaces.serviceaccounts.ServiceAccountListParams/builder)]
       (.workspaceId b ^String workspace-id)
       (when limit (.limit b (long limit)))
       (when page (.page b ^String page))
       (mapv sa-workspace-member->map
             (.autoPager (-> (.organization client) (.workspaces) (.serviceAccounts)
                             (.list (.build b)))))))))

(defn add-workspace-service-account
  "Add a service account to a workspace with `:workspace-role` (non-billing)."
  [^AnthropicClient client ^String workspace-id {:keys [service-account-id workspace-role]}]
  (with-api-errors
    (when-not service-account-id (missing-key! :service-account-id))
    (let [b (com.anthropic.models.organization.workspaces.serviceaccounts.ServiceAccountAddParams/builder)]
      (.workspaceId b ^String workspace-id)
      (.serviceAccountId b ^String service-account-id)
      (when workspace-role
        (.workspaceRole b (com.anthropic.models.organization.workspaces.NoBillingWorkspaceRole/of
                           (->wire (check-enum! workspace-role no-billing-ws-roles :workspace-role)))))
      (sa-workspace-member->map (-> (.organization client) (.workspaces) (.serviceAccounts)
                                    (.add (.build b)))))))

(defn remove-workspace-service-account
  "Remove a service account from a workspace. Returns the removal response map."
  [^AnthropicClient client ^String workspace-id ^String service-account-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.workspaces.serviceaccounts.ServiceAccountRemoveParams/builder)]
      (.workspaceId b ^String workspace-id)
      (.serviceAccountId b ^String service-account-id)
      (obj->clj (-> (.organization client) (.workspaces) (.serviceAccounts)
                    (.remove (.build b)))))))

;; ---- Federation issuers ---------------------------------------------------

(defn- federation-issuer->map
  [^com.anthropic.models.organization.federation.issuers.FederationIssuer r]
  {:id (.id r)
   :archived-at (some-> (.archivedAt r) unopt str)
   :archived-by-actor-id (unopt (.archivedByActorId r))
   :check-jti (.checkJti r)
   :created-at (str (.createdAt r))
   :created-by-actor-id (unopt (.createdByActorId r))
   :issuer-url (.issuerUrl r)
   :jwks (obj->clj (.jwks r))
   :jwks-polling-disabled-at (some-> (.jwksPollingDisabledAt r) unopt str)
   :max-jwt-lifetime-seconds (.maxJwtLifetimeSeconds r)
   :name (.name r)
   :poll-status (obj->clj (unopt (.pollStatus r)))
   :updated-at (str (.updatedAt r))
   :updated-by-actor-id (unopt (.updatedByActorId r))})

(defn create-federation-issuer
  "Create a federation issuer. Requires `:name` and `:issuer-url`. JWKS via
  `:explicit-url-jwks` (a URL string) or `:jwks` (a ready SDK JWKS object).
  Optional `:check-jti`, `:max-jwt-lifetime-seconds`."
  [^AnthropicClient client {:keys [name issuer-url explicit-url-jwks jwks check-jti max-jwt-lifetime-seconds]}]
  (with-api-errors
    (when-not name (missing-key! :name))
    (when-not issuer-url (missing-key! :issuer-url))
    (let [b (com.anthropic.models.organization.federation.issuers.IssuerCreateParams/builder)]
      (.name b ^String name)
      (.issuerUrl b ^String issuer-url)
      (when explicit-url-jwks (.explicitUrlJwks b ^String explicit-url-jwks))
      (when jwks (.jwks b ^com.anthropic.models.organization.federation.issuers.IssuerCreateParams$Jwks jwks))
      (when (some? check-jti) (.checkJti b (boolean check-jti)))
      (when max-jwt-lifetime-seconds (.maxJwtLifetimeSeconds b (long max-jwt-lifetime-seconds)))
      (federation-issuer->map (-> (.organization client) (.federation) (.issuers)
                                  (.create (.build b)))))))

(defn get-federation-issuer
  "Retrieve one federation issuer by id."
  [^AnthropicClient client ^String issuer-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.federation.issuers.IssuerRetrieveParams/builder)]
      (.federationIssuerId b ^String issuer-id)
      (federation-issuer->map (-> (.organization client) (.federation) (.issuers)
                                  (.retrieve (.build b)))))))

(defn update-federation-issuer
  "Update a federation issuer's `:name`, `:issuer-url`, JWKS
  (`:explicit-url-jwks`/`:jwks`), `:check-jti`, `:max-jwt-lifetime-seconds`, or
  `:jwks-polling-disabled`."
  [^AnthropicClient client ^String issuer-id
   {:keys [name issuer-url explicit-url-jwks jwks check-jti max-jwt-lifetime-seconds jwks-polling-disabled]}]
  (with-api-errors
    (let [b (com.anthropic.models.organization.federation.issuers.IssuerUpdateParams/builder)]
      (.federationIssuerId b ^String issuer-id)
      (when name (.name b ^String name))
      (when issuer-url (.issuerUrl b ^String issuer-url))
      (when explicit-url-jwks (.explicitUrlJwks b ^String explicit-url-jwks))
      (when jwks (.jwks b ^com.anthropic.models.organization.federation.issuers.IssuerUpdateParams$Jwks jwks))
      (when (some? check-jti) (.checkJti b (boolean check-jti)))
      (when max-jwt-lifetime-seconds (.maxJwtLifetimeSeconds b (long max-jwt-lifetime-seconds)))
      (when (some? jwks-polling-disabled) (.jwksPollingDisabled b (boolean jwks-polling-disabled)))
      (federation-issuer->map (-> (.organization client) (.federation) (.issuers)
                                  (.update (.build b)))))))

(defn list-federation-issuers
  "List federation issuers. Options: `:limit`, `:page`, `:include-archived`."
  ([^AnthropicClient client] (list-federation-issuers client {}))
  ([^AnthropicClient client {:keys [limit page include-archived]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.federation.issuers.IssuerListParams/builder)]
       (when limit (.limit b (long limit)))
       (when page (.page b ^String page))
       (when (some? include-archived) (.includeArchived b (boolean include-archived)))
       (mapv federation-issuer->map
             (.autoPager (-> (.organization client) (.federation) (.issuers)
                             (.list (.build b)))))))))

(defn archive-federation-issuer
  "Archive a federation issuer by id. Returns the archived issuer."
  [^AnthropicClient client ^String issuer-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.federation.issuers.IssuerArchiveParams/builder)]
      (.federationIssuerId b ^String issuer-id)
      (federation-issuer->map (-> (.organization client) (.federation) (.issuers)
                                  (.archive (.build b)))))))

;; ---- Federation rules -----------------------------------------------------

(defn- federation-rule->map
  [^com.anthropic.models.beta.organization.federation.rules.BetaFederationRule r]
  {:id (.id r)
   :applies-to-all-workspaces (.appliesToAllWorkspaces r)
   :archived-at (some-> (.archivedAt r) unopt str)
   :archived-by-actor-id (unopt (.archivedByActorId r))
   :attributes (obj->clj (unopt (.attributes r)))
   :created-at (str (.createdAt r))
   :created-by-actor-id (unopt (.createdByActorId r))
   :description (unopt (.description r))
   :issuer-id (.issuerId r)
   :issuer-name (unopt (.issuerName r))
   :match (obj->clj (.match r))
   :name (.name r)
   :oauth-scope (.oauthScope r)
   :target (obj->clj (.target r))
   :token-lifetime-seconds (.tokenLifetimeSeconds r)
   :updated-at (str (.updatedAt r))
   :updated-by-actor-id (unopt (.updatedByActorId r))
   :workspace-id (unopt (.workspaceId r))
   :workspace-ids (vec (.workspaceIds r))})

(defn- ->target
  ^com.anthropic.models.beta.organization.federation.rules.BetaServiceAccountTarget
  [target]
  (if (instance? com.anthropic.models.beta.organization.federation.rules.BetaServiceAccountTarget target)
    target
    (let [{:keys [service-account-id service-account-name]} target
          b (com.anthropic.models.beta.organization.federation.rules.BetaServiceAccountTarget/builder)]
      (.serviceAccountId b ^String service-account-id)
      (when service-account-name (.serviceAccountName b ^String service-account-name))
      (.build b))))

(defn- ->match
  ^com.anthropic.models.beta.organization.federation.rules.BetaFederationRuleMatch
  [match]
  (if (instance? com.anthropic.models.beta.organization.federation.rules.BetaFederationRuleMatch match)
    match
    (let [{:keys [audience condition subject-prefix claims]} match
          b (com.anthropic.models.beta.organization.federation.rules.BetaFederationRuleMatch/builder)]
      (when audience (.audience b ^String audience))
      (when condition (.condition b ^String condition))
      (when subject-prefix (.subjectPrefix b ^String subject-prefix))
      (when claims (.claims b ^com.anthropic.models.beta.organization.federation.rules.BetaFederationRuleMatch$Claims claims))
      (.build b))))

(defn create-federation-rule
  "Create a federation rule. Requires `:name`, `:issuer-id`, `:oauth-scope`,
  `:token-lifetime-seconds`, and `:target` (a map `{:service-account-id ...}`
  or a ready SDK target). Optional `:description`, `:applies-to-all-workspaces`,
  `:workspace-id`, and `:match` (a map of `:audience`/`:condition`/
  `:subject-prefix`/`:claims`, or a ready SDK match)."
  [^AnthropicClient client
   {:keys [name issuer-id oauth-scope token-lifetime-seconds target description
           applies-to-all-workspaces workspace-id match]}]
  (with-api-errors
    (when-not name (missing-key! :name))
    (when-not issuer-id (missing-key! :issuer-id))
    (when-not oauth-scope (missing-key! :oauth-scope))
    (when-not token-lifetime-seconds (missing-key! :token-lifetime-seconds))
    (when-not target (missing-key! :target))
    (let [b (com.anthropic.models.beta.organization.federation.rules.RuleCreateParams/builder)]
      (.name b ^String name)
      (.issuerId b ^String issuer-id)
      (.oauthScope b ^String oauth-scope)
      (.tokenLifetimeSeconds b (long token-lifetime-seconds))
      (.target b (->target target))
      (when description (.description b ^String description))
      (when (some? applies-to-all-workspaces) (.appliesToAllWorkspaces b (boolean applies-to-all-workspaces)))
      (when workspace-id (.workspaceId b ^String workspace-id))
      (when match (.match b (->match match)))
      (federation-rule->map (-> (.beta client) (.organization) (.federation) (.rules)
                                (.create (.build b)))))))

(defn get-federation-rule
  "Retrieve one federation rule by id."
  [^AnthropicClient client ^String rule-id]
  (with-api-errors
    (let [b (com.anthropic.models.beta.organization.federation.rules.RuleRetrieveParams/builder)]
      (.federationRuleId b ^String rule-id)
      (federation-rule->map (-> (.beta client) (.organization) (.federation) (.rules)
                                (.retrieve (.build b)))))))

(defn update-federation-rule
  "Update a federation rule's `:name`, `:description`, `:oauth-scope`,
  `:token-lifetime-seconds`, `:applies-to-all-workspaces`, `:workspace-id`,
  `:target`, or `:match`."
  [^AnthropicClient client ^String rule-id
   {:keys [name description oauth-scope token-lifetime-seconds applies-to-all-workspaces
           workspace-id target match]}]
  (with-api-errors
    (let [b (com.anthropic.models.beta.organization.federation.rules.RuleUpdateParams/builder)]
      (.federationRuleId b ^String rule-id)
      (when name (.name b ^String name))
      (when description (.description b ^String description))
      (when oauth-scope (.oauthScope b ^String oauth-scope))
      (when token-lifetime-seconds (.tokenLifetimeSeconds b (long token-lifetime-seconds)))
      (when (some? applies-to-all-workspaces) (.appliesToAllWorkspaces b (boolean applies-to-all-workspaces)))
      (when workspace-id (.workspaceId b ^String workspace-id))
      (when target (.target b (->target target)))
      (when match (.match b (->match match)))
      (federation-rule->map (-> (.beta client) (.organization) (.federation) (.rules)
                                (.update (.build b)))))))

(defn list-federation-rules
  "List federation rules. Options: `:limit`, `:page`, `:include-archived`,
  `:issuer-id`."
  ([^AnthropicClient client] (list-federation-rules client {}))
  ([^AnthropicClient client {:keys [limit page include-archived issuer-id]}]
   (with-api-errors
     (let [b (com.anthropic.models.beta.organization.federation.rules.RuleListParams/builder)]
       (when limit (.limit b (long limit)))
       (when page (.page b ^String page))
       (when (some? include-archived) (.includeArchived b (boolean include-archived)))
       (when issuer-id (.issuerId b ^String issuer-id))
       (mapv federation-rule->map
             (.autoPager (-> (.beta client) (.organization) (.federation) (.rules)
                             (.list (.build b)))))))))

(defn archive-federation-rule
  "Archive a federation rule by id. Returns the archived rule."
  [^AnthropicClient client ^String rule-id]
  (with-api-errors
    (let [b (com.anthropic.models.beta.organization.federation.rules.RuleArchiveParams/builder)]
      (.federationRuleId b ^String rule-id)
      (federation-rule->map (-> (.beta client) (.organization) (.federation) (.rules)
                                (.archive (.build b)))))))

;; ---- Federation rule workspaces -------------------------------------------

(defn- rule-workspace->map
  [^com.anthropic.models.organization.federation.rules.FederationRuleWorkspace r]
  {:federation-rule-id (.federationRuleId r)
   :workspace-id (.workspaceId r)
   :created-at (str (.createdAt r))
   :created-by-actor-id (unopt (.createdByActorId r))
   :workspace-name (unopt (.workspaceName r))})

(defn add-federation-rule-workspace
  "Attach a workspace to a federation rule."
  [^AnthropicClient client ^String rule-id ^String workspace-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.federation.rules.workspaces.WorkspaceAddParams/builder)]
      (.federationRuleId b ^String rule-id)
      (.workspaceId b ^String workspace-id)
      (rule-workspace->map (-> (.organization client) (.federation) (.rules) (.workspaces)
                               (.add (.build b)))))))

(defn list-federation-rule-workspaces
  "List the workspaces attached to a federation rule. Options: `:limit`, `:page`."
  ([^AnthropicClient client ^String rule-id]
   (list-federation-rule-workspaces client rule-id {}))
  ([^AnthropicClient client ^String rule-id {:keys [limit page]}]
   (with-api-errors
     (let [b (com.anthropic.models.organization.federation.rules.workspaces.WorkspaceListParams/builder)]
       (.federationRuleId b ^String rule-id)
       (when limit (.limit b (long limit)))
       (when page (.page b ^String page))
       (mapv rule-workspace->map
             (.autoPager (-> (.organization client) (.federation) (.rules) (.workspaces)
                             (.list (.build b)))))))))

(defn remove-federation-rule-workspace
  "Detach a workspace from a federation rule. Returns the removal response map."
  [^AnthropicClient client ^String rule-id ^String workspace-id]
  (with-api-errors
    (let [b (com.anthropic.models.organization.federation.rules.workspaces.WorkspaceRemoveParams/builder)]
      (.federationRuleId b ^String rule-id)
      (.workspaceId b ^String workspace-id)
      (obj->clj (-> (.organization client) (.federation) (.rules) (.workspaces)
                    (.remove (.build b)))))))

;; ---- Organization administration -----------------------------------------

(defn- analytics [client] (dynamic-call (stable-organization client) "analytics"))
(defn- analytics-list [client path params opts]
  (dynamic-list (reduce dynamic-call (analytics client) path)
                (->dynamic-params params (or opts {}))))
(defn- beta-analytics-list [client path params opts]
  (dynamic-list (reduce dynamic-call (dynamic-call (beta-organization client) "analytics") path)
                (->dynamic-params params (or opts {}))))

(defn- ->analytics-project-tags
  "Build the nested query-parameter-backed `:tags` value used by the beta
  usage and cost endpoints. Scalars are accepted as one tag value; sequences
  retain all requested values."
  [params-class tags]
  (let [tags-class (Class/forName (str params-class "$Tags"))]
    (if (instance? tags-class tags)
      tags
      (let [tags-builder (dynamic-static-call tags-class "builder")
            project-tags (:claude-project tags)]
        (when project-tags
          (let [project-class (Class/forName (str params-class "$Tags$ClaudeProject"))
                project-builder (dynamic-static-call project-class "builder")
                query-values (into {}
                                   (map (fn [[key value]]
                                          [(if (keyword? key) (->wire key) (str key))
                                           (mapv #(if (keyword? %) (->wire %) (str %))
                                                 (if (sequential? value) value [value]))]))
                                   project-tags)]
            (dynamic-call project-builder "additionalProperties" query-values)
            (dynamic-call tags-builder "claudeProject"
                          (dynamic-call project-builder "build"))))
        (dynamic-call tags-builder "build")))))

(defn- beta-analytics-list-with-project-tags [client path params opts]
  (let [opts (or opts {})
        tags (:tags opts)
        request (->dynamic-params params (dissoc opts :tags))
        request (if (some? tags)
                  (let [builder (dynamic-call request "toBuilder")]
                    (dynamic-call builder "tags" (->analytics-project-tags params tags))
                    (dynamic-call builder "build"))
                  request)]
    (dynamic-list (reduce dynamic-call (dynamic-call (beta-organization client) "analytics") path)
                  request)))

(defn list-analytics-summaries [client opts]
  (with-api-errors (analytics-list client ["summaries"] SummaryListParams opts)))
(defn list-analytics-users
  ([client] (list-analytics-users client {}))
  ([client opts] (with-api-errors (analytics-list client ["users"] UserListParams opts))))
(defn list-analytics-chat-projects
  ([client] (list-analytics-chat-projects client {}))
  ([client opts] (with-api-errors (analytics-list client ["apps" "chat" "projects"] ProjectListParams opts))))
(defn list-analytics-connectors
  ([client] (list-analytics-connectors client {}))
  ([client opts] (with-api-errors (analytics-list client ["connectors"] ConnectorListParams opts))))
(defn list-analytics-plugins
  ([client] (list-analytics-plugins client {}))
  ([client opts] (with-api-errors (analytics-list client ["plugins"] PluginListParams opts))))
(defn list-analytics-skills
  ([client] (list-analytics-skills client {}))
  ([client opts] (with-api-errors (analytics-list client ["skills"] SkillListParams opts))))
(defn list-analytics-artifacts [client opts]
  (with-api-errors (analytics-list client ["artifacts"] ArtifactListParams opts)))
(defn list-analytics-projects
  "List beta project analytics. Options: `:date`, `:starting-date`,
  `:ending-date`, `:filter`, `:group-by` (`:rbac-group-id`/`:user-id`),
  `:limit`, `:order`, `:order-by`, and `:page`."
  [client opts]
  (with-api-errors
    (beta-analytics-list client ["projects"]
                         "com.anthropic.models.beta.organization.analytics.projects.ProjectListParams"
                         opts)))
(defn list-analytics-usage-report [client opts]
  (with-api-errors (beta-analytics-list client ["usageReport"] "com.anthropic.models.beta.organization.analytics.usagereport.UsageReportListParams" opts)))
(defn list-analytics-user-usage-report [client opts]
  (with-api-errors (beta-analytics-list client ["userUsageReport"] "com.anthropic.models.beta.organization.analytics.userusagereport.UserUsageReportListParams" opts)))
(defn list-analytics-cost-report [client opts]
  (with-api-errors (beta-analytics-list client ["costReport"] "com.anthropic.models.beta.organization.analytics.costreport.CostReportListParams" opts)))
(defn list-analytics-user-cost-report [client opts]
  (with-api-errors (beta-analytics-list client ["userCostReport"] "com.anthropic.models.beta.organization.analytics.usercostreport.UserCostReportListParams" opts)))
(defn list-analytics-usage
  "List token-usage analytics buckets. Requires `:starting-at` (an ISO-8601
  instant). Options include `:ending-at`, `:time-bucket-width` (`:minute`/
  `:hour`/`:day`, sent as `1m`/`1h`/`1d`), `:group-by` (e.g. `[:model :workspace-id]`
  or `[:organization-id]`), actor and id filters (`:actor-types`, `:actor-ids`,
  `:api-key-ids`, `:organization-ids`, `:workspace-ids`,
  `:models`, `:products`, `:service-tiers`, `:speeds`, ...),
  `:exclude-deleted-users`, `:order`, `:order-by`, `:limit`, and `:page`."
  [client opts]
  (when-not (:starting-at opts) (missing-key! :starting-at))
  (with-api-errors (beta-analytics-list-with-project-tags client ["usage"] "com.anthropic.models.beta.organization.analytics.usage.UsageListParams" opts)))
(defn list-analytics-cost
  "List cost analytics buckets. Takes the same options as
  `list-analytics-usage`; `:group-by` also accepts `:cost-type` and
  `:token-type`, and `:order-by` is `:amount`, `:list-amount`, or `:time`."
  [client opts]
  (when-not (:starting-at opts) (missing-key! :starting-at))
  (with-api-errors (beta-analytics-list-with-project-tags client ["cost"] "com.anthropic.models.beta.organization.analytics.cost.CostListParams" opts)))

;; ---- Beta Claude.ai project tags ------------------------------------------

(declare ^:private admin-list)

(def ^:private app-admin-params "com.anthropic.models.beta.organization.apps.")

(defn get-project-tags
  "Retrieve the tag values assigned to a Claude.ai project. Options include `:betas`."
  ([client claude-project-id] (get-project-tags client claude-project-id {}))
  ([client claude-project-id opts]
   (when-not claude-project-id (missing-key! :claude-project-id))
   (with-api-errors
     (admin-call client ["apps" "projects" "tags"] "retrieve"
                 (str app-admin-params "projects.tags.TagRetrieveParams")
                 (assoc opts :claude-project-id claude-project-id)))))

(defn update-project-tags
  "Replace the tag values assigned to a Claude.ai project. `changes` requires `:tags`."
  [client claude-project-id changes]
  (when-not claude-project-id (missing-key! :claude-project-id))
  (when-not (:tags changes) (missing-key! :tags))
  (with-api-errors
    (admin-call client ["apps" "projects" "tags"] "update"
                (str app-admin-params "projects.tags.TagUpdateParams")
                (assoc changes :claude-project-id claude-project-id))))

(defn list-project-tag-keys
  "List project tag keys. Options: `:include-archived`, `:limit`, `:page`, `:betas`."
  ([client] (list-project-tag-keys client {}))
  ([client opts]
   (with-api-errors
     (admin-list client ["apps" "projectTagKeys"]
                 (str app-admin-params "projecttagkeys.ProjectTagKeyListParams") opts))))

(defn get-project-tag-key
  "Retrieve a project tag key. Options include `:betas`."
  ([client project-tag-key-id] (get-project-tag-key client project-tag-key-id {}))
  ([client project-tag-key-id opts]
   (when-not project-tag-key-id (missing-key! :project-tag-key-id))
   (with-api-errors
     (admin-call client ["apps" "projectTagKeys"] "retrieve"
                 (str app-admin-params "projecttagkeys.ProjectTagKeyRetrieveParams")
                 (assoc opts :project-tag-key-id project-tag-key-id)))))

(defn list-project-tag-values
  "List values for a project tag key. Options: `:include-archived`, `:limit`,
  `:page`, `:prefix`, `:betas`."
  ([client project-tag-key-id] (list-project-tag-values client project-tag-key-id {}))
  ([client project-tag-key-id opts]
   (when-not project-tag-key-id (missing-key! :project-tag-key-id))
   (with-api-errors
     (admin-list client ["apps" "projectTagKeys" "values"]
                 (str app-admin-params "projecttagkeys.values.ValueListParams")
                 (assoc opts :project-tag-key-id project-tag-key-id)))))

(defn create-project-tag-value
  "Create a permitted value for a project tag key. Options include `:betas`."
  ([client project-tag-key-id value] (create-project-tag-value client project-tag-key-id value {}))
  ([client project-tag-key-id value opts]
   (when-not project-tag-key-id (missing-key! :project-tag-key-id))
   (when-not value (missing-key! :value))
   (with-api-errors
     (admin-call client ["apps" "projectTagKeys" "values"] "create"
                 (str app-admin-params "projecttagkeys.values.ValueCreateParams")
                 (assoc opts :project-tag-key-id project-tag-key-id :value value)))))

(defn- admin-service
  "The beta organization service at `service`: one accessor name, or a path
  of accessor names for nested services."
  [client service]
  (reduce dynamic-call (beta-organization client)
          (if (string? service) [service] service)))
(defn- admin-call [client service method params opts]
  (sdk/obj->clj (sdk/dynamic-call (admin-service client service)
                                  method (sdk/->dynamic-params params opts))))
(defn- admin-path-call [client service method path-id params opts]
  (sdk/obj->clj (sdk/dynamic-call (admin-service client service)
                                  method path-id (sdk/->dynamic-params params opts))))
(defn- admin-list [client service params opts]
  (let [page (sdk/dynamic-call (admin-service client service) "list"
                               (sdk/->dynamic-params params (or opts {})))]
    (mapv sdk/obj->clj (iterator-seq (sdk/dynamic-call (sdk/dynamic-call page "autoPager") "iterator")))))

(defn- stable-admin-service [client service]
  (reduce dynamic-call (stable-organization client)
          (if (string? service) [service] service)))
(defn- stable-admin-call [client service method params opts]
  (sdk/obj->clj (sdk/dynamic-call (stable-admin-service client service)
                                  method (sdk/->dynamic-params params opts))))
(defn- stable-admin-list [client service params opts]
  (let [page (sdk/dynamic-call (stable-admin-service client service) "list"
                               (sdk/->dynamic-params params (or opts {})))]
    (mapv sdk/obj->clj (iterator-seq (sdk/dynamic-call (sdk/dynamic-call page "autoPager") "iterator")))))

;; ---- Compliance review ----------------------------------------------------

(def ^:private compliance-review-params
  "com.anthropic.models.beta.compliance.review.")
(defn- beta-compliance-review-service [^AnthropicClient client service]
  (reduce dynamic-call (dynamic-call (dynamic-call (.beta client) "compliance") "review") service))

(defn- compliance-review-case->map [case]
  (let [m (obj->clj case)]
    (if (string? (get-in m [:enforcement-action :type]))
      (update-in m [:enforcement-action :type] ->keyword)
      m)))

(defn list-compliance-review-cases
  "List compliance review cases. Options include pagination, date filters, status, and `:betas`."
  ([client] (list-compliance-review-cases client {}))
  ([client opts]
   (with-api-errors
     (let [service (beta-compliance-review-service client ["cases"])
           page (dynamic-call service "list"
                              (->dynamic-params (str compliance-review-params "cases.CaseListParams") opts))]
       (mapv compliance-review-case->map
             (iterator-seq (dynamic-call (dynamic-call page "autoPager") "iterator")))))))

(defn get-compliance-review-case
  "Retrieve a compliance review case by id. Options: `:betas`."
  ([client case-id] (get-compliance-review-case client case-id {}))
  ([client case-id opts]
   (when-not case-id (missing-key! :case-id))
   (with-api-errors
     (compliance-review-case->map
      (dynamic-call (beta-compliance-review-service client ["cases"]) "retrieve"
                    (->dynamic-params (str compliance-review-params "cases.CaseRetrieveParams")
                                      (assoc opts :case-id case-id)))))))

(defn respond-to-compliance-review-case
  "Record a determination for a compliance review case. `changes` requires `:determination`."
  [client case-id changes]
  (when-not case-id (missing-key! :case-id))
  (with-api-errors
    (compliance-review-case->map
     (dynamic-call (beta-compliance-review-service client ["cases"]) "respond"
                   (->dynamic-params (str compliance-review-params "cases.CaseRespondParams")
                                     (assoc changes :case-id case-id))))))

(defn get-compliance-review-item
  "Retrieve a compliance review item by id. Options: `:betas`."
  ([client item-id] (get-compliance-review-item client item-id {}))
  ([client item-id opts]
   (when-not item-id (missing-key! :item-id))
   (with-api-errors
     (obj->clj (dynamic-call (beta-compliance-review-service client ["items"]) "retrieve"
                             (->dynamic-params (str compliance-review-params "items.ItemRetrieveParams")
                                               (assoc opts :item-id item-id)))))))

(defn list-compliance-review-notices
  "List compliance review notices. Options include pagination and `:betas`."
  ([client] (list-compliance-review-notices client {}))
  ([client opts]
   (with-api-errors
     (dynamic-list (beta-compliance-review-service client ["notices"])
                   (->dynamic-params (str compliance-review-params "notices.NoticeListParams") opts)))))

;; ---- External storage -----------------------------------------------------

(def ^:private external-storage-params
  "com.anthropic.models.beta.organization.externalstorage.")

(defn create-external-storage [client changes]
  (with-api-errors (admin-call client "externalStorage" "create"
                               (str external-storage-params "ExternalStorageCreateParams") changes)))
(defn get-external-storage
  ([client external-storage-id] (get-external-storage client external-storage-id {}))
  ([client external-storage-id opts]
   (when-not external-storage-id (missing-key! :external-storage-id))
   (with-api-errors (admin-call client "externalStorage" "retrieve"
                                 (str external-storage-params "ExternalStorageRetrieveParams")
                                 (assoc opts :external-storage-id external-storage-id)))))
(defn update-external-storage [client external-storage-id changes]
  (when-not external-storage-id (missing-key! :external-storage-id))
  (with-api-errors (admin-call client "externalStorage" "update"
                               (str external-storage-params "ExternalStorageUpdateParams")
                               (assoc changes :external-storage-id external-storage-id))))
(defn list-external-storage
  ([client] (list-external-storage client {}))
  ([client opts] (with-api-errors (admin-list client "externalStorage"
                                              (str external-storage-params "ExternalStorageListParams") opts))))
(defn delete-external-storage [client external-storage-id]
  (when-not external-storage-id (missing-key! :external-storage-id))
  (with-api-errors (admin-call client "externalStorage" "delete"
                               (str external-storage-params "ExternalStorageDeleteParams")
                               {:external-storage-id external-storage-id})))
(defn activate-external-storage [client external-storage-id]
  (when-not external-storage-id (missing-key! :external-storage-id))
  (with-api-errors (admin-call client "externalStorage" "activate"
                               (str external-storage-params "ExternalStorageActivateParams")
                               {:external-storage-id external-storage-id})))

;; ---- Google managed data controls ----------------------------------------

(def ^:private google-project-data-control-params
  "com.anthropic.models.beta.organization.providers.google.projects.datacontrols.")
(defn get-google-managed-project-data-controls
  ([client project-number] (get-google-managed-project-data-controls client project-number {}))
  ([client project-number opts]
   (when-not project-number (missing-key! :project-number))
   (with-api-errors (admin-call client ["providers" "google" "projects" "dataControls"] "retrieve"
                                 (str google-project-data-control-params "DataControlRetrieveParams")
                                 (assoc opts :project-number project-number)))))
(defn update-google-managed-project-data-controls [client project-number changes]
  (when-not project-number (missing-key! :project-number))
  (with-api-errors (admin-call client ["providers" "google" "projects" "dataControls"] "update"
                               (str google-project-data-control-params "DataControlUpdateParams")
                               (assoc changes :project-number project-number))))

(def ^:private google-user-profile-data-control-params
  "com.anthropic.models.beta.userprofiles.providers.google.datacontrols.")
(defn- beta-user-profile-data-controls [^AnthropicClient client]
  (reduce dynamic-call (dynamic-call (.beta client) "userProfiles")
          ["providers" "google" "dataControls"]))
(defn get-google-managed-user-profile-data-controls
  ([client user-profile-id] (get-google-managed-user-profile-data-controls client user-profile-id {}))
  ([client user-profile-id opts]
   (when-not user-profile-id (missing-key! :user-profile-id))
   (with-api-errors (obj->clj (dynamic-call (beta-user-profile-data-controls client) "retrieve"
                                             (->dynamic-params (str google-user-profile-data-control-params "DataControlRetrieveParams")
                                                               (assoc opts :user-profile-id user-profile-id)))))))
(defn update-google-managed-user-profile-data-controls [client user-profile-id changes]
  (when-not user-profile-id (missing-key! :user-profile-id))
  (with-api-errors (obj->clj (dynamic-call (beta-user-profile-data-controls client) "update"
                                            (->dynamic-params (str google-user-profile-data-control-params "DataControlUpdateParams")
                                                              (assoc changes :user-profile-id user-profile-id))))))

(defn get-beta-compliance-settings
  "Retrieve beta compliance settings, including `:access-transparency` when set."
  ([client] (get-beta-compliance-settings client {}))
  ([client opts]
   (with-api-errors
     (obj->clj (dynamic-call (admin-service client "complianceSettings") "retrieve"
                             (->dynamic-params "com.anthropic.models.beta.organization.compliancesettings.ComplianceSettingRetrieveParams" opts))))))

(defn update-beta-compliance-settings
  "Update beta compliance settings, including `:betas`."
  [client changes]
  (with-api-errors
    (obj->clj (dynamic-call (admin-service client "complianceSettings") "update"
                            (->dynamic-params "com.anthropic.models.beta.organization.compliancesettings.ComplianceSettingUpdateParams" changes)))))

;; ---- Connector administration ---------------------------------------------

(def ^:private connector-admin-params
  "com.anthropic.models.beta.organization.")

(defn list-connectors
  "List organization connectors. Options include connector ids, installation source,
  creation-time bounds, pagination, and `:betas`."
  ([client] (list-connectors client {}))
  ([client opts]
   (with-api-errors
     (admin-list client "connectors" (str connector-admin-params "connectors.ConnectorListParams") opts))))

(defn get-connector
  "Retrieve a connector by id. Options include `:organization-id` and `:betas`."
  ([client connector-id] (get-connector client connector-id {}))
  ([client connector-id opts]
   (when-not connector-id (missing-key! :connector-id))
   (with-api-errors
     (admin-call client "connectors" "retrieve"
                 (str connector-admin-params "connectors.ConnectorRetrieveParams")
                 (assoc opts :connector-id connector-id)))))

(defn list-connector-rbac-roles
  "List RBAC roles granted for a connector. Options include pagination and `:betas`."
  ([client connector-id] (list-connector-rbac-roles client connector-id {}))
  ([client connector-id opts]
   (when-not connector-id (missing-key! :connector-id))
   (with-api-errors
     (admin-list client ["connectors" "rbacRoles"]
                 (str connector-admin-params "connectors.rbacroles.RbacRoleListParams")
                 (assoc opts :connector-id connector-id)))))

(defn list-connector-requests
  "List connector requests. Options include actors, connector ids, statuses,
  pagination, and `:betas`."
  ([client] (list-connector-requests client {}))
  ([client opts]
   (with-api-errors
     (admin-list client "connectorRequests"
                 (str connector-admin-params "connectorrequests.ConnectorRequestListParams") opts))))

(defn get-connector-request
  "Retrieve a connector request by id. Options include `:directory-connector-id` and `:betas`."
  ([client connector-request-id] (get-connector-request client connector-request-id {}))
  ([client connector-request-id opts]
   (when-not connector-request-id (missing-key! :connector-request-id))
   (with-api-errors
     (admin-path-call client "connectorRequests" "retrieve" connector-request-id
                      (str connector-admin-params "connectorrequests.ConnectorRequestRetrieveParams") opts))))

(defn approve-connector-request
  "Approve a connector request. `changes` may include `:directory-connector-id` and `:betas`."
  [client connector-request-id changes]
  (when-not connector-request-id (missing-key! :connector-request-id))
  (with-api-errors
    (admin-path-call client "connectorRequests" "approve" connector-request-id
                     (str connector-admin-params "connectorrequests.ConnectorRequestApproveParams") changes)))

(defn deny-connector-request
  "Deny a connector request. `changes` may include `:directory-connector-id`, `:block`, and `:betas`."
  ([client connector-request-id] (deny-connector-request client connector-request-id {}))
  ([client connector-request-id changes]
   (when-not connector-request-id (missing-key! :connector-request-id))
   (with-api-errors
     (admin-path-call client "connectorRequests" "deny" connector-request-id
                      (str connector-admin-params "connectorrequests.ConnectorRequestDenyParams") changes))))

(defn list-connector-request-requesters
  "List requesters for a connector. Options include actor ids, resolution ids,
  statuses, pagination, and `:betas`."
  ([client directory-connector-id] (list-connector-request-requesters client directory-connector-id {}))
  ([client directory-connector-id opts]
   (when-not directory-connector-id (missing-key! :directory-connector-id))
   (with-api-errors
     (admin-list client ["connectorRequests" "requesters"]
                 (str connector-admin-params "connectorrequests.requesters.RequesterListParams")
                 (assoc opts :directory-connector-id directory-connector-id)))))

(defn list-connector-request-blocks
  "List connector request blocks. Options include pagination and `:betas`."
  ([client] (list-connector-request-blocks client {}))
  ([client opts]
   (with-api-errors
     (admin-list client "connectorRequestBlocks"
                 (str connector-admin-params "connectorrequestblocks.ConnectorRequestBlockListParams") opts))))

(defn get-connector-request-block
  "Retrieve a connector request block by id. Options include `:directory-connector-id` and `:betas`."
  ([client connector-request-block-id] (get-connector-request-block client connector-request-block-id {}))
  ([client connector-request-block-id opts]
   (when-not connector-request-block-id (missing-key! :connector-request-block-id))
   (with-api-errors
     (admin-path-call client "connectorRequestBlocks" "retrieve" connector-request-block-id
                      (str connector-admin-params "connectorrequestblocks.ConnectorRequestBlockRetrieveParams") opts))))

(defn set-connector-request-block
  "Create or update a connector request block. `changes` may include
  `:directory-connector-id` and `:betas`."
  [client connector-request-block-id changes]
  (when-not connector-request-block-id (missing-key! :connector-request-block-id))
  (with-api-errors
    (admin-path-call client "connectorRequestBlocks" "set" connector-request-block-id
                     (str connector-admin-params "connectorrequestblocks.ConnectorRequestBlockSetParams") changes)))

(defn delete-connector-request-block
  "Remove a connector request block. Options include `:directory-connector-id` and `:betas`."
  ([client connector-request-block-id] (delete-connector-request-block client connector-request-block-id {}))
  ([client connector-request-block-id opts]
   (when-not connector-request-block-id (missing-key! :connector-request-block-id))
   (with-api-errors
     (admin-path-call client "connectorRequestBlocks" "delete" connector-request-block-id
                      (str connector-admin-params "connectorrequestblocks.ConnectorRequestBlockDeleteParams") opts))))

(defn get-ip-allowlist
  "Retrieve the organization's IP allowlist. Options include `:betas`."
  ([client] (get-ip-allowlist client {}))
  ([client opts]
   (with-api-errors
     (admin-call client "ipAllowlist" "retrieve"
                 (str connector-admin-params "ipallowlist.IpAllowlistRetrieveParams") opts))))

(defn update-ip-allowlist
  "Replace IP allowlist ranges. `changes` requires `:ip-ranges` and `:ip-ranges-version`."
  [client changes]
  (with-api-errors
    (admin-call client "ipAllowlist" "update"
                (str connector-admin-params "ipallowlist.IpAllowlistUpdateParams") changes)))

(defn get-spend-limit [client id] (with-api-errors (admin-call client "spendLimits" "retrieve" "com.anthropic.models.beta.organization.spendlimits.SpendLimitRetrieveParams" {:spend-limit-id id})))
(defn list-spend-limits ([client] (list-spend-limits client {})) ([client opts] (with-api-errors (admin-list client "spendLimits" "com.anthropic.models.beta.organization.spendlimits.SpendLimitListParams" opts))))
(defn delete-spend-limit [client id]
  (with-api-errors
    (dissoc (admin-call client "spendLimits" "delete"
                        "com.anthropic.models.beta.organization.spendlimits.SpendLimitDeleteParams"
                        {:spend-limit-id id})
            :spend-limit-id)))
(defn set-spend-limit [client changes] (with-api-errors (admin-call client "spendLimits" "set" "com.anthropic.models.beta.organization.spendlimits.SpendLimitSetParams" changes)))

(defn create-rbac-group [client changes] (with-api-errors (stable-admin-call client "rbacGroups" "create" RbacGroupCreateParams changes)))
(defn get-rbac-group [client id] (with-api-errors (stable-admin-call client "rbacGroups" "retrieve" RbacGroupRetrieveParams {:rbac-group-id id})))
(defn update-rbac-group [client id changes] (with-api-errors (stable-admin-call client "rbacGroups" "update" RbacGroupUpdateParams (assoc changes :rbac-group-id id))))
(defn list-rbac-groups ([client] (list-rbac-groups client {})) ([client opts] (with-api-errors (stable-admin-list client "rbacGroups" RbacGroupListParams opts))))
(defn delete-rbac-group [client id]
  (with-api-errors
    (dissoc (stable-admin-call client "rbacGroups" "delete" RbacGroupDeleteParams
                              {:rbac-group-id id})
            :rbac-group-id)))
(defn get-rbac-role [client id] (with-api-errors (stable-admin-call client "rbacRoles" "retrieve" RbacRoleRetrieveParams {:rbac-role-id id})))
(defn list-rbac-roles ([client] (list-rbac-roles client {})) ([client opts] (with-api-errors (stable-admin-list client "rbacRoles" RbacRoleListParams opts))))

(defn add-rbac-group-member [client rbac-group-id changes]
  (when-not rbac-group-id (missing-key! :rbac-group-id))
  (when-not (:user-id changes) (missing-key! :user-id))
  (with-api-errors (stable-admin-call client ["rbacGroups" "members"] "add"
                                     MemberAddParams
                                     (assoc changes :rbac-group-id rbac-group-id))))
(defn list-rbac-group-members
  ([client rbac-group-id] (list-rbac-group-members client rbac-group-id {}))
  ([client rbac-group-id opts]
   (when-not rbac-group-id (missing-key! :rbac-group-id))
   (with-api-errors (stable-admin-list client ["rbacGroups" "members"]
                                       MemberListParams
                                       (assoc opts :rbac-group-id rbac-group-id)))))
(defn remove-rbac-group-member [client rbac-group-id user-id]
  (when-not rbac-group-id (missing-key! :rbac-group-id))
  (when-not user-id (missing-key! :user-id))
  (with-api-errors (stable-admin-call client ["rbacGroups" "members"] "remove"
                                     MemberRemoveParams
                                     {:rbac-group-id rbac-group-id :user-id user-id})))
(defn list-rbac-role-permissions
  ([client rbac-role-id] (list-rbac-role-permissions client rbac-role-id {}))
  ([client rbac-role-id opts]
   (when-not rbac-role-id (missing-key! :rbac-role-id))
   (with-api-errors (stable-admin-list client ["rbacRoles" "permissions"]
                                       PermissionListParams
                                       (assoc opts :rbac-role-id rbac-role-id)))))
(defn list-effective-spend-limits
  ([client] (list-effective-spend-limits client {}))
  ([client opts] (with-api-errors (stable-admin-list client ["spendLimits" "effective"]
                                                   EffectiveListParams opts))))
(defn list-spend-limit-increase-requests
  ([client] (list-spend-limit-increase-requests client {}))
  ([client opts] (with-api-errors (stable-admin-list client ["spendLimits" "increaseRequests"]
                                                   IncreaseRequestListParams opts))))
(defn get-spend-limit-increase-request [client id]
  (when-not id (missing-key! :spend-limit-increase-request-id))
  (with-api-errors (stable-admin-call client ["spendLimits" "increaseRequests"] "retrieve"
                                      IncreaseRequestRetrieveParams
                                      {:spend-limit-increase-request-id id})))
(defn approve-spend-limit-increase-request [client id changes]
  (when-not id (missing-key! :spend-limit-increase-request-id))
  (when-not (:amount changes) (missing-key! :amount))
  (with-api-errors (stable-admin-call client ["spendLimits" "increaseRequests"] "approve"
                                      IncreaseRequestApproveParams
                                      (assoc changes :spend-limit-increase-request-id id))))
(defn deny-spend-limit-increase-request
  ([client id] (deny-spend-limit-increase-request client id {}))
  ([client id changes]
   (when-not id (missing-key! :spend-limit-increase-request-id))
   (with-api-errors (stable-admin-call client ["spendLimits" "increaseRequests"] "deny"
                                      IncreaseRequestDenyParams
                                      (assoc changes :spend-limit-increase-request-id id)))))

(defn create-plugin [client changes] (with-api-errors (admin-call client "plugins" "create" "com.anthropic.models.beta.organization.plugins.PluginCreateParams" changes)))
(defn get-plugin [client id] (with-api-errors (admin-call client "plugins" "retrieve" "com.anthropic.models.beta.organization.plugins.PluginRetrieveParams" {:plugin-id id})))
(defn update-plugin [client id changes] (with-api-errors (admin-call client "plugins" "update" "com.anthropic.models.beta.organization.plugins.PluginUpdateParams" (assoc changes :plugin-id id))))
(defn list-plugins ([client] (list-plugins client {})) ([client opts] (with-api-errors (admin-list client "plugins" "com.anthropic.models.beta.organization.plugins.PluginListParams" opts))))
(defn delete-plugin [client id]
  (with-api-errors
    ;; 3.22 adds :plugin-id to the delete model. The beta wrapper historically
    ;; exposed only :id and :type, so preserve that public response shape.
    (dissoc (admin-call client "plugins" "delete"
                        "com.anthropic.models.beta.organization.plugins.PluginDeleteParams"
                        {:plugin-id id})
            :plugin-id)))

(defn- plugin-installation-settings [client]
  (dynamic-call (dynamic-call (beta-organization client) "plugins") "installationSettings"))
(defn list-plugin-installation-settings
  ([client plugin-id] (list-plugin-installation-settings client plugin-id {}))
  ([client plugin-id opts] (with-api-errors (dynamic-list (plugin-installation-settings client) (->dynamic-params "com.anthropic.models.beta.organization.plugins.installationsettings.InstallationSettingListParams" (assoc opts :plugin-id plugin-id))))))
(defn remove-plugin-installation-setting
  "Remove the installation setting of `plugin-id` for `target` (the id of the
  organization member, RBAC group, etc. the setting applies to)."
  [client plugin-id target]
  (with-api-errors (obj->clj (dynamic-call (plugin-installation-settings client) "remove" (->dynamic-params "com.anthropic.models.beta.organization.plugins.installationsettings.InstallationSettingRemoveParams" {:plugin-id plugin-id :target target})))))
(defn update-plugin-installation-setting
  "Update the beta plugin installation setting for `plugin-id`."
  [client plugin-id changes]
  (with-api-errors
    (obj->clj
     (dynamic-call (plugin-installation-settings client) "update"
                   (->dynamic-params "com.anthropic.models.beta.organization.plugins.installationsettings.InstallationSettingUpdateParams"
                                     (assoc changes :plugin-id plugin-id))))))

(defn set-plugin-installation-setting
  "Deprecated. Use `update-plugin-installation-setting`; this compatibility
  wrapper invokes the SDK's replacement `update` operation."
  [client plugin-id changes]
  (update-plugin-installation-setting client plugin-id changes))

(defn get-plugin-marketplace [client id] (with-api-errors (admin-call client "pluginMarketplaces" "retrieve" "com.anthropic.models.beta.organization.pluginmarketplaces.PluginMarketplaceRetrieveParams" {:marketplace-id id})))
(defn update-plugin-marketplace [client id changes] (with-api-errors (admin-call client "pluginMarketplaces" "update" "com.anthropic.models.beta.organization.pluginmarketplaces.PluginMarketplaceUpdateParams" (assoc changes :marketplace-id id))))
(defn list-plugin-marketplaces ([client] (list-plugin-marketplaces client {})) ([client opts] (with-api-errors (admin-list client "pluginMarketplaces" "com.anthropic.models.beta.organization.pluginmarketplaces.PluginMarketplaceListParams" opts))))
(defn validate-plugin-marketplace-archive [client archive] (with-api-errors (admin-call client "pluginMarketplaces" "validateArchive" "com.anthropic.models.beta.organization.pluginmarketplaces.PluginMarketplaceValidateArchiveParams" {:archive archive})))
(defn validate-plugin-marketplace-repository [client repository-url opts] (with-api-errors (admin-call client "pluginMarketplaces" "validateRepository" "com.anthropic.models.beta.organization.pluginmarketplaces.PluginMarketplaceValidateRepositoryParams" (assoc (or opts {}) :repository-url repository-url))))

;; ---- Stable plugins -------------------------------------------------------
;;
;; The older beta operations retain their established unqualified names above.
;; Stable counterparts use `stable` in the resource name so callers can select
;; the GA API without changing the behavior of an existing public function.

(def ^:private stable-plugin-params "com.anthropic.models.organization.plugins.")
(def ^:private stable-plugin-marketplace-params
  "com.anthropic.models.organization.pluginmarketplaces.")

(defn create-stable-plugin [client changes]
  (with-api-errors (stable-admin-call client "plugins" "create"
                                      (str stable-plugin-params "PluginCreateParams") changes)))
(defn get-stable-plugin [client id]
  (with-api-errors (stable-admin-call client "plugins" "retrieve"
                                      (str stable-plugin-params "PluginRetrieveParams") {:plugin-id id})))
(defn update-stable-plugin [client id changes]
  (with-api-errors (stable-admin-call client "plugins" "update"
                                      (str stable-plugin-params "PluginUpdateParams")
                                      (assoc changes :plugin-id id))))
(defn list-stable-plugins
  ([client] (list-stable-plugins client {}))
  ([client opts] (with-api-errors (stable-admin-list client "plugins"
                                                    (str stable-plugin-params "PluginListParams") opts))))
(defn delete-stable-plugin [client id]
  (with-api-errors (stable-admin-call client "plugins" "delete"
                                      (str stable-plugin-params "PluginDeleteParams") {:plugin-id id})))

(defn create-stable-plugin-version [client plugin-id changes]
  (with-api-errors (stable-admin-call client ["plugins" "versions"] "create"
                                      (str stable-plugin-params "versions.VersionCreateParams")
                                      (assoc changes :plugin-id plugin-id))))
(defn get-stable-plugin-version
  ([client plugin-id version] (get-stable-plugin-version client plugin-id version {}))
  ([client plugin-id version opts]
   (with-api-errors (stable-admin-call client ["plugins" "versions"] "retrieve"
                                       (str stable-plugin-params "versions.VersionRetrieveParams")
                                       (assoc opts :plugin-id plugin-id :version version)))))
(defn list-stable-plugin-versions
  ([client plugin-id] (list-stable-plugin-versions client plugin-id {}))
  ([client plugin-id opts]
   (with-api-errors (stable-admin-list client ["plugins" "versions"]
                                       (str stable-plugin-params "versions.VersionListParams")
                                       (assoc opts :plugin-id plugin-id)))))
(defn download-stable-plugin-version
  "Download a stable plugin version archive, returning its contents as bytes."
  (^bytes [client plugin-id version]
   (download-stable-plugin-version client plugin-id version {}))
  (^bytes [client plugin-id version opts]
   (with-api-errors
     (let [^HttpResponse response
           (dynamic-call (stable-admin-service client ["plugins" "versions"]) "download"
                         (->dynamic-params (str stable-plugin-params "versions.VersionDownloadParams")
                                           (assoc opts :plugin-id plugin-id :version version)))]
       (with-open [body (.body response)]
         (.readAllBytes body))))))

(defn list-stable-plugin-shares
  ([client plugin-id] (list-stable-plugin-shares client plugin-id {}))
  ([client plugin-id opts]
   (with-api-errors (stable-admin-list client ["plugins" "shares"]
                                       (str stable-plugin-params "shares.ShareListParams")
                                       (assoc opts :plugin-id plugin-id)))))

(defn update-stable-plugin-installation-setting [client plugin-id changes]
  (with-api-errors (stable-admin-call client ["plugins" "installationSettings"] "update"
                                      (str stable-plugin-params "installationsettings.InstallationSettingUpdateParams")
                                      (assoc changes :plugin-id plugin-id))))
(defn list-stable-plugin-installation-settings
  ([client plugin-id] (list-stable-plugin-installation-settings client plugin-id {}))
  ([client plugin-id opts]
   (with-api-errors (stable-admin-list client ["plugins" "installationSettings"]
                                       (str stable-plugin-params "installationsettings.InstallationSettingListParams")
                                       (assoc opts :plugin-id plugin-id)))))
(defn remove-stable-plugin-installation-setting [client plugin-id target]
  (with-api-errors (stable-admin-call client ["plugins" "installationSettings"] "remove"
                                      (str stable-plugin-params "installationsettings.InstallationSettingRemoveParams")
                                      {:plugin-id plugin-id :target target})))

(defn get-stable-plugin-marketplace [client id]
  (with-api-errors (stable-admin-call client "pluginMarketplaces" "retrieve"
                                      (str stable-plugin-marketplace-params "PluginMarketplaceRetrieveParams")
                                      {:marketplace-id id})))
(defn update-stable-plugin-marketplace [client id changes]
  (with-api-errors (stable-admin-call client "pluginMarketplaces" "update"
                                      (str stable-plugin-marketplace-params "PluginMarketplaceUpdateParams")
                                      (assoc changes :marketplace-id id))))
(defn list-stable-plugin-marketplaces
  ([client] (list-stable-plugin-marketplaces client {}))
  ([client opts] (with-api-errors (stable-admin-list client "pluginMarketplaces"
                                                    (str stable-plugin-marketplace-params "PluginMarketplaceListParams") opts))))
(defn validate-stable-plugin-marketplace-archive [client archive]
  (with-api-errors (stable-admin-call client "pluginMarketplaces" "validateArchive"
                                      (str stable-plugin-marketplace-params "PluginMarketplaceValidateArchiveParams")
                                      {:archive archive})))
(defn validate-stable-plugin-marketplace-repository [client repository-url opts]
  (with-api-errors (stable-admin-call client "pluginMarketplaces" "validateRepository"
                                      (str stable-plugin-marketplace-params "PluginMarketplaceValidateRepositoryParams")
                                      (assoc (or opts {}) :repository-url repository-url))))

;; ---- Academy ---------------------------------------------------------------

(defn list-academy-enrollments
  "List Academy enrollments. Options are passed through to the stable SDK list
  parameters, including `:limit`, pagination, and status filters."
  ([client] (list-academy-enrollments client {}))
  ([client opts]
   (with-api-errors
     (stable-admin-list client ["academy" "enrollments"]
                        "com.anthropic.models.organization.academy.enrollments.EnrollmentListParams"
                        opts))))

(defn list-beta-academy-enrollments
  "List beta Academy enrollments. Options are passed through to the beta SDK
  list parameters, including `:limit`, pagination, and status filters."
  ([client] (list-beta-academy-enrollments client {}))
  ([client opts]
   (with-api-errors
     (admin-list client ["academy" "enrollments"]
                 "com.anthropic.models.beta.organization.academy.enrollments.EnrollmentListParams"
                 opts))))

;; ---- Claude Tag ------------------------------------------------------------
;; Settings maps (`:enabled`, `:model`, `:instructions`, `:environment-id`,
;; `:guest-policy {:type :allow|:restrict|:channel-only}`,
;; `:reply-mode {:type :always-awake|:automatic|:mention-only|:thread}`) and Slack
;; identifier maps are converted into the SDK's nested request objects.

(def ^:private claude-tag-params "com.anthropic.models.beta.organization.claudetag.")

(defn list-claude-tag-bundles
  "List Claude Tag bundles. Options: `:limit`, `:page`, `:betas`."
  ([client] (list-claude-tag-bundles client {}))
  ([client opts] (with-api-errors (admin-list client ["claudeTag" "bundles"] (str claude-tag-params "bundles.BundleListParams") opts))))
(defn create-claude-tag-bundle
  "Create a Claude Tag bundle from a map accepted by the SDK."
  [client req]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles"] "create"
                (str claude-tag-params "bundles.BundleCreateParams") req)))
(defn get-claude-tag-bundle
  "Retrieve one Claude Tag bundle by id."
  [client bundle-id]
  (with-api-errors (admin-call client ["claudeTag" "bundles"] "retrieve" (str claude-tag-params "bundles.BundleRetrieveParams") {:bundle-id bundle-id})))
(defn update-claude-tag-bundle
  "Update a Claude Tag bundle's `:instructions` and/or `:betas`."
  [client bundle-id changes]
  (when-not bundle-id (missing-key! :bundle-id))
  (with-api-errors
    (admin-call client ["claudeTag" "bundles"] "update"
                (str claude-tag-params "bundles.BundleUpdateParams")
                (assoc changes :bundle-id bundle-id))))

(defn create-claude-tag-bundle-credential
  "Create a Claude Tag bundle credential. `:auth` is a type-discriminated map
  accepted by the generated SDK, for example `{:type :basic :username ...}`."
  [client bundle-id req]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "credentials"] "create"
                (str claude-tag-params "bundles.credentials.CredentialCreateParams")
                (assoc req :bundle-id bundle-id))))
(defn get-claude-tag-bundle-credential [client bundle-id credential-id]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "credentials"] "retrieve"
                (str claude-tag-params "bundles.credentials.CredentialRetrieveParams")
                {:bundle-id bundle-id :credential-id credential-id})))
(defn update-claude-tag-bundle-credential [client bundle-id credential-id changes]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "credentials"] "update"
                (str claude-tag-params "bundles.credentials.CredentialUpdateParams")
                (assoc changes :bundle-id bundle-id :credential-id credential-id))))
(defn list-claude-tag-bundle-credentials
  ([client bundle-id] (list-claude-tag-bundle-credentials client bundle-id {}))
  ([client bundle-id opts]
   (with-api-errors
     (admin-list client ["claudeTag" "bundles" "credentials"]
                 (str claude-tag-params "bundles.credentials.CredentialListParams")
                 (assoc opts :bundle-id bundle-id)))))
(defn delete-claude-tag-bundle-credential [client bundle-id credential-id]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "credentials"] "delete"
                (str claude-tag-params "bundles.credentials.CredentialDeleteParams")
                {:bundle-id bundle-id :credential-id credential-id})))

(defn create-claude-tag-bundle-domain [client bundle-id req]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "domains"] "create"
                (str claude-tag-params "bundles.domains.DomainCreateParams")
                (assoc req :bundle-id bundle-id))))
(defn get-claude-tag-bundle-domain [client bundle-id domain-id]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "domains"] "retrieve"
                (str claude-tag-params "bundles.domains.DomainRetrieveParams")
                {:bundle-id bundle-id :domain-id domain-id})))
(defn update-claude-tag-bundle-domain [client bundle-id domain-id changes]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "domains"] "update"
                (str claude-tag-params "bundles.domains.DomainUpdateParams")
                (assoc changes :bundle-id bundle-id :domain-id domain-id))))
(defn list-claude-tag-bundle-domains
  ([client bundle-id] (list-claude-tag-bundle-domains client bundle-id {}))
  ([client bundle-id opts]
   (with-api-errors
     (admin-list client ["claudeTag" "bundles" "domains"]
                 (str claude-tag-params "bundles.domains.DomainListParams")
                 (assoc opts :bundle-id bundle-id)))))
(defn delete-claude-tag-bundle-domain [client bundle-id domain-id]
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "domains"] "delete"
                (str claude-tag-params "bundles.domains.DomainDeleteParams")
                {:bundle-id bundle-id :domain-id domain-id})))

(defn get-claude-tag-bundle-repositories
  "Retrieve the repository allowlist for a Claude Tag bundle. Options include `:betas`."
  ([client bundle-id] (get-claude-tag-bundle-repositories client bundle-id {}))
  ([client bundle-id opts]
   (when-not bundle-id (missing-key! :bundle-id))
   (with-api-errors
     (admin-call client ["claudeTag" "bundles" "repositories"] "retrieve"
                 (str claude-tag-params "bundles.repositories.RepositoryRetrieveParams")
                 (assoc opts :bundle-id bundle-id)))))

(defn update-claude-tag-bundle-repositories
  "Update a Claude Tag bundle's `:repositories` allowlist."
  [client bundle-id changes]
  (when-not bundle-id (missing-key! :bundle-id))
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "repositories"] "update"
                (str claude-tag-params "bundles.repositories.RepositoryUpdateParams")
                (assoc changes :bundle-id bundle-id))))

(defn get-claude-tag-bundle-plugins
  "Retrieve the plugin allowlist for a Claude Tag bundle. Options include `:betas`."
  ([client bundle-id] (get-claude-tag-bundle-plugins client bundle-id {}))
  ([client bundle-id opts]
   (when-not bundle-id (missing-key! :bundle-id))
   (with-api-errors
     (admin-call client ["claudeTag" "bundles" "plugins"] "retrieve"
                 (str claude-tag-params "bundles.plugins.PluginRetrieveParams")
                 (assoc opts :bundle-id bundle-id)))))

(defn update-claude-tag-bundle-plugins
  "Update a Claude Tag bundle's `:plugin-ids` allowlist."
  [client bundle-id changes]
  (when-not bundle-id (missing-key! :bundle-id))
  (with-api-errors
    (admin-call client ["claudeTag" "bundles" "plugins"] "update"
                (str claude-tag-params "bundles.plugins.PluginUpdateParams")
                (assoc changes :bundle-id bundle-id))))

(defn create-claude-tag-bundle-target
  "Attach a target to a Claude Tag bundle. Requires `:target`, a map such as
  `{:type :slack-channel :slack-channel-id \"C123\"}` or
  `{:type :slack-workspace :slack-workspace-id \"T456\"}`."
  [client bundle-id req]
  (when-not (:target req) (missing-key! :target))
  (with-api-errors (admin-call client ["claudeTag" "bundles" "targets"] "create" (str claude-tag-params "bundles.targets.TargetCreateParams") (assoc req :bundle-id bundle-id))))
(defn get-claude-tag-bundle-target
  "Retrieve one target of a Claude Tag bundle."
  [client bundle-id target-id]
  (with-api-errors (admin-call client ["claudeTag" "bundles" "targets"] "retrieve" (str claude-tag-params "bundles.targets.TargetRetrieveParams") {:bundle-id bundle-id :target-id target-id})))
(defn list-claude-tag-bundle-targets
  "List the targets of a Claude Tag bundle. Options: `:limit`, `:page`, `:betas`."
  ([client bundle-id] (list-claude-tag-bundle-targets client bundle-id {}))
  ([client bundle-id opts] (with-api-errors (admin-list client ["claudeTag" "bundles" "targets"] (str claude-tag-params "bundles.targets.TargetListParams") (assoc opts :bundle-id bundle-id)))))
(defn delete-claude-tag-bundle-target
  "Detach a target from a Claude Tag bundle. Returns the delete response as a map."
  [client bundle-id target-id]
  (with-api-errors (admin-call client ["claudeTag" "bundles" "targets"] "delete" (str claude-tag-params "bundles.targets.TargetDeleteParams") {:bundle-id bundle-id :target-id target-id})))

(defn create-claude-tag-slack-channel
  "Configure Claude Tag for a Slack channel. Requires `:slack`
  (`{:channel-id ... :workspace-id ...}`); optional `:settings`."
  [client req]
  (when-not (:slack req) (missing-key! :slack))
  (with-api-errors (admin-call client ["claudeTag" "slackChannels"] "create" (str claude-tag-params "slackchannels.SlackChannelCreateParams") req)))
(defn get-claude-tag-slack-channel
  "Retrieve a Claude Tag Slack channel. Options: `:include-inherited`."
  ([client id] (get-claude-tag-slack-channel client id {}))
  ([client id opts] (with-api-errors (admin-call client ["claudeTag" "slackChannels"] "retrieve" (str claude-tag-params "slackchannels.SlackChannelRetrieveParams") (assoc opts :id id)))))
(defn list-claude-tag-slack-channels
  "List Claude Tag Slack channels. Requires `:slack-workspace-id`. Options:
  `:slack-channel-id`, `:include-inherited`, `:limit`, `:page`, `:betas`."
  [client opts]
  (when-not (:slack-workspace-id opts) (missing-key! :slack-workspace-id))
  (with-api-errors (admin-list client ["claudeTag" "slackChannels"] (str claude-tag-params "slackchannels.SlackChannelListParams") opts)))
(defn update-claude-tag-slack-channel
  "Update a Claude Tag Slack channel's `:settings`."
  [client id changes]
  (with-api-errors (admin-call client ["claudeTag" "slackChannels"] "update" (str claude-tag-params "slackchannels.SlackChannelUpdateParams") (assoc changes :id id))))
(defn delete-claude-tag-slack-channel
  "Remove a Claude Tag Slack channel configuration. Returns the delete response as a map."
  [client id]
  (with-api-errors (admin-call client ["claudeTag" "slackChannels"] "delete" (str claude-tag-params "slackchannels.SlackChannelDeleteParams") {:id id})))

(defn list-claude-tag-slack-workspaces
  "List Claude Tag Slack workspaces. Options: `:slack-workspace-id`,
  `:include-inherited`, `:limit`, `:page`, `:betas`."
  ([client] (list-claude-tag-slack-workspaces client {}))
  ([client opts] (with-api-errors (admin-list client ["claudeTag" "slackWorkspaces"] (str claude-tag-params "slackworkspaces.SlackWorkspaceListParams") opts))))
(defn get-claude-tag-slack-workspace
  "Retrieve a Claude Tag Slack workspace. Options: `:include-inherited`."
  ([client id] (get-claude-tag-slack-workspace client id {}))
  ([client id opts] (with-api-errors (admin-call client ["claudeTag" "slackWorkspaces"] "retrieve" (str claude-tag-params "slackworkspaces.SlackWorkspaceRetrieveParams") (assoc opts :id id)))))
(defn update-claude-tag-slack-workspace
  "Update a Claude Tag Slack workspace's `:settings`."
  [client id changes]
  (with-api-errors (admin-call client ["claudeTag" "slackWorkspaces"] "update" (str claude-tag-params "slackworkspaces.SlackWorkspaceUpdateParams") (assoc changes :id id))))

;; ---- Claude Code managed settings -----------------------------------------
;; `:mode` is `{:type :organization}` or `{:type :rbac-groups}`. Settings
;; documents are passed through as maps, preserving their provider-defined keys.

(def ^:private claude-code-managed-settings-params
  "com.anthropic.models.beta.organization.claudecode.managedsettings.")

(defn get-claude-code-managed-settings-configuration
  "Retrieve the organization-wide Claude Code managed-settings configuration."
  [client]
  (with-api-errors
    (admin-call client ["claudeCode" "managedSettings" "configuration"] "retrieve"
                (str claude-code-managed-settings-params "configuration.ConfigurationRetrieveParams") {})))

(defn update-claude-code-managed-settings-configuration
  "Update Claude Code managed-settings mode or RBAC group order."
  [client changes]
  (with-api-errors
    (admin-call client ["claudeCode" "managedSettings" "configuration"] "update"
                (str claude-code-managed-settings-params "configuration.ConfigurationUpdateParams") changes)))

(defn get-claude-code-rbac-group-default-managed-settings
  "Retrieve the default Claude Code settings for RBAC groups."
  [client]
  (with-api-errors
    (admin-call client ["claudeCode" "managedSettings" "rbacGroupDefault"] "retrieve"
                (str claude-code-managed-settings-params "rbacgroupdefault.RbacGroupDefaultRetrieveParams") {})))

(defn update-claude-code-rbac-group-default-managed-settings
  "Update the default Claude Code settings for RBAC groups."
  [client changes]
  (with-api-errors
    (admin-call client ["claudeCode" "managedSettings" "rbacGroupDefault"] "update"
                (str claude-code-managed-settings-params "rbacgroupdefault.RbacGroupDefaultUpdateParams") changes)))

(defn list-claude-code-rbac-group-managed-settings
  "List Claude Code managed settings for RBAC groups. Options: `:limit`, `:page`, `:betas`."
  ([client] (list-claude-code-rbac-group-managed-settings client {}))
  ([client opts]
   (with-api-errors
     (admin-list client ["claudeCode" "managedSettings" "rbacGroups"]
                 (str claude-code-managed-settings-params "rbacgroups.RbacGroupListParams") opts))))

(defn get-claude-code-rbac-group-managed-settings
  "Retrieve Claude Code managed settings for an RBAC group."
  [client rbac-group-id]
  (when-not rbac-group-id (missing-key! :rbac-group-id))
  (with-api-errors
    (admin-call client ["claudeCode" "managedSettings" "rbacGroups"] "retrieve"
                (str claude-code-managed-settings-params "rbacgroups.RbacGroupRetrieveParams")
                {:rbac-group-id rbac-group-id})))

(defn set-claude-code-rbac-group-managed-settings
  "Set Claude Code managed settings for an RBAC group."
  [client rbac-group-id changes]
  (when-not rbac-group-id (missing-key! :rbac-group-id))
  (with-api-errors
    (admin-call client ["claudeCode" "managedSettings" "rbacGroups"] "set"
                (str claude-code-managed-settings-params "rbacgroups.RbacGroupSetParams")
                (assoc changes :rbac-group-id rbac-group-id))))

(defn delete-claude-code-rbac-group-managed-settings
  "Delete Claude Code managed settings for an RBAC group."
  [client rbac-group-id]
  (when-not rbac-group-id (missing-key! :rbac-group-id))
  (with-api-errors
    (admin-call client ["claudeCode" "managedSettings" "rbacGroups"] "delete"
                (str claude-code-managed-settings-params "rbacgroups.RbacGroupDeleteParams")
                {:rbac-group-id rbac-group-id})))

;; ---- Telemetry destinations ------------------------------------------------
;; `:workspaces` is `{:type :all}`, `{:type :include :workspace-ids [...]}` or
;; `{:type :exclude :workspace-ids [...]}`; `:state` is `{:type :enabled}` or
;; `{:type :disabled}`; `:traces` takes `:enabled`, `:endpoint-url`,
;; `:content-mode` and `:max-content-bytes`. `:headers` is a map of header
;; name strings to values, sent verbatim.

(def ^:private telemetry-params "com.anthropic.models.beta.organization.telemetrydestinations.")

(defn create-telemetry-destination
  "Create an OpenTelemetry destination. Requires `:endpoint-url` and
  `:workspaces`; optional `:display-name`, `:headers`, `:traces`, `:betas`."
  [client req]
  (when-not (:endpoint-url req) (missing-key! :endpoint-url))
  (when-not (:workspaces req) (missing-key! :workspaces))
  (with-api-errors (admin-call client "telemetryDestinations" "create" (str telemetry-params "TelemetryDestinationCreateParams") req)))
(defn get-telemetry-destination
  "Retrieve one telemetry destination by id."
  [client destination-id]
  (with-api-errors (admin-call client "telemetryDestinations" "retrieve" (str telemetry-params "TelemetryDestinationRetrieveParams") {:destination-id destination-id})))
(defn list-telemetry-destinations
  "List telemetry destinations. Options: `:workspace-ids`, `:limit`, `:page`, `:betas`."
  ([client] (list-telemetry-destinations client {}))
  ([client opts] (with-api-errors (admin-list client "telemetryDestinations" (str telemetry-params "TelemetryDestinationListParams") opts))))
(defn update-telemetry-destination
  "Update a telemetry destination's `:display-name`, `:endpoint-url`,
  `:headers`, `:state`, `:traces`, or `:workspaces`."
  [client destination-id changes]
  (with-api-errors (admin-call client "telemetryDestinations" "update" (str telemetry-params "TelemetryDestinationUpdateParams") (assoc changes :destination-id destination-id))))
(defn delete-telemetry-destination
  "Delete a telemetry destination. Returns the delete response as a map."
  [client destination-id]
  (with-api-errors
    (let [result (admin-call client "telemetryDestinations" "delete"
                             (str telemetry-params "TelemetryDestinationDeleteParams")
                             {:destination-id destination-id})]
      ;; anthropic-java 3.23 renamed the deleted object's wire field from `id`
      ;; to `telemetry_destination_id`. Keep the established public `:id`.
      (cond-> result
        (:telemetry-destination-id result) (assoc :id (:telemetry-destination-id result))))))
(defn test-telemetry-destination
  "Send a test export to a telemetry destination. Returns `{:result {:type
  :success}}` or a `:failure` result with its reason."
  [client destination-id]
  (with-api-errors (admin-call client "telemetryDestinations" "test" (str telemetry-params "TelemetryDestinationTestParams") {:destination-id destination-id})))

(defn add-telemetry-destination-workspace
  "Add a workspace to a telemetry destination's workspace list."
  [client destination-id workspace-id]
  (with-api-errors (admin-call client ["telemetryDestinations" "workspaces"] "add" (str telemetry-params "workspaces.WorkspaceAddParams") {:destination-id destination-id :workspace-id workspace-id})))
(defn list-telemetry-destination-workspaces
  "List the workspaces of a telemetry destination. Options: `:limit`, `:page`, `:betas`."
  ([client destination-id] (list-telemetry-destination-workspaces client destination-id {}))
  ([client destination-id opts] (with-api-errors (admin-list client ["telemetryDestinations" "workspaces"] (str telemetry-params "workspaces.WorkspaceListParams") (assoc opts :destination-id destination-id)))))
(defn remove-telemetry-destination-workspace
  "Remove a workspace from a telemetry destination's workspace list."
  [client destination-id workspace-id]
  (with-api-errors (admin-call client ["telemetryDestinations" "workspaces"] "remove" (str telemetry-params "workspaces.WorkspaceRemoveParams") {:destination-id destination-id :workspace-id workspace-id})))

;; Stable counterparts intentionally retain `stable` in their names: the
;; unqualified names above remain the pre-existing beta API.
(def ^:private stable-telemetry-params
  "com.anthropic.models.organization.telemetrydestinations.")

(defn create-stable-telemetry-destination [client changes]
  (with-api-errors (stable-admin-call client "telemetryDestinations" "create"
                                      (str stable-telemetry-params "TelemetryDestinationCreateParams") changes)))
(defn get-stable-telemetry-destination [client id]
  (with-api-errors (stable-admin-call client "telemetryDestinations" "retrieve"
                                      (str stable-telemetry-params "TelemetryDestinationRetrieveParams") {:destination-id id})))
(defn update-stable-telemetry-destination [client id changes]
  (with-api-errors (stable-admin-call client "telemetryDestinations" "update"
                                      (str stable-telemetry-params "TelemetryDestinationUpdateParams")
                                      (assoc changes :destination-id id))))
(defn list-stable-telemetry-destinations
  ([client] (list-stable-telemetry-destinations client {}))
  ([client opts] (with-api-errors (stable-admin-list client "telemetryDestinations"
                                                    (str stable-telemetry-params "TelemetryDestinationListParams") opts))))
(defn delete-stable-telemetry-destination [client id]
  (with-api-errors (stable-admin-call client "telemetryDestinations" "delete"
                                      (str stable-telemetry-params "TelemetryDestinationDeleteParams") {:destination-id id})))
(defn test-stable-telemetry-destination [client id]
  (with-api-errors (stable-admin-call client "telemetryDestinations" "test"
                                      (str stable-telemetry-params "TelemetryDestinationTestParams") {:destination-id id})))
(defn add-stable-telemetry-destination-workspace [client destination-id workspace-id]
  (with-api-errors (stable-admin-call client ["telemetryDestinations" "workspaces"] "add"
                                      (str stable-telemetry-params "workspaces.WorkspaceAddParams")
                                      {:destination-id destination-id :workspace-id workspace-id})))
(defn list-stable-telemetry-destination-workspaces
  ([client destination-id] (list-stable-telemetry-destination-workspaces client destination-id {}))
  ([client destination-id opts]
   (with-api-errors (stable-admin-list client ["telemetryDestinations" "workspaces"]
                                       (str stable-telemetry-params "workspaces.WorkspaceListParams")
                                       (assoc opts :destination-id destination-id)))))
(defn remove-stable-telemetry-destination-workspace [client destination-id workspace-id]
  (with-api-errors (stable-admin-call client ["telemetryDestinations" "workspaces"] "remove"
                                      (str stable-telemetry-params "workspaces.WorkspaceRemoveParams")
                                      {:destination-id destination-id :workspace-id workspace-id})))

;; ---- Organization webhook endpoints ---------------------------------------

(def ^:private webhook-params "com.anthropic.models.beta.organization.webhooks.")

(defn create-webhook-endpoint
  "Create an organization webhook endpoint. Requires `:url` and
  `:enabled-events` (keywords such as `:user-profile-enforcement-action-opened`);
  optional `:name`, `:description`, `:betas`. The returned map carries the
  `:signing-secret`, which is only shown once."
  [client req]
  (when-not (:url req) (missing-key! :url))
  (when-not (seq (:enabled-events req)) (missing-key! :enabled-events))
  (with-api-errors (admin-call client "webhooks" "create" (str webhook-params "WebhookCreateParams") req)))
(defn get-webhook-endpoint
  "Retrieve one organization webhook endpoint by id."
  [client webhook-endpoint-id]
  (with-api-errors (admin-call client "webhooks" "retrieve" (str webhook-params "WebhookRetrieveParams") {:webhook-endpoint-id webhook-endpoint-id})))
(defn list-webhook-endpoints
  "List organization webhook endpoints. Options: `:limit`, `:after-id`,
  `:before-id`, `:order` (`:asc`/`:desc`), `:betas`."
  ([client] (list-webhook-endpoints client {}))
  ([client opts] (with-api-errors (admin-list client "webhooks" (str webhook-params "WebhookListParams") opts))))
(defn update-webhook-endpoint
  "Update a webhook endpoint's `:url`, `:name`, `:description`,
  `:enabled-events`, or `:state` (`:enabled`/`:disabled`)."
  [client webhook-endpoint-id changes]
  (with-api-errors (admin-call client "webhooks" "update" (str webhook-params "WebhookUpdateParams") (assoc changes :webhook-endpoint-id webhook-endpoint-id))))
(defn delete-webhook-endpoint
  "Delete an organization webhook endpoint. Returns the delete response as a map."
  [client webhook-endpoint-id]
  (with-api-errors (admin-call client "webhooks" "delete" (str webhook-params "WebhookDeleteParams") {:webhook-endpoint-id webhook-endpoint-id})))
(defn regenerate-webhook-signing-secret
  "Rotate a webhook endpoint's signing secret. Returns `{:signing-secret ...}`."
  [client webhook-endpoint-id]
  (with-api-errors (admin-call client "webhooks" "regenerateSigningSecret" (str webhook-params "WebhookRegenerateSigningSecretParams") {:webhook-endpoint-id webhook-endpoint-id})))

;; ---- Beta workspace rate limits --------------------------------------------

;; Beta workspaces retain their own request and response models because data
;; privacy storage controls are not available on the stable workspace surface.
(def ^:private beta-workspace-params "com.anthropic.models.beta.organization.workspaces.")

(defn create-beta-workspace
  "Create a beta workspace. Requires `:name`; accepts beta workspace fields
  including `:inference-data-privacy` storage members such as `{:type :none}`."
  [client changes]
  (when-not (:name changes) (missing-key! :name))
  (with-api-errors (admin-call client "workspaces" "create"
                               (str beta-workspace-params "WorkspaceCreateParams") changes)))

(defn get-beta-workspace
  ([client workspace-id] (get-beta-workspace client workspace-id {}))
  ([client workspace-id opts]
   (when-not workspace-id (missing-key! :workspace-id))
   (with-api-errors (admin-call client "workspaces" "retrieve"
                                 (str beta-workspace-params "WorkspaceRetrieveParams")
                                 (assoc opts :workspace-id workspace-id)))))

(defn update-beta-workspace [client workspace-id changes]
  (when-not workspace-id (missing-key! :workspace-id))
  (with-api-errors (admin-call client "workspaces" "update"
                               (str beta-workspace-params "WorkspaceUpdateParams")
                               (assoc changes :workspace-id workspace-id))))

(defn list-beta-workspaces
  ([client] (list-beta-workspaces client {}))
  ([client opts]
   (with-api-errors (admin-list client "workspaces"
                                 (str beta-workspace-params "WorkspaceListParams") opts))))

(defn archive-beta-workspace [client workspace-id]
  (when-not workspace-id (missing-key! :workspace-id))
  (with-api-errors (admin-call client "workspaces" "archive"
                               (str beta-workspace-params "WorkspaceArchiveParams")
                               {:workspace-id workspace-id})))

(defn update-beta-workspace-rate-limit
  "Update a workspace rate limit through the beta organization API. Takes the
  same `:limits` as `update-workspace-rate-limit`."
  [client workspace-id rate-limit-id {:keys [limits] :as changes}]
  (when-not (seq limits) (missing-key! :limits))
  (with-api-errors (admin-call client ["workspaces" "rateLimits"] "update" "com.anthropic.models.beta.organization.workspaces.ratelimits.RateLimitUpdateParams" (assoc changes :workspace-id workspace-id :rate-limit-id rate-limit-id))))
