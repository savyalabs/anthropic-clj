(ns anthropic.beta.bedrock
  "Wrappers for the beta Bedrock managed-agents API.

  Use this namespace with an `anthropic.core/bedrock-client`, which is available
  when the `:bedrock` deps.edn alias is enabled. The API is reached through
  `client.beta().bedrock()` and uses AWS role ARNs for execution identity.

  Bedrock's managed-agents API is beta and may change."
  (:require [anthropic.beta]
            [anthropic.core]
            [anthropic.impl.sdk :as sdk]
            [anthropic.pagination :as pagination]
            [anthropic.stream :as stream-control])
  (:import (com.anthropic.core.http StreamResponse)
           (com.anthropic.errors AnthropicException)))

(set! *warn-on-reflection* true)

(def ^:private throw-normalized! @#'anthropic.core/throw-normalized!)

(defn- missing-key! [k]
  (throw (ex-info (str "Missing required key " k)
                  {:anthropic/error :missing-key :key k})))

(defn- invoke [target method & args]
  (clojure.lang.Reflector/invokeInstanceMethod target method (to-array args)))

(defn- builder
  "Build optional Bedrock parameters through the shared typed SDK builder."
  [class-name values]
  (sdk/->dynamic-params class-name values))

(defn- bedrock-service [client]
  (invoke (invoke client "beta") "bedrock"))

(defn- service [client & names]
  (reduce invoke (bedrock-service client) names))

(defn- response-map [response]
  (sdk/obj->clj response))

(defn- call [f]
  (try (f) (catch AnthropicException e (throw-normalized! e))))

(defn- page-items [page]
  (mapv response-map (iterator-seq (invoke (invoke page "autoPager") "iterator"))))

(defn- require-id! [id key] (or id (missing-key! key)))

(defn- agent-create-params [req]
  (doseq [k [:name :model :execution-identity]]
    (when-not (get req k) (missing-key! k)))
  (builder "com.anthropic.models.beta.bedrock.agents.BedrockAgentCreateParams"
           (-> req
               (dissoc :execution-identity)
               (assoc :aws-role-execution-identity
                      (if (map? (:execution-identity req))
                        (:role-arn (:execution-identity req))
                        (:execution-identity req))))))

(defn- session-create-params [req]
  (let [{:keys [agent environment-id]} req]
    (when-not agent (missing-key! :agent))
    (when-not environment-id (missing-key! :environment-id))
    (builder "com.anthropic.models.beta.bedrock.sessions.BedrockSessionCreateParams" req)))

(defn- event-params [event]
  (sdk/->sdk-object
   (Class/forName "com.anthropic.models.beta.bedrock.sessions.events.BetaManagedAgentsBedrockEventParams")
   (update event :content #(if (string? %) [{:type :text :text %}] %))))

(defn create-agent [client req]
  (call #(response-map (invoke (service client "agents") "create" (agent-create-params req)))))
(defn get-agent [client agent-id]
  (call #(response-map (invoke (service client "agents") "retrieve"
                               (builder "com.anthropic.models.beta.bedrock.agents.BedrockAgentRetrieveParams"
                                        {:agent-id (require-id! agent-id :agent-id)})))))
(defn update-agent [client agent-id changes]
  (call #(response-map (invoke (service client "agents") "update"
                               (builder "com.anthropic.models.beta.bedrock.agents.BedrockAgentUpdateParams"
                                        (assoc changes :agent-id (require-id! agent-id :agent-id)))))))
(defn list-agents
  ([client] (list-agents client {}))
  ([client opts] (call #(page-items (invoke (service client "agents") "list"
                                            (builder "com.anthropic.models.beta.bedrock.agents.BedrockAgentListParams" opts))))))
(defn archive-agent [client agent-id]
  (call #(response-map (invoke (service client "agents") "archive"
                               (builder "com.anthropic.models.beta.bedrock.agents.BedrockAgentArchiveParams"
                                        {:agent-id (require-id! agent-id :agent-id)})))))
(defn list-agent-versions [client agent-id opts]
  (call #(page-items (invoke (service client "agents" "versions") "list"
                             (builder "com.anthropic.models.beta.bedrock.agents.versions.BedrockVersionListParams"
                                      (assoc (or opts {}) :agent-id (require-id! agent-id :agent-id)))))))

