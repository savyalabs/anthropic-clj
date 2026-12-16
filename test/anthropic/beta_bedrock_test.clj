(ns anthropic.beta-bedrock-test
  (:require [anthropic.beta.bedrock :as bedrock]
            [anthropic.impl.sdk :as sdk]
            [anthropic.stream :as stream]
            [clojure.test :refer [deftest is]])
  (:import (com.anthropic.core.http StreamResponse)
           (java.util Optional)))

(def ^:private invoke #'bedrock/invoke)
(def ^:private response-map #'bedrock/response-map)
(def ^:private page-items #'bedrock/page-items)
(def ^:private consume #'bedrock/consume)
(def ^:private lazy-page #'bedrock/lazy-page)

(defn- recorded-call [f]
  (let [params (atom nil)]
    (with-redefs-fn {invoke (fn [target _ & args] (if (seq args) (do (reset! params (first args)) (first args)) target))
                     response-map identity page-items vector consume vector lazy-page (fn [open] [(open)])
                     #'stream/start! (fn [open _ _] (open))}
      f)
    @params))

(defn- missing [f] (try (f) nil (catch clojure.lang.ExceptionInfo e (ex-data e))))

(defn- value [params getter]
  (let [result (sdk/dynamic-call params getter)]
    (if (instance? Optional result)
      (when (.isPresent ^Optional result) (.get ^Optional result))
      result)))

(defn- assert-param-values [params expected]
  (doseq [[getter expected-value] expected]
    (is (= expected-value (value params getter))
        (str (.getName (class params)) "." getter))))

(defn- response-call [f response]
  (with-redefs-fn
    {invoke (fn [target method & _args]
              (cond
                (contains? #{"create" "retrieve" "send"} method) response
                (nil? target) :client
                :else (if (= method "beta") :beta target)))}
    f))

(defn- stream-response [events]
  (reify StreamResponse
    (stream [_] (.stream ^java.util.Collection events))
    (close [_])))

(defn- streamed [f events]
  (let [real-invoke @invoke]
    (with-redefs-fn
      {invoke (fn [target method & args]
                (cond
                  (= method "streamStreaming") (stream-response events)
                  (nil? target) :client
                  (= method "beta") :beta
                  (keyword? target) target
                  :else (apply real-invoke target method args)))}
      f)))

(defn- sdk-response [class-name body]
  (sdk/->sdk-object (Class/forName class-name) body))

(deftest typed-builder-handles-nested-fields-enums-and-event-unions
  (let [agent (sdk/->dynamic-params "com.anthropic.models.beta.bedrock.agents.BedrockAgentCreateParams"
                                   {:name "helper" :model :claude-sonnet-4-5
                                    :execution-identity {:type :aws-role :role-arn "arn:aws:iam::1:role/helper"}
                                    :metadata {:team "sdk"}})
        event-class (Class/forName "com.anthropic.models.beta.bedrock.sessions.events.BetaManagedAgentsBedrockEventParams")]
    (is (= "helper" (.name agent)))
    (is (= "arn:aws:iam::1:role/helper" (.roleArn (.executionIdentity agent))))
    (doseq [[event type] [[{:type :user-message :content "hello"} "user_message"]
                          [{:type :user-interrupt} "user_interrupt"]
                          [{:type :user-tool-confirmation :tool-use-id "tool_1" :result :allow} "user_tool_confirmation"]
                          [{:type :user-custom-tool-result :custom-tool-use-id "custom_1" :content [{:type :text :text "ok"}]} "user_custom_tool_result"]
                          [{:type :system-message :content [{:type :text :text "system"}]} "system_message"]
                          [{:type :user-mcp-elicitation-response :mcp-elicitation-id "el_1" :action :accept} "user_mcp_elicitation_response"]]]
      (is (= type (str (.type (sdk/->sdk-object event-class event))))))))

(deftest generic-response-conversion-keeps-new-bedrock-actors-and-analytics-fields
  (let [iam-user {"type" "iam_user_actor" "arn" "arn:aws:iam::1:user/ada" "iam_user_id" "AIDA"}
        root-user {"type" "root_user_actor" "arn" "arn:aws:iam::1:root"}
        agent (sdk-response "com.anthropic.models.beta.bedrock.agents.BetaManagedAgentsBedrockAgent"
                            {"id" "agent_1" "name" "helper" "type" "bedrock" "created_by" iam-user})
        store (sdk-response "com.anthropic.models.beta.bedrock.memorystores.BetaManagedAgentsBedrockMemoryStore"
                            {"id" "store_1" "name" "store" "type" "bedrock" "created_by" root-user})
        version (sdk-response "com.anthropic.models.beta.bedrock.memorystores.memoryversions.BetaManagedAgentsBedrockMemoryVersion"
                              {"id" "version_1" "memory_id" "memory_1" "memory_store_id" "store_1"
                               "created_at" "2026-10-02T08:00:00Z" "operation" "create" "type" "memory_version"
                               "created_by" iam-user "redacted_by" root-user})
        event (sdk-response "com.anthropic.models.beta.bedrock.sessions.events.BetaManagedAgentsBedrockSessionEvent"
                            {"id" "event_1" "type" "user_interrupt" "sent_by" iam-user})
        stable-activity (sdk-response "com.anthropic.models.organization.analytics.AnalyticsPluginActivity"
                                      {"organization_plugin_id" "plg_1" "qualified_plugin_name" "acme/weather"})
        beta-activity (sdk-response "com.anthropic.models.beta.organization.analytics.BetaAnalyticsPluginActivity"
                                    {"organization_plugin_id" "plg_2" "qualified_plugin_name" "acme/rain"})]
    (is (= {:type :iam-user-actor :arn "arn:aws:iam::1:user/ada" :iam-user-id "AIDA"}
           (:created-by (@response-map agent))))
    (is (= {:type :root-user-actor :arn "arn:aws:iam::1:root"}
           (:created-by (@response-map store))))
    (is (= {:type :iam-user-actor :arn "arn:aws:iam::1:user/ada" :iam-user-id "AIDA"}
           (:created-by (@response-map version))))
    (is (= {:type :root-user-actor :arn "arn:aws:iam::1:root"}
           (:redacted-by (@response-map version))))
    (is (= {:type :iam-user-actor :arn "arn:aws:iam::1:user/ada" :iam-user-id "AIDA"}
           (:sent-by (@response-map event))))
    (is (= {:organization-plugin-id "plg_1" :qualified-plugin-name "acme/weather"}
           (@response-map stable-activity)))
    (is (= {:organization-plugin-id "plg_2" :qualified-plugin-name "acme/rain"}
           (@response-map beta-activity)))))

(deftest wrappers-build-sdk-params-with-path-and-request-values
  (let [agent {:name "helper" :model :claude-sonnet-4-5 :execution-identity {:type :aws-role :role-arn "arn:aws:iam::1:role/helper"}}
        session {:agent "agent_1" :environment-id "env_1"}
        calls [[#(bedrock/create-agent nil agent) {"name" "helper" "system" nil}]
               [#(bedrock/get-agent nil "agent_1") {"agentId" "agent_1"}]
               [#(bedrock/update-agent nil "agent_1" {:name "updated"}) {"agentId" "agent_1" "name" "updated"}]
               [#(bedrock/list-agents nil {:limit 3}) {"limit" 3}]
               [#(bedrock/archive-agent nil "agent_1") {"agentId" "agent_1"}]
               [#(bedrock/list-agent-versions nil "agent_1" {:limit 3}) {"agentId" "agent_1" "limit" 3}]
               [#(bedrock/create-session nil session) {"environmentId" "env_1"}]
               [#(bedrock/get-session nil "session_1") {"sessionId" "session_1"}]
               [#(bedrock/update-session nil "session_1" {:title "updated"}) {"sessionId" "session_1" "title" "updated"}]
               [#(bedrock/list-sessions nil {:limit 3}) {"limit" 3}]
               [#(bedrock/archive-session nil "session_1") {"sessionId" "session_1"}]
               [#(bedrock/delete-session nil "session_1") {"sessionId" "session_1"}]
               [#(bedrock/list-session-events nil "session_1" {:limit 3}) {"sessionId" "session_1" "limit" 3}]
               [#(bedrock/send-session-events nil "session_1" [{:type :user-message :content "hi"}]) {"sessionId" "session_1"}]
               [#(bedrock/stream-session-events nil "session_1" {:event-deltas [:text]} nil) {"sessionId" "session_1"}]
               [#(bedrock/stream-session-events-handle nil "session_1" {:event-deltas [:text]} nil) {"sessionId" "session_1"}]
               [#(bedrock/stream-session-events-queue nil "session_1" {:event-deltas [:text]}) {"sessionId" "session_1"}]
               [#(bedrock/get-session-thread nil "session_1" "thread_1") {"sessionId" "session_1" "threadId" "thread_1"}]
               [#(bedrock/list-session-threads nil "session_1" {:limit 3}) {"sessionId" "session_1" "limit" 3}]
               [#(bedrock/archive-session-thread nil "session_1" "thread_1") {"sessionId" "session_1" "threadId" "thread_1"}]
               [#(bedrock/list-thread-events nil "session_1" "thread_1" {:limit 3}) {"sessionId" "session_1" "threadId" "thread_1" "limit" 3}]
               [#(bedrock/stream-thread-events nil "session_1" "thread_1" {:event-deltas [:text]} nil) {"sessionId" "session_1" "threadId" "thread_1"}]
               [#(bedrock/stream-thread-events-handle nil "session_1" "thread_1" {:event-deltas [:text]} nil) {"sessionId" "session_1" "threadId" "thread_1"}]
               [#(bedrock/stream-thread-events-queue nil "session_1" "thread_1" {:event-deltas [:text]}) {"sessionId" "session_1" "threadId" "thread_1"}]
               [#(bedrock/create-memory-store nil {:name "store"}) {"name" "store"}]
               [#(bedrock/get-memory-store nil "store_1") {"memoryStoreId" "store_1"}]
               [#(bedrock/update-memory-store nil "store_1" {:name "new"}) {"memoryStoreId" "store_1" "name" "new"}]
               [#(bedrock/list-memory-stores nil {:limit 3}) {"limit" 3}]
               [#(bedrock/archive-memory-store nil "store_1") {"memoryStoreId" "store_1"}]
               [#(bedrock/delete-memory-store nil "store_1") {"memoryStoreId" "store_1"}]
               [#(bedrock/create-memory nil "store_1" {:path "/memory.txt" :content "memory"}) {"memoryStoreId" "store_1" "path" "/memory.txt" "content" "memory"}]
               [#(bedrock/get-memory nil "store_1" "memory_1") {"memoryStoreId" "store_1" "memoryId" "memory_1"}]
               [#(bedrock/update-memory nil "store_1" "memory_1" {:path "/memory.txt" :content "new"}) {"memoryStoreId" "store_1" "memoryId" "memory_1" "content" "new"}]
               [#(bedrock/list-memories nil "store_1" {:limit 3}) {"memoryStoreId" "store_1" "limit" 3}]
               [#(bedrock/delete-memory nil "store_1" "memory_1" {:expected-content-sha256 "sha"}) {"memoryStoreId" "store_1" "memoryId" "memory_1" "expectedContentSha256" "sha"}]
               [#(bedrock/list-memory-versions nil "store_1" {:limit 3}) {"memoryStoreId" "store_1" "limit" 3}]
               [#(bedrock/get-memory-version nil "store_1" "version_1") {"memoryStoreId" "store_1" "memoryVersionId" "version_1"}]
               [#(bedrock/redact-memory-version nil "store_1" "version_1") {"memoryStoreId" "store_1" "memoryVersionId" "version_1"}]
               [#(bedrock/list-memory-stores-lazy nil {:limit 3}) {"limit" 3}]
               [#(bedrock/list-memories-lazy nil "store_1" {:limit 3}) {"memoryStoreId" "store_1" "limit" 3}]
               [#(bedrock/list-memory-versions-lazy nil "store_1" {:limit 3}) {"memoryStoreId" "store_1" "limit" 3}]
               [#(bedrock/list-agents-lazy nil {:limit 3}) {"limit" 3}]
               [#(bedrock/list-sessions-lazy nil {:limit 3}) {"limit" 3}]
               [#(bedrock/list-session-threads-lazy nil "session_1" {:limit 3}) {"sessionId" "session_1" "limit" 3}]
               [#(bedrock/list-thread-events-lazy nil "session_1" "thread_1" {:limit 3}) {"sessionId" "session_1" "threadId" "thread_1" "limit" 3}]
               [#(bedrock/list-agent-versions-lazy nil "agent_1" {:limit 3}) {"agentId" "agent_1" "limit" 3}]]]
    (doseq [[f expected] calls]
      (assert-param-values (recorded-call f) expected))))

(deftest send-session-events-builds-typed-events-with-text-content
  (let [params (recorded-call #(bedrock/send-session-events nil "session_1"
                                                               [{:type :user-message :content "hello"}
                                                                {:type :user-interrupt}
                                                                {:type :user-tool-confirmation :tool-use-id "tool_1" :result :allow}]))
        events (.events params)]
    (is (= ["user_message" "user_interrupt" "user_tool_confirmation"]
           (mapv #(str (.type %)) events)))
    (is (= {:type :user-message :content [{:type "text" :text "hello"}]}
           (sdk/obj->clj (first events))))))

(deftest public-functions-convert-real-sdk-responses
  (let [agent (sdk-response "com.anthropic.models.beta.bedrock.agents.BetaManagedAgentsBedrockAgent"
                            {:id "agent_1" :name "helper" :type "bedrock"})
        session (sdk-response "com.anthropic.models.beta.bedrock.sessions.BetaManagedAgentsBedrockSession"
                              {:id "session_1" :type "bedrock"})
        store (sdk-response "com.anthropic.models.beta.bedrock.memorystores.BetaManagedAgentsBedrockMemoryStore"
                            {:id "store_1" :name "store" :type "bedrock"})
        memory (sdk-response "com.anthropic.models.beta.memorystores.memories.BetaManagedAgentsMemory"
                             {:id "memory_1" :memory-store-id "store_1" :path "/memory.txt" :type "memory"})
        version (sdk-response "com.anthropic.models.beta.bedrock.memorystores.memoryversions.BetaManagedAgentsBedrockMemoryVersion"
                              {:id "version_1" :memory-id "memory_1" :memory-store-id "store_1" :type "memory_version"})
        event (sdk-response "com.anthropic.models.beta.bedrock.sessions.events.BetaManagedAgentsBedrockSessionEvent"
                            {:id "event_1" :type "user_interrupt"})]
    (is (= {:id "agent_1" :name "helper" :type "bedrock"}
           (response-call #(bedrock/create-agent nil {:name "helper" :model :claude-sonnet-4-5 :execution-identity "arn"}) agent)))
    (is (= {:id "session_1" :type "bedrock"}
           (response-call #(bedrock/create-session nil {:agent "agent_1" :environment-id "env_1"}) session)))
    (is (= {:id "store_1" :name "store" :type "bedrock"}
           (response-call #(bedrock/create-memory-store nil {:name "store"}) store)))
    (is (= {:id "memory_1" :memory-store-id "store_1" :path "/memory.txt" :type "memory"}
           (response-call #(bedrock/create-memory nil "store_1" {:path "/memory.txt" :content "memory"}) memory)))
    (is (= {:id "version_1" :memory-id "memory_1" :memory-store-id "store_1" :type "memory_version"}
           (response-call #(bedrock/get-memory-version nil "store_1" "version_1") version)))
    (is (= {:id "event_1" :type :user-interrupt}
           (response-call #(bedrock/send-session-events nil "session_1" [{:type :user-interrupt}]) event)))))

(defn- event-fixture []
  [(sdk-response "com.anthropic.models.beta.bedrock.sessions.events.BetaManagedAgentsBedrockSessionEvent"
                 {:id "event_1" :type "user_interrupt"})
   (sdk-response "com.anthropic.models.beta.bedrock.sessions.events.BetaManagedAgentsBedrockSessionEvent"
                 {:id "event_2" :type "user_interrupt"})])

(def ^:private streamed-events
  [{:id "event_1" :type :user-interrupt}
   {:id "event_2" :type :user-interrupt}])

(deftest stream-session-events-delivers-converted-events-in-order
  (let [received (atom [])]
    (is (= streamed-events
           (streamed #(bedrock/stream-session-events nil "session_1" {} (fn [event] (swap! received conj event)))
                     (event-fixture))))
    (is (= streamed-events @received))))

(deftest stream-thread-events-delivers-converted-events-in-order
  (let [received (atom [])]
    (is (= streamed-events
           (streamed #(bedrock/stream-thread-events nil "session_1" "thread_1" {} (fn [event] (swap! received conj event)))
                     (event-fixture))))
    (is (= streamed-events @received))))

(deftest public-id-taking-functions-report-missing-keys
  (doseq [[f key] [[#(bedrock/get-agent nil nil) :agent-id]
                   [#(bedrock/update-agent nil nil {}) :agent-id]
                   [#(bedrock/archive-agent nil nil) :agent-id]
                   [#(bedrock/list-agent-versions nil nil {}) :agent-id]
                   [#(bedrock/get-session nil nil) :session-id]
                   [#(bedrock/update-session nil nil {}) :session-id]
                   [#(bedrock/archive-session nil nil) :session-id]
                   [#(bedrock/delete-session nil nil) :session-id]
                   [#(bedrock/list-session-events nil nil {}) :session-id]
                   [#(bedrock/send-session-events nil nil []) :session-id]
                   [#(bedrock/stream-session-events nil nil {} nil) :session-id]
                   [#(bedrock/stream-session-events-handle nil nil {} nil) :session-id]
                   [#(bedrock/stream-session-events-queue nil nil {}) :session-id]
                   [#(bedrock/get-session-thread nil nil "thread_1") :session-id]
                   [#(bedrock/get-session-thread nil "session_1" nil) :thread-id]
                   [#(bedrock/list-session-threads nil nil {}) :session-id]
                   [#(bedrock/archive-session-thread nil nil "thread_1") :session-id]
                   [#(bedrock/archive-session-thread nil "session_1" nil) :thread-id]
                   [#(bedrock/list-thread-events nil nil "thread_1" {}) :session-id]
                   [#(bedrock/list-thread-events nil "session_1" nil {}) :thread-id]
                   [#(bedrock/stream-thread-events nil nil "thread_1" {} nil) :session-id]
                   [#(bedrock/stream-thread-events nil "session_1" nil {} nil) :thread-id]
                   [#(bedrock/stream-thread-events-handle nil nil "thread_1" {} nil) :session-id]
                   [#(bedrock/stream-thread-events-handle nil "session_1" nil {} nil) :thread-id]
                   [#(bedrock/stream-thread-events-queue nil nil "thread_1" {}) :session-id]
                   [#(bedrock/stream-thread-events-queue nil "session_1" nil {}) :thread-id]
                   [#(bedrock/get-memory-store nil nil) :memory-store-id]
                   [#(bedrock/update-memory-store nil nil {}) :memory-store-id]
                   [#(bedrock/archive-memory-store nil nil) :memory-store-id]
                   [#(bedrock/delete-memory-store nil nil) :memory-store-id]
                   [#(bedrock/create-memory nil nil {}) :memory-store-id]
                   [#(bedrock/get-memory nil nil "memory_1") :memory-store-id]
                   [#(bedrock/get-memory nil "store_1" nil) :memory-id]
                   [#(bedrock/update-memory nil nil "memory_1" {}) :memory-store-id]
                   [#(bedrock/update-memory nil "store_1" nil {}) :memory-id]
                   [#(bedrock/delete-memory nil nil "memory_1" {}) :memory-store-id]
                   [#(bedrock/delete-memory nil "store_1" nil {}) :memory-id]
                   [#(bedrock/list-memories nil nil {}) :memory-store-id]
                   [#(bedrock/list-memory-versions nil nil {}) :memory-store-id]
                   [#(bedrock/get-memory-version nil nil "version_1") :memory-store-id]
                   [#(bedrock/get-memory-version nil "store_1" nil) :memory-version-id]
                   [#(bedrock/redact-memory-version nil nil "version_1") :memory-store-id]
                   [#(bedrock/redact-memory-version nil "store_1" nil) :memory-version-id]
                   [#(bedrock/list-memories-lazy nil nil {}) :memory-store-id]
                   [#(bedrock/list-memory-versions-lazy nil nil {}) :memory-store-id]
                   [#(bedrock/list-agent-versions-lazy nil nil {}) :agent-id]
                   [#(bedrock/list-session-threads-lazy nil nil {}) :session-id]
                   [#(bedrock/list-thread-events-lazy nil nil "thread_1" {}) :session-id]
                   [#(bedrock/list-thread-events-lazy nil "session_1" nil {}) :thread-id]]]
    (is (= {:anthropic/error :missing-key :key key} (missing #(recorded-call f))))))
