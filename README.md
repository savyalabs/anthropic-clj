# anthropic-clj

[![Clojars Project](https://img.shields.io/clojars/v/net.clojars.savya/anthropic-clj.svg)](https://clojars.org/net.clojars.savya/anthropic-clj)
[![cljdoc](https://cljdoc.org/badge/net.clojars.savya/anthropic-clj)](https://cljdoc.org/d/net.clojars.savya/anthropic-clj)
[![test](https://github.com/savyalabs/anthropic-clj/actions/workflows/test.yml/badge.svg)](https://github.com/savyalabs/anthropic-clj/actions/workflows/test.yml)

A Clojure wrapper over the **official** Anthropic Java SDK
([`com.anthropic/anthropic-java`](https://github.com/anthropics/anthropic-sdk-java)).
Build a request as a Clojure map, get a Clojure map back.

> **Unofficial.** A community library, not affiliated with or endorsed by
> Anthropic. It wraps Anthropic's official Java SDK; it is not itself an official
> Anthropic SDK.

## Stack

<a href="https://clojure.org"><img src="https://img.shields.io/badge/Clojure-5881D8?style=flat&logo=clojure&logoColor=fff" alt="Clojure" /></a>
<a href="https://clojure.org/guides/deps_and_cli"><img src="https://img.shields.io/badge/deps.edn-5881D8?style=flat&logo=clojure&logoColor=fff" alt="deps.edn" /></a>
<a href="https://clojure.github.io/tools.build/"><img src="https://img.shields.io/badge/tools.build-5881D8?style=flat&logo=clojure&logoColor=fff" alt="tools.build" /></a>
<a href="https://docs.anthropic.com"><img src="https://img.shields.io/badge/Anthropic-D97757?style=flat&logo=anthropic&logoColor=fff" alt="Anthropic" /></a>
<a href="https://github.com/metosin/jsonista"><img src="https://img.shields.io/badge/jsonista-2D3748?style=flat&logo=clojure&logoColor=fff" alt="jsonista" /></a>

## Why

This library wraps Anthropic's official Java SDK instead of writing HTTP calls
by hand. It keeps idiomatic parity with that SDK: maps in, maps out, and
keywords for roles and block types. The library checks parity against the SDK
jar. It does not assert parity.

## Installation

tools.deps (`deps.edn`):

```clojure
net.clojars.savya/anthropic-clj {:mvn/version "2.0.0"}
```

Leiningen (`project.clj`):

```clojure
[net.clojars.savya/anthropic-clj "2.0.0"]
```

Supported Clojure versions: 1.10, 1.11, and 1.12.

Set `ANTHROPIC_API_KEY` in your environment, or pass client options:

- `:api-key`, `:auth-token`, `:base-url` - credentials and endpoint
- `:timeout-ms`, `:max-retries` - request behavior
- `:webhook-key` - key for `unwrap-webhook` signature verification
- `:log-level` - `:off`/`:info`/`:error`/`:debug`
- `:response-validation` - strict response-shape checking
- `:proxy` - a `java.net.Proxy`
- `:headers`, `:query-params` - defaults sent on every request
- `:configure` - receives the raw SDK builder last, for anything not wrapped
  here (interceptors, a custom `jsonMapper`, or a Bedrock/Vertex `backend`)

OpenTelemetry tracing is reachable through `:configure`, for example
`{:configure #(.openTelemetry % true)}` or `.openTelemetry` with an
`OpenTelemetryOptions` object; `.backend` is reachable the same way. The
`ClientOptions`-only `openTelemetryPlatform` and `openTelemetryProviderName`
settings are reachable with the SDK's `(.withOptions client consumer)` on a
built client. This library adds no OpenTelemetry dependency.

Tracks [`com.anthropic/anthropic-java` 3.27.0](https://github.com/anthropics/anthropic-sdk-java/releases/tag/v3.27.0) - see `CHANGELOG.md` for the bump history.

## Versioning

From 1.0.0, breaking changes - including removals forced by the upstream SDK - bump
the major version; new SDK surface bumps the minor version; and fixes bump the
patch version. The library version is independent of the SDK version.

### Upgrading to 1.0.0

Beta user-profile `:external-id`, `:external-user-onboarded-at`, and
`:trust-grants` were removed because anthropic-java 3.18.0 removed them. Use
`:programs`, `:external-user-details {:reference-id ... :onboarded-at ...}`, and
`:policy-attestations` as the applicable replacements. Policy attestations use
the `platform-efs-attestation-2026-11-05` beta; pass it through `:betas` on
beta user-profile requests.

### Bedrock managed agents (beta)

With the `:bedrock` alias enabled, create an AWS Bedrock client with
`anthropic.core/bedrock-client` and require `anthropic.beta.bedrock`. Its
managed-agent wrappers use the SDK's `client.beta().bedrock()` service tree.

## Usage

```clojure
(require '[anthropic.core :as anthropic])

(def client (anthropic/client))   ; reads ANTHROPIC_API_KEY

;; A single message. :model defaults to "claude-opus-4-8", :max-tokens to 1024.
(anthropic/create-message
  client
  {:model "claude-opus-4-8"
   :max-tokens 1024
   :system "You are concise."
   :messages [{:role :user :content "Name three primary colors."}]})
;; => {:id "msg_..." :model "claude-opus-4-8" :role :assistant
;;     :stop-reason :end-turn
;;     :content [{:type :text :text "Red, blue, yellow."}]
;;     :usage {:input-tokens 18 :output-tokens 9}}
```

`create-message` also accepts these optional controls:

- `:temperature`, `:top-p`, `:top-k`, `:stop-sequences` - sampling
- `:tool-choice` - `:auto`/`:any`/`:none` or `{:type :tool :name "x"}`
- `:thinking` - `{:type :enabled :budget-tokens N}`, `{:type :adaptive}`, or
  `{:type :disabled}`
- `:metadata` - `{:user-id "..."}`
- `:service-tier` - `:auto`/`:standard-only`
- `:container`, `:inference-geo`, `:user-profile-id`
- `:cache-control` - top-level prompt-cache breakpoint
- `:speed` - `:standard`/`:fast` (also on `count-tokens` and batch requests;
  responses report `:usage :speed`)

`create-message` and `count-tokens` accept a third `opts` map with `:timeout-ms`,
`:response-validation`, `:follow-redirects`, and `:include-response`. `:include-response` adds the raw
HTTP `:status`, `:request-id`, and headers. Request maps accept `:extra-headers`,
`:extra-query`, and `:extra-body`. Use these keys to send a parameter that this
wrapper does not know about yet.

anthropic-java 3.x models each message param as a user, assistant, or system
union. The Clojure `:messages` shape is unchanged: keep passing
`{:role :user|:assistant|:system :content ...}` maps.

For structured output, pass `:response-format`, `:output-type`, `:effort`, or a
combination. `:output-type` accepts a Java `Class` such as `String` and builds
the schema from that class. Responses
include newer `:usage` fields when present: cache creation/read tokens,
server-tool usage, service-tier, inference geo, cache creation details, and
output-token details.

### Images, PDFs, and prompt caching

Message content can be a vector of blocks. In addition to `:text`, `:tool-use`,
and `:tool-result`, you can send `:image`, `:document`, `:search-result`,
`:thinking`, `:redacted-thinking`, and `:container-upload` blocks. Blocks that
support prompt caching accept `:cache-control`.

```clojure
(anthropic/create-message
  client
  {:max-tokens 256
   :messages [{:role :user
               :content [{:type :image
                          :source {:type :base64 :media-type "image/png" :data "<base64>"}}
                         ;; or {:type :url :url "https://…/photo.jpg"}
                         {:type :document
                          :source {:type :url :url "https://…/paper.pdf"}
                          :title "Paper"}
                         {:type :search-result
                          :source "https://example.com/result"
                          :title "Result"
                          :citations true
                          :content [{:type :text :text "Relevant excerpt"}]}
                         {:type :text :text "Summarize the paper and the image."
                          :cache-control true}]}]})  ; :cache-control {:ttl :1h} for 1-hour
```

To send an assistant turn that contained thinking back to the API, use
`{:type :thinking :thinking "..." :signature "..."}` or
`{:type :redacted-thinking :data "..."}`. Container uploads use
`{:type :container-upload :file-id "file_..."}`.
Beta message responses also expose `:clear-at`, `:output-config`, and
`:input-transformations` when supplied by the SDK.

### Server-side tools

Enable Anthropic-hosted tools by `:type`. The library uses the latest version of
each tool. The model runs the tools server-side. The response content carries
`:server-tool-use` blocks and typed result blocks (`:web-search-result`,
`:code-execution-result`, …).

```clojure
(anthropic/create-message
  client
  {:max-tokens 1024
   :tools [{:type :web-search :max-uses 3
            :allowed-domains ["clojure.org"]        ; or :blocked-domains
            :user-location {:city "Paris" :country "FR"}
            :allowed-callers [:direct]}             ; some models need :direct
           {:type :web-fetch :max-content-tokens 4096
            :url-sources {:user-input {:type :all}
                          :client-tool-results {:type :only :tools [{:type :tool-reference :name "search"}]}}}
           {:type :code-execution}
           {:type :bash}
           {:type :text-editor :max-characters 2000}
           {:type :memory}
           {:type :tool-search :variant :bm25}   ; or :regex
           {:type :tool-search :variant :regex
            :defer-loading true :strict true
            :allowed-callers [:direct]}]
   :messages [{:role :user :content "Search the web for today's Clojure news."}]})
```

### Tool use

Declare tools as maps. The library parses the `tool_use` blocks for you. To
complete the loop, send the assistant turn back with a `:tool-result` block.

```clojure
(def weather-tool
  {:name "get_weather"
   :description "Get the current weather for a city"
   :input-schema {:type "object"
                  :properties {:city {:type "string"}}
                  :required ["city"]}})

(def ask {:role :user :content "What's the weather in Paris?"})
(def r1 (anthropic/create-message client {:tools [weather-tool] :messages [ask]}))
(def call (first (filter #(= :tool-use (:type %)) (:content r1))))

(anthropic/create-message
  client
  {:tools [weather-tool]
   :messages [ask
              {:role :assistant :content (:content r1)}
              {:role :user :content [{:type :tool-result
                                      :tool-use-id (:id call)
                                      :content "18°C and sunny"}]}]})
```

You can also let `run-tools` do the loop. Give each tool a `:fn`:

```clojure
(anthropic/run-tools
  client
  {:messages [ask]
   :tools [(assoc weather-tool :fn (fn [{:keys [city]}] (fetch-weather city)))]}
  {:max-iterations 5 :on-message println})
```

If a tool `:fn` throws, the loop does not stop. It sends the exception message
back as an `:is-error` tool result, so the model can recover. A `:fn` that
returns a string sends that string unchanged. Any other value is JSON-encoded.
The library removes `:fn` before every API call.

### Structured output

Pass `:response-format` (a JSON Schema map) to get a `:parsed` Clojure map back.
Object schemas must set `"additionalProperties": false`. The API requires this.
You can pass `:effort` (`:low`…`:max`) with either structured output option or on its own.

`:output-type` accepts either a Java `Class` or, alternatively, a Malli schema or
a registered clojure.spec keyword/form. A Java `Class` uses the SDK's class-based
structured-output path. A non-Class value uses schema conversion. Malli support
is optional; add the `:malli` alias, which supplies `metosin/malli` 0.20.1. The
wrapper uses Malli's JSON Schema transform and can validate the decoded value
when the third argument includes `{:response-validation true}`. Spec conversion
is intentionally scoped to registered `s/keys`, `s/and`, `s/or`, `s/nilable`, and
common scalar predicates. Unsupported spec forms raise an `:unsupported-schema`
error. `:response-format` remains a raw JSON Schema map.

```clojure
(anthropic/create-message
  client
  {:max-tokens 256
   :response-format {:type "object"
                     :properties {:capital {:type "string"}}
                     :required ["capital"]
                     :additionalProperties false}
   :messages [{:role :user :content "What is the capital of France?"}]})
;; => {... :content [{:type :text :text "{\"capital\":\"Paris\"}"}]
;;     :parsed {:capital "Paris"}}
```

### Counting tokens

`count-tokens` takes the same request map. It returns the input-token count and
does not send the message. It ignores `:max-tokens` and the sampling params.

```clojure
(anthropic/count-tokens
  client
  {:messages [{:role :user :content "How many tokens is this?"}]})
;; => {:input-tokens 13}
```

### Models

`:model` accepts a raw model-id string or a keyword alias from
`anthropic.core/models`, such as `:claude-opus-4-8`. An unknown keyword throws
`ex-info` with `{:anthropic/error :unknown-model}`.

```clojure
(anthropic/create-message client {:model :claude-opus-4-8 :max-tokens 64 :messages [{:role :user :content "Hello"}]})
```

```clojure
(anthropic/list-models client)
;; => [{:id "claude-opus-4-8" :display-name "Claude Opus 4.8"
;;      :created-at "2026-..." :max-tokens 64000} ...]

(anthropic/get-model client "claude-opus-4-8")
;; => {:id "claude-opus-4-8" :display-name "Claude Opus 4.8" ...}
```

### Files (beta)

```clojure
(def f (anthropic/upload-file client "paper.pdf"))   ; path/File/Path/InputStream/bytes
;; => {:id "file_..." :filename "paper.pdf" :mime-type "application/pdf"
;;     :size-bytes 12345 :created-at "2026-..."}

(anthropic/get-file client (:id f))
(anthropic/list-files client)
(anthropic/download-file client some-id)   ; bytes; only API-generated downloadable files
(anthropic/delete-file client (:id f))
```

### Message Batches

Submit many requests at the 50%-cost batch tier. Each request is
`{:custom-id "..." :params <same map as create-message>}`.

```clojure
(def batch
  (anthropic/create-batch
    client
    [{:custom-id "a" :params {:max-tokens 64 :messages [{:role :user :content "Hi"}]}}
     {:custom-id "b" :params {:max-tokens 64 :messages [{:role :user :content "Bye"}]}}]))
;; => {:id "msgbatch_..." :processing-status :in-progress
;;     :request-counts {:processing 2 :succeeded 0 ...} ...}

(anthropic/get-batch client (:id batch))     ; poll until :processing-status :ended
(anthropic/list-batches client)
(anthropic/cancel-batch client (:id batch))

;; Once ended, pull results (succeeded entries carry the parsed :message):
(anthropic/batch-results client (:id batch))
;; => [{:custom-id "a" :result {:type :succeeded :message {...}}} ...]

;; Streaming reduction for large result sets:
(anthropic/reduce-batch-results client (:id batch)
  (fn [acc result] (conj acc (:custom-id result)))
  [])
```

### Streaming

`stream-text` calls your callback with each text delta and returns the full text.

```clojure
(anthropic/stream-text
  client
  {:model "claude-opus-4-8" :max-tokens 256
   :messages [{:role :user :content "Write a haiku about parentheses."}]}
  #(print %))   ; prints each delta as it arrives
;; => returns the complete string when the stream ends
```

For thinking or tool-use streams, `stream` gives you every normalized event and
also returns the full text. Each event is a map keyed by `:type`:

- `:message-start`
- `:content-block-start` - `:index`, `:block`
- `:text-delta` / `:thinking-delta` / `:input-json-delta` / `:signature-delta` -
  `:index` plus the payload
- `:content-block-stop` - `:index`
- `:message-delta` - `:stop-reason`
- `:message-stop`

```clojure
(anthropic/stream
  client
  {:max-tokens 256 :messages [{:role :user :content "Think, then answer."}]}
  (fn [ev]
    (case (:type ev)
      :thinking-delta (print "[thinking]" (:thinking ev))
      :text-delta     (print (:text ev))
      nil)))
```

Use `stream-message` when you want the assembled result instead of raw events.
It sends the same events, but it returns the **fully reconstructed** response
map: all content blocks, tool `:input`, `:usage`, `:stop-reason`, and `:parsed`
when `:response-format` is set. This is the same shape that `create-message`
returns. `stream-message` also reassembles streamed tool calls, so you do not
collect `:input-json-delta` `:partial-json` per `:index` yourself.

```clojure
(anthropic/stream-message
  client
  {:max-tokens 256 :messages [{:role :user :content "What's the weather?"}]
   :tools [weather-tool]}
  (fn [ev] (when (= :text-delta (:type ev)) (print (:text ev)))))
;; => {:id ... :content [{:type :tool-use :input {...}} ...] :usage {...}}
```

For streams that must be consumed from another thread, `stream-handle` returns
a cancellable handle. Call `anthropic.core/cancel-stream!` (or
`close-stream!`) to stop consumption and close the HTTP response. For
consumer-paced processing, use `stream-queue` with a `:buffer-size`, then pull
normalized events with `take-stream-event`; the producer blocks when the queue
is full. The beta Messages and session APIs provide the corresponding
`stream-beta-message-handle`/`-queue` and `stream-session-events-handle`/
`-queue` functions. Always close or cancel a handle when abandoning it.

## Concurrency

This wrapper uses the SDK's blocking client. There is no async namespace. The
SDK async client returns `CompletableFuture`s, which are difficult to compose in
Clojure. For ordinary concurrency, use `future`/`deref`, `pmap`, or `pcalls`.

On JDK 21+, a virtual-thread executor supports high concurrency. A blocking call
parked on a virtual thread does not use an OS thread.

```clojure
(with-open [executor (java.util.concurrent.Executors/newVirtualThreadPerTaskExecutor)]
  (let [tasks (mapv (fn [prompt]
                      (.submit executor ^java.util.concurrent.Callable
                               #(anthropic/create-message client {:model :claude-opus-4-8 :max-tokens 64 :messages [{:role :user :content prompt}]})))
                    prompts)]
    (mapv #(.get %) tasks)))
```

Do not put a blocking call inside a core.async `go` block. It parks the fixed
dispatch pool. Use `thread` instead. On JDK < 21, use the SDK async client
through the `:configure` option if you need thousands of in-flight requests.

## What's covered

- Messages: `create-message`
- Content blocks: images, PDFs, documents, citations, thinking, caching
- Tools: custom and server-side tools, `run-tools`
- Counting: `count-tokens`
- Streaming: `stream-text`, `stream`, `stream-message`
- Models: `list-models`, `get-model`
- Message Batches: create, get, list, cancel, delete, results, reduce
- Files (beta): upload, get, list, download, delete
- Skills: create, get, list, delete (and skill versions)
- User profiles: `create-user-profile`, `get-user-profile`, `list-user-profiles`,
  `update-user-profile`, `delete-user-profile`, `create-user-profile-action-url`
- Organization administration: `anthropic.organization`
- Beta agents platform: `anthropic.beta`
- Beta Messages API: `anthropic.beta.messages`

Async clients, raw-response accessors, and per-call `RequestOptions` are
transport and accessor variants. You reach them through the `:configure` option
and through the `opts` and `:include-response` arguments. This library does not
duplicate them as functions. For anything it does not wrap, use the
[Java SDK](https://github.com/anthropics/anthropic-sdk-java).

### Beta Messages

`anthropic.beta.messages` supports fallback params, dynamic tool changes, MCP
tool-listing content blocks, and beta-only server tools. Tool additions accept
`:definition` alongside reference forms. `run-beta-tools` accepts `:on-turn`. The library calls
`:on-turn` with `(response params)` after each assistant turn. The params that
`:on-turn` returns control the next iteration.

The beta Messages create and token-count functions accept compaction config as
`{:compaction {:type :summarize :instructions "..."}}`. Compaction content
blocks use `{:type :compaction :content ... :encrypted-content ...
:signature ...}`. Responses expose `:thinking-mismatch-allowed` input
transformations with keyword reasons, and beta model maps include the
`:compaction` capability. Beta web-fetch tools accept the same `:url-sources`
map shown above, including `:all`, `:none`, `:only`, `:except`, and
`:tool-reference` variants.

Power users can use `beta-tool-runner-handle` for the SDK's blocking
`BetaToolRunner`; its handle provides lazy `:messages` and `:streaming`
sequences, `:set-next-params!`, and translated `:last-tool-response` access.

Message threads keep conversation state on the server. Pass
`:thread {:previous-message-id "msg_..."}` (or `{:type :create}`) to
`create-beta-message`, the streaming fns, or a batch request. The thread
helper does the bookkeeping for you:

```clojure
(require '[anthropic.beta.messages :as messages])

(def t (messages/create-beta-thread client {:model "claude-opus-5-5"
                                            :max-tokens 1024
                                            :messages [{:role :user :content "hi"}]}))
(messages/thread-send t)                      ; opens the thread
(messages/thread-send t "and then?")          ; sends only the new turn + previous_message_id
(messages/thread-send-streaming t "more" prn)  ; returns the text, like stream-beta-message
(messages/thread-append t {:role :user :content "queued"})
(messages/thread-update t {:max-tokens 2048})
(messages/thread-fork t)                      ; independent copy; replays history once
(messages/thread-messages t)                  ; local history as message maps
(messages/thread-last-message t)              ; latest reply map
(messages/thread-previous-message-id t)
(messages/thread-tool-runner t)               ; beta-tool-runner-handle bound to the thread
```

`create-beta-thread` also takes `:unsupported-request-behavior`
(`:error` or `:continue-unthreaded`).

## Errors

All failures throw `ex-info` keyed `:anthropic/error` in `ex-data`:

- Request-shaping errors (a bad tool spec or a missing key) throw before any
  network call. The error keyword describes the problem.
- API failures carry `{:anthropic/error :api-error :status <http status>
  :error-type <kw>}` where `:error-type` is one of `:bad-request`,
  `:unauthorized`, `:permission-denied`, `:not-found`,
  `:unprocessable-entity`, `:rate-limit`, `:internal-server`, or
  `:unexpected-status`. The library keeps the original SDK exception as
  `(ex-cause e)`. Typed API failures also carry `:error-details` as a
  kebab-case map with keyword enums.
- Network and IO failures carry `{:anthropic/error :io-error}`. The original
  exception is the cause.

Other SDK exceptions, such as `AnthropicInvalidDataException`, propagate
unchanged.

## Beta agents platform

`anthropic.beta` wraps the beta agents-platform APIs with the same
maps-in/maps-out shape and error contract as `anthropic.core`:

- skills (and skill versions)
- beta files (upload, metadata, listing, deletion, and download)
- memory stores (and memories)
- agents (including multiagent rosters)
- agent versions
- sessions (events, threads, and resources), with budgets and usage
- thread events
- deployments (and runs)
- environments and the self-hosted work queue (retrieve/update/list,
  ack/heartbeat/poll/stats/stop)
- vaults and vault credentials
- dreams
- tunnels and tunnel certificates
- memory versions
- organization compliance settings (`anthropic.organization/get-compliance-settings`,
  `anthropic.organization/update-compliance-settings`)
- organization workspaces, with beta data-residency geo values returned as
  keywords
- user profiles (including `:policy-attestations`, `:enforcement-status`,
  `:programs`, `:order-by`, and `:workspace-id`), `delete-user-profile`,
  `create-user-profile-action-url`, and eligibility-list list/retrieve/download
- webhook payload parsing (including verified header-based unwrapping)

```clojure
(require '[anthropic.beta :as beta])

(def agent (beta/create-agent
            client
            {:name "helper"
             :model "claude-opus-4-8"
             :effort :high
             :system "be helpful"
             :skills [{:type :anthropic :skill-id "skill_123" :version "2"}]}))

(def session (beta/create-session
              client
              {:agent (:id agent) :title "run 1"
               :initial-events [{:type :user-message :content "hello"}]}))
(beta/send-session-events client (:id session)
                          [{:type :user-message :content "hello"}])
(beta/unwrap-webhook client payload) ;; parse a webhook payload string
(beta/stream-session-events client (:id session) {}
                            (fn [ev] (println (:type ev))))
```

Agent create and update requests retain the coordinator roster form and also
support `:multiagent-20261001`:

```clojure
{:multiagent {:type :multiagent-20261001
              :advisor {:enabled true :model "claude-opus-5-5"}
              :subagents {:enabled true
                          :predefined-agents ["agent_123" :self
                                              {:id "agent_456" :version 2}]
                          :inline-agents {:enabled true}}
              :workflows {:enabled true
                          :predefined-agents ["agent_123"]
                          :inline-agents {:enabled false}}}}
```

Agent create and update requests accept `:execution-identity`, either
`{:type :aws-role :role-arn "arn:aws:iam::..."}` or `{:type :service-account}`.
Agent, session agent, and thread agent maps return it as `:execution-identity`.

`list-session-threads` accepts an optional options map with `:statuses`, such
as `{:statuses [:idle :running]}`.

Webhook parsing covers agent, deployment, session, environment, memory-store,
vault, and user-profile enforcement-action events (the latter carry
`:enforcement-action-id`). `stream-session-events` and `stream-thread-events` open SSE streams over
the blocking client. They give you event maps keyed by `:type`, such as
`:agent-message` and `:session-status-running`, like `stream` in
`anthropic.core`.

Beta endpoints may still change.

## Organization administration

`anthropic.organization` wraps the Admin API. GA operations use the stable
client; beta-only operations use the beta client. Nested request maps (Slack
identifiers, settings, workspace selectors, `type`-tagged unions) are built
into the SDK's request objects; responses come back as kebab-case maps with
keyword enums.

- Workspace rate limits: `list-workspace-rate-limits`,
  `update-workspace-rate-limit` (`{:limits [{:type :requests-per-minute :value 100}]}`),
  and the beta twin `update-beta-workspace-rate-limit`
- Workspaces: `list-workspaces` accepts `:ids` and `:user-profile-ids` filters
- Spend limits: `list-spend-limits` takes `:workspace-id` and `:scope-type`
  (including `:usage-tier`); spend-limit maps report usage-tier scopes
- Stable spend-limit administration: `list-effective-spend-limits` and
  `list-`/`get-`/`approve-`/`deny-spend-limit-increase-request(s)`
- Stable plugins: `create-stable-plugin`, `get-stable-plugin`,
  `update-stable-plugin`, `list-stable-plugins`, `delete-stable-plugin`,
  `create-stable-plugin-version`, `get-stable-plugin-version`,
  `list-stable-plugin-versions`, `download-stable-plugin-version`,
  `list-stable-plugin-shares`, `update-stable-plugin-installation-setting`,
  `list-stable-plugin-installation-settings`, and
  `remove-stable-plugin-installation-setting`
- Stable plugin marketplaces: `get-stable-plugin-marketplace`,
  `update-stable-plugin-marketplace`, `list-stable-plugin-marketplaces`,
  `validate-stable-plugin-marketplace-archive`, and
  `validate-stable-plugin-marketplace-repository`
- API keys: `set-plugin-installation-setting` remains as a deprecated beta
  compatibility alias for `update-plugin-installation-setting`
- RBAC: group create/retrieve/update/list/delete plus
  `add-`/`list-`/`remove-rbac-group-member(s)` and
  `list-rbac-role-permissions`
- Analytics: stable summary, user, connector, plugin, skill, artifact, and
  Chat-project listings; beta project listings with `list-analytics-projects`;
  `list-analytics-usage` and `list-analytics-cost` (require
  `:starting-at`; take `:time-bucket-width`, `:group-by`, actor and id filters,
  `:claude-project-ids`, `:tags {:claude-project {"key" ["value"]}}`,
  `:order`, `:order-by`; `:group-by` accepts `:claude-project-id`), plus the
  summary, user, and report listings
- Claude.ai project tags: `get-`/`update-project-tags`,
  `list-`/`get-project-tag-keys`, and
  `list-`/`create-project-tag-values`
- Academy: `list-academy-enrollments` and `list-beta-academy-enrollments`
- Claude Tag: `create-`/`list-`/`get-`/`update-claude-tag-bundle(s)`,
  `create-`/`get-`/`list-`/`update-`/`delete-claude-tag-bundle-credential(s)`,
  `create-`/`get-`/`list-`/`update-`/`delete-claude-tag-bundle-domain(s)`,
  `get-`/`update-claude-tag-bundle-repositories` and
  `get-`/`update-claude-tag-bundle-plugins`,
  `create-`/`get-`/`list-`/`delete-claude-tag-bundle-target(s)`,
  `create-`/`get-`/`list-`/`update-`/`delete-claude-tag-slack-channel(s)`,
  `list-`/`get-`/`update-claude-tag-slack-workspace(s)`
- Connectors: `list-`/`get-connector(s)`, `list-connector-rbac-roles`,
  `list-`/`get-`/`approve-`/`deny-connector-request(s)`,
  `list-connector-request-requesters`, and
  `list-`/`get-`/`set-`/`delete-connector-request-block(s)`
- IP allowlist: `get-ip-allowlist` and `update-ip-allowlist`
- Claude Code managed settings: `get-`/`update-claude-code-managed-settings-configuration`,
  `get-`/`update-claude-code-rbac-group-default-managed-settings`, and
  `list-`/`get-`/`set-`/`delete-claude-code-rbac-group-managed-settings`
- Compliance review: `list-`/`get-`/`respond-to-compliance-review-case(s)`,
  `get-compliance-review-item`, and `list-compliance-review-notices`
- External storage: `create-`/`get-`/`update-`/`list-`/`delete-`/`activate-external-storage`
- Google managed data controls: project and user-profile `get-`/`update-` wrappers
- Beta telemetry destinations: `create-`/`get-`/`list-`/`update-`/`delete-telemetry-destination(s)`,
  `test-telemetry-destination`, and `add-`/`list-`/`remove-telemetry-destination-workspace(s)`
- Stable telemetry destinations: `create-`/`get-`/`list-`/`update-`/`delete-stable-telemetry-destination(s)`,
  `test-stable-telemetry-destination`, and
  `add-`/`list-`/`remove-stable-telemetry-destination-workspace(s)`
- Webhook endpoints: `create-`/`get-`/`list-`/`update-`/`delete-webhook-endpoint(s)` and
  `regenerate-webhook-signing-secret`

```clojure
(require '[anthropic.organization :as org])

(org/create-claude-tag-slack-channel
 client {:slack {:channel-id "C123" :workspace-id "T456"}
         :settings {:enabled true :guest-policy {:type :restrict}}})

(org/create-telemetry-destination
 client {:endpoint-url "https://otel.example.com/v1/traces"
         :workspaces {:type :include :workspace-ids ["wrkspc_1"]}
         :headers {"Authorization" "Bearer ..."}})

(org/list-analytics-usage client {:starting-at "2026-10-01T00:00:00Z"
                                  :time-bucket-width :day
                                  :claude-project-ids ["proj_123"]
                                  :tags {:claude-project {"environment" ["production"]}}
                                  :group-by [:model :claude-project-id]})
```

## Bedrock and Vertex

The SDK ships separate backend artifacts,
[`com.anthropic/anthropic-java-bedrock` and
`com.anthropic/anthropic-java-vertex`](https://github.com/anthropics/anthropic-sdk-java#amazon-bedrock-and-google-vertex-ai),
for Amazon Bedrock and Google Vertex AI. The `client` function here builds the
direct-API client. Its `:configure` option can set a `.backend(...)` on the SDK
builder. Every function takes the client as its first argument. An
`AnthropicClient` built from either backend artifact therefore works with all of
them.

## Tests

The unit tests cover the request and response translation. They use no network:

```
clojure -M:test
```

The `:integration` suite calls the live API, and the calls are billed. It needs
`ANTHROPIC_API_KEY`. Run it explicitly:

```
ANTHROPIC_API_KEY=sk-... clojure -M:test --focus-meta :integration
```

## License

Copyright © 2026 Savyasachi

Distributed under the [Eclipse Public License 2.0](https://www.eclipse.org/legal/epl-2.0/).
The wrapped `com.anthropic/anthropic-java` SDK is MIT-licensed and remains the
property of Anthropic.