(defn create-session [client req]
  (call #(response-map (invoke (service client "sessions") "create" (session-create-params req)))))
(defn get-session [client session-id]
  (call #(response-map (invoke (service client "sessions") "retrieve"
                               (builder "com.anthropic.models.beta.bedrock.sessions.BedrockSessionRetrieveParams"
                                        {:session-id (require-id! session-id :session-id)})))))
(defn update-session [client session-id changes]
  (call #(response-map (invoke (service client "sessions") "update"
                               (builder "com.anthropic.models.beta.bedrock.sessions.BedrockSessionUpdateParams"
                                        (assoc changes :session-id (require-id! session-id :session-id)))))))
(defn list-sessions
  ([client] (list-sessions client {}))
  ([client opts] (call #(page-items (invoke (service client "sessions") "list"
                                            (builder "com.anthropic.models.beta.bedrock.sessions.BedrockSessionListParams" opts))))))
(defn archive-session [client session-id]
  (call #(response-map (invoke (service client "sessions") "archive"
                               (builder "com.anthropic.models.beta.bedrock.sessions.BedrockSessionArchiveParams"
                                        {:session-id (require-id! session-id :session-id)})))))
(defn delete-session [client session-id]
  (call #(response-map (invoke (service client "sessions") "delete"
                               (builder "com.anthropic.models.beta.bedrock.sessions.BedrockSessionDeleteParams"
                                        {:session-id (require-id! session-id :session-id)})))))

(defn list-session-events
  ([client session-id] (list-session-events client session-id {}))
  ([client session-id opts]
   (call #(page-items (invoke (service client "sessions" "events") "list"
                              (builder "com.anthropic.models.beta.bedrock.sessions.events.BedrockEventListParams"
                                       (assoc opts :session-id (require-id! session-id :session-id))))))))
(defn send-session-events [client session-id events]
  (call #(response-map (invoke (service client "sessions" "events") "send"
                               (builder "com.anthropic.models.beta.bedrock.sessions.events.BedrockEventSendParams"
                                        {:session-id (require-id! session-id :session-id)
                                         :events (mapv event-params events)})))))

(defn- stream-params [class-name session-id thread-id opts]
  (let [deltas (:event-deltas opts)
        values (cond-> (assoc (dissoc (or opts {}) :buffer-size :map-event) :session-id (require-id! session-id :session-id))
                 thread-id (assoc :thread-id thread-id)
                 deltas (assoc :event-deltas deltas))]
    (builder class-name values)))

(defn- stream-event->map [event]
  (response-map event))
(defn- consume [stream on-event]
  (with-open [^StreamResponse s stream]
    (mapv (fn [event] (let [m (stream-event->map event)] (when on-event (on-event m)) m))
          (iterator-seq (invoke (invoke s "stream") "iterator")))))

(defn stream-session-events
  ([client session-id] (stream-session-events client session-id {} nil))
  ([client session-id opts] (stream-session-events client session-id opts nil))
  ([client session-id opts on-event]
   (call #(consume (invoke (service client "sessions" "events") "streamStreaming"
                           (stream-params "com.anthropic.models.beta.bedrock.sessions.events.BedrockEventStreamParams" session-id nil opts)) on-event))))
(defn stream-session-events-handle [client session-id opts on-event]
  (stream-control/start! #(invoke (service client "sessions" "events") "streamStreaming"
                                  (stream-params "com.anthropic.models.beta.bedrock.sessions.events.BedrockEventStreamParams" session-id nil opts))
                         on-event (assoc (or opts {}) :map-event stream-event->map)))
(defn stream-session-events-queue [client session-id opts]
  (stream-session-events-handle client session-id (assoc (or opts {}) :buffer-size (or (:buffer-size opts) 64)) nil))

(defn get-session-thread [client session-id thread-id]
  (call #(response-map (invoke (service client "sessions" "threads") "retrieve"
                               (builder "com.anthropic.models.beta.bedrock.sessions.threads.BedrockThreadRetrieveParams"
                                        {:session-id (require-id! session-id :session-id) :thread-id (require-id! thread-id :thread-id)})))))
(defn list-session-threads
  ([client session-id] (list-session-threads client session-id {}))
  ([client session-id opts] (call #(page-items (invoke (service client "sessions" "threads") "list"
                                                       (builder "com.anthropic.models.beta.bedrock.sessions.threads.BedrockThreadListParams"
                                                                (assoc opts :session-id (require-id! session-id :session-id))))))))
(defn archive-session-thread [client session-id thread-id]
  (call #(response-map (invoke (service client "sessions" "threads") "archive"
                               (builder "com.anthropic.models.beta.bedrock.sessions.threads.BedrockThreadArchiveParams"
                                        {:session-id (require-id! session-id :session-id) :thread-id (require-id! thread-id :thread-id)})))))
(defn list-thread-events [client session-id thread-id opts]
  (call #(page-items (invoke (service client "sessions" "threads" "events") "list"
                             (builder "com.anthropic.models.beta.bedrock.sessions.threads.events.BedrockEventListParams"
                                      (assoc opts :session-id (require-id! session-id :session-id) :thread-id (require-id! thread-id :thread-id)))))))
(defn stream-thread-events [client session-id thread-id opts on-event]
  (call #(consume (invoke (service client "sessions" "threads" "events") "streamStreaming"
                           (stream-params "com.anthropic.models.beta.bedrock.sessions.threads.events.BedrockEventStreamParams" session-id (require-id! thread-id :thread-id) opts)) on-event)))
(defn stream-thread-events-handle [client session-id thread-id opts on-event]
  (stream-control/start! #(invoke (service client "sessions" "threads" "events") "streamStreaming"
                                  (stream-params "com.anthropic.models.beta.bedrock.sessions.threads.events.BedrockEventStreamParams" session-id (require-id! thread-id :thread-id) opts))
                         on-event (assoc (or opts {}) :map-event stream-event->map)))
(defn stream-thread-events-queue [client session-id thread-id opts]
  (stream-thread-events-handle client session-id thread-id (assoc (or opts {}) :buffer-size (or (:buffer-size opts) 64)) nil))

(defn create-memory-store [client req]
  (call #(response-map (invoke (service client "memoryStores") "create"
                               (builder "com.anthropic.models.beta.bedrock.memorystores.BedrockMemoryStoreCreateParams" req)))))
(defn get-memory-store [client memory-store-id]
  (call #(response-map (invoke (service client "memoryStores") "retrieve"
                               (builder "com.anthropic.models.beta.bedrock.memorystores.BedrockMemoryStoreRetrieveParams" {:memory-store-id (require-id! memory-store-id :memory-store-id)})))))
(defn update-memory-store [client memory-store-id changes]
  (call #(response-map (invoke (service client "memoryStores") "update"
                               (builder "com.anthropic.models.beta.bedrock.memorystores.BedrockMemoryStoreUpdateParams" (assoc changes :memory-store-id (require-id! memory-store-id :memory-store-id)))))))
(defn list-memory-stores
  ([client] (list-memory-stores client {}))
  ([client opts] (call #(page-items (invoke (service client "memoryStores") "list" (builder "com.anthropic.models.beta.bedrock.memorystores.BedrockMemoryStoreListParams" opts))))))
(defn archive-memory-store [client memory-store-id]
  (call #(response-map (invoke (service client "memoryStores") "archive" (builder "com.anthropic.models.beta.bedrock.memorystores.BedrockMemoryStoreArchiveParams" {:memory-store-id (require-id! memory-store-id :memory-store-id)})))))
(defn delete-memory-store [client memory-store-id]
  (call #(response-map (invoke (service client "memoryStores") "delete" (builder "com.anthropic.models.beta.bedrock.memorystores.BedrockMemoryStoreDeleteParams" {:memory-store-id (require-id! memory-store-id :memory-store-id)})))))

(defn- memory-call [operation class-name client memory-store-id memory-id opts]
  (call #(response-map (invoke (service client "memoryStores" "memories") operation
                               (builder class-name (merge opts {:memory-store-id (require-id! memory-store-id :memory-store-id)} (when memory-id {:memory-id (require-id! memory-id :memory-id)})))))))
(defn create-memory [client memory-store-id req] (memory-call "create" "com.anthropic.models.beta.bedrock.memorystores.memories.BedrockMemoryCreateParams" client memory-store-id nil req))
(defn get-memory [client memory-store-id memory-id] (memory-call "retrieve" "com.anthropic.models.beta.bedrock.memorystores.memories.BedrockMemoryRetrieveParams" client memory-store-id (require-id! memory-id :memory-id) {}))
(defn update-memory [client memory-store-id memory-id changes] (memory-call "update" "com.anthropic.models.beta.bedrock.memorystores.memories.BedrockMemoryUpdateParams" client memory-store-id (require-id! memory-id :memory-id) changes))
(defn delete-memory [client memory-store-id memory-id opts] (memory-call "delete" "com.anthropic.models.beta.bedrock.memorystores.memories.BedrockMemoryDeleteParams" client memory-store-id (require-id! memory-id :memory-id) (or opts {})))
(defn list-memories [client memory-store-id opts]
  (call #(page-items (invoke (service client "memoryStores" "memories") "list" (builder "com.anthropic.models.beta.bedrock.memorystores.memories.BedrockMemoryListParams" (assoc (or opts {}) :memory-store-id (require-id! memory-store-id :memory-store-id)))))))
(defn list-memory-versions [client memory-store-id opts]
  (call #(page-items (invoke (service client "memoryStores" "memoryVersions") "list" (builder "com.anthropic.models.beta.bedrock.memorystores.memoryversions.BedrockMemoryVersionListParams" (assoc (or opts {}) :memory-store-id (require-id! memory-store-id :memory-store-id)))))))
(defn get-memory-version [client memory-store-id memory-version-id]
  (call #(response-map (invoke (service client "memoryStores" "memoryVersions") "retrieve" (builder "com.anthropic.models.beta.bedrock.memorystores.memoryversions.BedrockMemoryVersionRetrieveParams" {:memory-store-id (require-id! memory-store-id :memory-store-id) :memory-version-id (require-id! memory-version-id :memory-version-id)})))))
(defn redact-memory-version [client memory-store-id memory-version-id]
  (call #(response-map (invoke (service client "memoryStores" "memoryVersions") "redact" (builder "com.anthropic.models.beta.bedrock.memorystores.memoryversions.BedrockMemoryVersionRedactParams" {:memory-store-id (require-id! memory-store-id :memory-store-id) :memory-version-id (require-id! memory-version-id :memory-version-id)})))))

(defn- lazy-page [f] (pagination/->lazy-pager response-map (invoke (f) "autoPager")))
(defn list-memory-stores-lazy [client opts] (lazy-page #(invoke (service client "memoryStores") "list" (builder "com.anthropic.models.beta.bedrock.memorystores.BedrockMemoryStoreListParams" (or opts {})))))
(defn list-memories-lazy [client memory-store-id opts] (lazy-page #(invoke (service client "memoryStores" "memories") "list" (builder "com.anthropic.models.beta.bedrock.memorystores.memories.BedrockMemoryListParams" (assoc (or opts {}) :memory-store-id (require-id! memory-store-id :memory-store-id))))))
(defn list-memory-versions-lazy [client memory-store-id opts] (lazy-page #(invoke (service client "memoryStores" "memoryVersions") "list" (builder "com.anthropic.models.beta.bedrock.memorystores.memoryversions.BedrockMemoryVersionListParams" (assoc (or opts {}) :memory-store-id (require-id! memory-store-id :memory-store-id))))))
(defn list-agents-lazy [client opts] (lazy-page #(invoke (service client "agents") "list" (builder "com.anthropic.models.beta.bedrock.agents.BedrockAgentListParams" (or opts {})))))
(defn list-sessions-lazy [client opts] (lazy-page #(invoke (service client "sessions") "list" (builder "com.anthropic.models.beta.bedrock.sessions.BedrockSessionListParams" (or opts {})))))
(defn list-session-threads-lazy [client session-id opts] (lazy-page #(invoke (service client "sessions" "threads") "list" (builder "com.anthropic.models.beta.bedrock.sessions.threads.BedrockThreadListParams" (assoc (or opts {}) :session-id (require-id! session-id :session-id))))))
(defn list-thread-events-lazy [client session-id thread-id opts] (lazy-page #(invoke (service client "sessions" "threads" "events") "list" (builder "com.anthropic.models.beta.bedrock.sessions.threads.events.BedrockEventListParams" (assoc (or opts {}) :session-id (require-id! session-id :session-id) :thread-id (require-id! thread-id :thread-id))))))
(defn list-agent-versions-lazy [client agent-id opts] (lazy-page #(invoke (service client "agents" "versions") "list" (builder "com.anthropic.models.beta.bedrock.agents.versions.BedrockVersionListParams" (assoc (or opts {}) :agent-id (require-id! agent-id :agent-id))))))
(defn list-session-events-lazy [client session-id opts] (lazy-page #(invoke (service client "sessions" "events") "list" (builder "com.anthropic.models.beta.bedrock.sessions.events.BedrockEventListParams" (assoc (or opts {}) :session-id (require-id! session-id :session-id))))))
(def cancel-stream! stream-control/cancel-stream!)
(def close-stream! stream-control/close-stream!)
(def take-stream-event stream-control/take-stream-event)
(def await-stream stream-control/await-stream)
