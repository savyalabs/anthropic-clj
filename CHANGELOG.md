# Change Log

All notable changes to this project are documented here. This change log follows
the conventions of [keepachangelog.com](http://keepachangelog.com/).

## [Unreleased]

## [2.0.1] - 2026-12-29

### Changed

- Bump jsonista to 1.1.1.

## [2.0.0] - 2026-12-23

### Removed

- Remove stable and beta API-key deletion functions because Anthropic removed
  the endpoint. Delete API keys in the Console.

### Added

- Add Academy enrollment listings and beta Claude Tag bundle, credential, and
  domain operations.
- Support beta message resumption, server timeout, thinking display titles,
  stop-details unions, and incomplete content blocks.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.27.0**.
- Return resource-named identifiers alongside deprecated `:id` delete fields.

## [1.7.1] - 2026-12-21

### Changed

- Bump jsonista to 1.1.0.

## [1.7.0] - 2026-12-18

### Added

- Support text and base64 image content in beta MCP tool-result blocks.
- Add beta workspace wrappers, including inference data privacy storage controls.
- Return connector file upload and download counts from organization analytics.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.25.0**.
- Return Claude Tag delete response IDs added by the SDK.
- Surface schema compilation rate-limit details as keyworded Clojure data.

## [1.6.0] - 2026-12-16

### Added

- Return organization media URL and MCP server disabled typed error details as
  keyworded Clojure maps.
- Return Claude Apps tagged request counts in stable and beta organization user
  activity analytics.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.24.0**.

## [1.5.0] - 2026-12-16

### Added

- Wrap stable organization telemetry destination create, retrieve, update,
  list, delete, test, and workspace add, list, and remove operations.
- Return new Bedrock managed-agent IAM and root-user actor fields, plus
  organization plugin IDs and qualified plugin names in analytics activity.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.23.0**.
- Preserve beta telemetry-delete `:id` from the SDK's replacement
  `:telemetry-destination-id` field.
- Telemetry destination `:delivery-health` now contains only `:traces`; the
  SDK no longer provides its former top-level error and success fields.

## [1.4.0] - 2026-12-14

### Added

- Wrap stable organization plugin, plugin-version, plugin-share,
  plugin-installation-setting, and plugin-marketplace operations.
- Add stable and beta organization API-key deletion wrappers.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.22.0**.
- Preserve beta plugin delete response maps after the SDK added `:plugin-id`.
- Beta plugin content-scan `:reason` is now a keyword: anthropic-java 3.22.0
  made it an enum.

### Deprecated

- `set-plugin-installation-setting` is retained as a compatibility wrapper for
  `update-plugin-installation-setting`.

## [1.3.0] - 2026-12-11

### Added

- Return automatic spend-limit increase approvals and auto-raise details from
  stable and beta spend-limit results.
- Surface `mcp_server_name_invalid` as `:mcp-server-name-invalid` through
  `:error-details`.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.21.0**.

## [1.2.0] - 2026-12-10

### Added

- Wrap beta Claude.ai project tag retrieval and updates, project tag-key
  listings and retrieval, and project tag-value listings and creation.
- Support Claude.ai project and project-tag filters and groupings in beta usage
  and cost analytics.
- Return telemetry destination `:delivery-health :traces` data.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.20.0**.

## [1.1.0] - 2026-12-09

### Added

- Wrap beta organization connector, connector-request, connector-request-block,
  IP allowlist, and Claude Tag bundle repository and plugin operations.
- Support tool-result `:status`, the `:wait` `20261101` server tool, and
  Managed Agents async-tools create and deployment update inputs.
- Managed Agents custom tools accept and return `:permission-policy`.
- Compliance review cases support the `refusal` action, returned as a keyword.
- New refusal category (cryptanalysis), error codes and session error types
  reach callers as keywords through the existing response and
  `:error-details` paths.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.19.0**.
- Session update does not take `:async-tools`: anthropic-java 3.19.0 does not
  expose it there.

## [1.0.0] - 2026-12-07

First stable release. Breaking changes - including removals required by the
upstream SDK - bump the major version; new SDK surface bumps the minor version;
and fixes bump the patch version. The library version is independent of the SDK
version.

### BREAKING

- Remove beta user-profile `:external-id`, `:external-user-onboarded-at`, and
  `:trust-grants`, which anthropic-java removed. Use `:programs`,
  `:external-user-details {:reference-id ... :onboarded-at ...}`, and
  `:policy-attestations` as applicable.

### Added

- Beta user profiles support `:policy-attestations`, `:enforcement-status`,
  `:programs`, and enforcement actions; add eligibility-list list, retrieve,
  and download wrappers.
- `list-workspaces` accepts `:user-profile-ids`; analytics skill activity maps
  include `:plugin-id`; new typed error details flow through `:error-details`.

### Changed

- Track `anthropic-java` and the Bedrock/Vertex artifacts at **3.18.0**.

## [0.55.0] - 2026-12-04

### Added

- Wrap beta organization project analytics listings.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.17.0**.

## [0.54.0] - 2026-12-02

### Added

- Wrap beta Bedrock managed agents, sessions, events, threads, memory stores,
  memories, and memory versions.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.16.0**.

## [0.53.0] - 2026-11-25

### Added

- Wrap beta compliance review, external storage, and Google managed data-control
  administration APIs.
- Beta webhook mapping supports `:external-storage-failed` and
  `:external-storage-recovered` events.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.14.0**.

## [0.52.0] - 2026-11-22

### Added

- Wrap beta Claude Code managed settings: configuration, RBAC-group defaults,
  and per-RBAC-group list/retrieve/set/delete operations.
- New typed API error details, including image-dimensions-too-large, surface
  through `:error-details`.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.12.0**.

## [0.51.0] - 2026-11-18

### Added

- Beta Messages, token counting, message batches, and message threads accept
  `:billing-policy {:bill-to :self|:user-profile}`.
- Beta webhook mapping supports `:external-key-failed` and
  `:external-key-recovered` events.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.10.0**. New
  typed user-profile billing and linked-organization spend-limit errors surface
  through `:error-details`.

## [0.50.0] - 2026-11-16

### Added

- `update-claude-tag-bundle` updates Claude Tag bundle instructions and betas
  (beta); bundle responses include `:instructions`.
- RBAC role responses include `:source` with a keyword `:type` of `:built-in`
  or `:custom`.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.9.0**. New
  typed parent-organization, RBAC-role, and Claude Tag bundle errors surface
  through `:error-details`.

## [0.49.0] - 2026-11-11

### Added

- Claude Tag settings accept and return `:reply-mode`
  (`{:type :always-awake|:automatic|:mention-only|:thread}`) (beta).
- Analytics activity results carry the new Claude Tag metrics
  (`:claude-tag-metrics`, `:claude-tag-*-active-user-count`).

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.8.0**.

## [0.48.0] - 2026-11-10

### Added

- Model aliases `:claude-fable-5-2`, `:claude-mythos-5-2`, and `:claude-opus-5-5`.
- `unwrap-webhook` maps the `user_profile.program_status_updated` event, and
  webhook endpoints accept it in `:enabled-events` (beta).
- `list-analytics-usage` and `list-analytics-cost` document the new
  `:organization-ids` filter and `:organization-id` group-by (beta).

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.7.0**. The new
  sandbox-egress-restricted error surfaces through `:error-details`; the beta
  billing-frozen error details were removed upstream.

## [0.47.0] - 2026-11-05

### Added

- `sign-out-org-user`: sign an organization user out of every session (beta).

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.6.0**. Its new typed
  errors (sign-out, ramp limit, external key validation) surface through `:error-details`.

## [0.46.0] - 2026-11-04

### Added

- Surface typed API error details as kebab-case `:error-details` maps.
- Support the `:ids` filter when listing organization workspaces.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.5.0**.

## [0.45.0] - 2026-11-03

### Added

- Wrap stable organization analytics activity listings, RBAC group members and
  role permissions, effective spend limits, and spend-limit increase requests.
- Surface Managed Agents tool-use-limit and compaction-limit session errors,
  including their retry status.

### Changed

- Bump `anthropic-java` to **3.4.0**. Organization analytics and RBAC wrappers
  now use the stable services that replace their beta counterparts.

## [0.44.0] - 2026-10-25

### Added

- Wrap the GA user profiles service in `anthropic.core`: `create-user-profile`,
  `get-user-profile`, `list-user-profiles` (with `:enforcement-status`),
  `update-user-profile`, `delete-user-profile`, and
  `create-user-profile-action-url`. Profile maps include `:enforcement-status`,
  `:enforcement-actions`, and `:programs`. No beta header is sent.
- Add beta `delete-user-profile` and `create-user-profile-action-url` to
  `anthropic.beta`.
- Wrap Claude Tag administration in `anthropic.organization`: bundles, bundle
  targets, Slack channels, and Slack workspaces.
- Wrap telemetry destinations (including `test-telemetry-destination` and
  destination workspaces) and organization webhook endpoints (including
  `regenerate-webhook-signing-secret`).
- Add `list-analytics-usage` and `list-analytics-cost`.
- Add `update-workspace-rate-limit` and the beta twin
  `update-beta-workspace-rate-limit`.
- Add message threads: `:thread` on beta create, streaming, and batch requests,
  plus the `create-beta-thread` helper with `thread-send`,
  `thread-send-streaming`, `thread-append`, `thread-update`, `thread-fork`,
  `thread-messages`, `thread-last-message`, `thread-previous-message-id`, and
  `thread-tool-runner`.
- Accept and return Managed Agents `:execution-identity` (AWS role or service
  account) on agents, session agents, inline agents, and thread agents.
- Accept `:speed` on stable `create-message`, `count-tokens`, and batch
  requests; usage maps report `:speed`.
- Accept `:follow-redirects` in per-request opts.
- `list-spend-limits` accepts `:workspace-id` and the `:usage-tier` scope type.
- Beta Organization request maps accept nested maps and `type`-tagged unions
  where the SDK expects a request object.
- Beta model capabilities include `:between-tools` thinking support.

### Fixed

- `list-workspace-rate-limits` threw `ClassCastException` on any rate limit
  with a group, and on limits with a `source`. Both convert again.
- `unwrap-webhook` threw `ClassCastException` on every event except the
  dedicated session, deployment, environment, and memory-store variants. Generic
  events and user-profile enforcement-action events convert again.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **3.3.0**. The SDK
  now models message params as user/assistant/system unions; the Clojure
  `:messages` shape is unchanged.
- With anthropic-java 3.x, requests use API version `2026-10-21`, send `:api-key`
  as `Authorization: Bearer <key>` instead of `x-api-key`, and beta routes no
  longer carry `?beta=true`. Proxies or gateways that match on the old header or
  query need updating.

## [0.43.0] - 2026-10-09

### Added

- Support the Managed Agents `:multiagent-20261001` agent form, workflow-run
  session events, workflow-run thread IDs, inline thread agents, and thread
  status filtering.
- Surface Chat/Cowork unified analytics fields returned by the SDK.

### Fixed

- `list-session-events` threw `ClassCastException` on events whose extra
  fields are read from the event JSON (agent messages, tool use and results,
  thread messages, session status and span events). They convert again.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.71.0**.

## [0.42.0] - 2026-10-07

### Added

- Add the `:claude-haiku-5-5` model alias.
- Expose stable and beta model lifecycle metadata, model lines, lifecycle filtering,
  server-tool capabilities, and disabled thinking support.
- Support `:include-default` when listing workspaces and RBAC role display names.
- Support spend-limit betas and Managed Agents web-fetch URL-source filters.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.70.0**, covering
  2.69.0 and 2.70.0.

## [0.41.0] - 2026-10-03

### Added

- Add `list-spend-limits` for beta Organization spend-limit administration.
- Return the required spend-limit `:is-enabled` field.
- Support the `:spend-limit-reads-2026-09-26` beta.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.68.0**.
- The SDK deprecates Claude Sonnet 4.5 model constants; wrapper aliases are unchanged.

## [0.40.0] - 2026-09-30

### Added

- Wrap beta Organization administration analytics, spend limits, RBAC, plugins,
  plugin marketplaces, and plugin installation settings.
- Require memory-store `:description` and `:metadata`, matching the SDK.
- Normalize Managed Agents idle refusal stop details and repository session
  errors as idiomatic Clojure maps.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.67.0**.
- Move organization retrieval, compliance settings, users, external keys,
  invites, rate limits, service accounts, workspaces, and federation issuers
  to the SDK's GA service path. API keys and federation rules stay beta because
  their GA models omit response fields retained by this wrapper.
- Beta-only administration functions include `list-analytics-*`,
  `get-spend-limit`, `delete-spend-limit`, `set-spend-limit`, `*-rbac-group`,
  `get-rbac-role`, `list-rbac-roles`, `*-plugin`, and `*-plugin-marketplace`.

## [0.39.0] - 2026-09-28

### Added

- Support `:between-tools` thinking configuration for stable and beta messages,
  stable message diagnostics, inherited workspace-rate-limit filtering and rate
  sources, typed Managed Agents event-list filters, and the
  `:claude-sonnet-5-5` model alias.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.66.0**.

## [0.38.0] - 2026-09-22

### Added

- Support beta MCP tool-listing content blocks and definition-shaped dynamic
  tool additions.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.65.0**.

### Audit

- The SDK response-closing and Bedrock-stream-close transport fix is internal;
  the wrapper has no corresponding transport layer.

## [0.37.0] - 2026-09-18

### Added

- Added compaction signaling for `run-beta-tools` handlers.
- Added coverage for organization rate-limit group conversion.

### Changed

- Updated anthropic-java to 2.64.0

## [0.36.0] - 2026-09-16

### Added

- Support `:pause-after-compaction` and `:trigger` parameters on the
  `:compact-20260112` context management edit type for granular message
  compaction control.
- Support beta message compaction config in create and token-count requests,
  signed compaction content blocks, `:thinking-mismatch-allowed` input
  transformations, and beta model compaction capabilities.
- Support `:workspace-id` parameter in user-profile functions: `create-user-profile`,
  `get-user-profile`, `list-user-profiles`, `update-user-profile`, and
  `create-enrollment-url`.
- Support `:url-sources` on stable and beta web-fetch tools, including `:all`,
  `:none`, `:only`, `:except`, and `:tool-reference` union variants.
- Return beta workspace data-residency geo enums as Clojure keywords.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.63.0**.

## [0.35.0] - 2026-09-10

### Added

- Support `:auto` tool permission policies for all Managed Agents tool and
  toolset permission-policy unions, in request builders and response maps.
- Support all seven optional Managed Agents user-profile
  `:external-user-details` fields for create, update, and response mapping.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.62.0**.
- Make Managed Agents GitHub repository `:authorization-token` optional while
  keeping `:url` required.

### Audit

- The new web-fetch `content_too_large` error code is covered by the existing
  generic server-content-block conversion.
- The `user-profiles-2026-09-04` beta flag is already accepted as a raw string
  by the shared beta-name conversion.
- Upstream streaming performance changes are internal to the SDK and require
  no wrapper changes.

## [0.34.0] - 2026-09-04

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.61.0**.
- Adapt compliance settings to the SDK's renamed request-side
  `BetaComplianceSettingsStateParam` and response-side
  `BetaComplianceSettingsState` classes. The wrapper public API is unchanged.

## [0.33.0] - 2026-09-01

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.60.0**.
- Add compliance settings, user-profile onboarding timestamps and ordering,
  message clear/output configuration, thinking block bindings, dropped input
  transformations, and the `claude-fable-5-1` / `claude-mythos-5-1` model aliases.
- BREAKING: remove the obsolete user-profile `:relationship` option and response
  field; use `:access-type` instead.
- BREAKING: remove `:allowed-callers` from browser and computer toolsets. It
  remains supported for tool-search toolsets.

## [0.32.0] - 2026-08-30

### Changed

- **Explicitly empty `:allowed-domains` now fails for web-search and web-fetch
  tools.** If a caller intentionally supplies an empty collection, it must now
  provide at least one allowed domain; omit the key to retain the existing
  allow-all behavior. This applies to stable, beta, and dated/versioned tool
  variants. `:blocked-domains` is unchanged.

### Fixed

- `list-batches-lazy` now lists batches successfully through the stable batch
  service, matching `list-batches`.
- Errors encountered while realizing later pages of a lazy batch listing now
  use the documented `ex-info` shape with `:anthropic/error`.
- Environment networking responses now preserve explicit `false` values for
  `:allow-mcp-servers` and `:allow-package-managers`, so security restrictions
  round-trip correctly.

## [0.31.0] - 2026-08-27

### Added

- Complete beta Files endpoint wrappers (`upload-file`, `get-file`,
  `list-files`, `delete-file`, and `download-file`) with lazy list support.
- Complete GA Skills endpoint wrappers, including lazy skill and skill-version
  list support.

### Changed

- Bump `anthropic-java` and the Bedrock/Vertex artifacts to **2.59.0**.
- Route beta Skills and skill-version operations through the SDK's beta
  services and GA-shaped beta models (`display-name`, `latest-version-id`,
  typed sources, and ISO date-time fields).
- Use `parseUnverified` for unsigned webhook parsing and require headers for
  verified `unwrap-webhook` calls.
- Rely on the SDK auto-pagers for its corrected `has_more=false` termination
  and backward `:before-id` traversal semantics.

### Fixed

- Remove the obsolete one-argument beta webhook `unwrap` call that was removed
  in SDK 2.59.0.

### Audit

- SDK auto-pagers now provide the corrected `has_more=false` termination and
  backward `before_id` traversal; the wrapper's lazy pager delegates to them.
- The Bedrock SigV4 request-body fix is internal to the optional SDK backend;
  no wrapper signing code required changes.

## [0.30.0] - 2026-08-26

### Added

- Wrap the beta **Organization administration** API added in anthropic-java
  2.58.0: a new `anthropic.organization` namespace with idiomatic functions for
  the organization, users, API keys, external keys, invites, rate limits,
  service accounts, workspaces, workspace members / rate-limits / service
  accounts, and identity federation (issuers, rules, and rule workspaces).
- Structured output accepts optional Malli schemas and scoped clojure.spec
  schemas. Decoded responses can be validated with `:response-validation true`.
- Lazy pagination: `*-lazy` sibling variants of the list functions return a
  lazy sequence over the SDK auto-pager instead of eagerly realizing every page.
- A Clojure-native beta tool-runner handle (`beta-tool-runner-handle`) exposing
  the SDK `BetaToolRunner`'s lazy/streaming iteration, next-turn parameter
  mutation, and last-tool-response access, alongside the existing
  `run-beta-tools` loop.
- Cancellation and bounded-queue backpressure for the existing blocking stable
  and beta SSE streams.
- Local HTTP contract tests covering stable/beta message creation, pagination,
  an error-response shape, and streaming, with no live network access.
- A runnable `examples/` REPL cookbook.

### Changed

- Bump `com.anthropic/anthropic-java` (and the Bedrock and Vertex artifacts) to
  2.58.0.

### Fixed

- Restore a green `clj-kondo` gate: scope an `:unresolved-symbol` ignore to the
  generated browser/computer tool-config tables (their method-name column is
  data consumed by a macro, not a var) and drop five unused imports.

## [0.29.0] - 2026-08-19

### Changed

- Bump `anthropic-java` to **2.57.0** (core + bedrock + vertex).
- **Managed-agents agent toolset tool config is now a typed union.** 2.57.0
  restructured the flat `{name, enabled, permission-policy}` config into one of
  eight per-tool configs (`bash`, `edit`, `read`, `write`, `glob`, `grep`,
  `web-fetch`, `web-search`), adding web-search/web-fetch domain filtering and a
  user-location.

### Added

- **Agent toolset build path now wires `:configs` and `:default-config`.** The
  `:agent-toolset-20260401` tool accepts a `:configs` vector of per-tool config
  maps (`{:tool :bash|:edit|:read|:write|:glob|:grep|:web-fetch|:web-search
  :enabled bool :permission-policy {:type :always-allow|:always-ask}}`), with
  `:allowed-domains`/`:blocked-domains`/`:user-location` on the two web tools,
  and a `:default-config` map. Previously any configs passed were silently
  dropped. Applies to both agent create and update.

### Breaking

- Agent tool-config read shape: `agent->map` `:tools` entries for an agent
  toolset now emit `:tool` (the per-tool keyword) instead of `:name`, and
  web-search/web-fetch entries gain `:allowed-domains`, `:blocked-domains`, and
  `:user-location` when present.

## [0.28.0] - 2026-08-19

### Changed

- **Files API is now GA.** `upload-file`, `get-file`, `list-files`,
  `delete-file`, and `download-file` call the stable `client.files()` endpoint
  instead of the beta one.
- **Skills API is now GA.** The skill and skill-version functions call the
  stable `client.skills()` endpoint. `download-skill-version` remains on the
  beta endpoint because the GA version service does not expose a download
  operation yet.

### Breaking

- File map: `:scope` is gone (not present on the GA model) and `:expires-at` is
  added. `list-files` options changed from `:scope-id`/`:after-id`/`:before-id`/
  `:betas` to the GA pagination `:ids`/`:page` (with `:limit`).
- `create-skill`: `:display-title` is now `:display-name` (the old key still
  works as an alias). Skill map: `:display-title` -> `:display-name`,
  `:latest-version` -> `:latest-version-id`, and `:source` is now `{:type ...}`.
- Skill-version map drops `:version`, `:directory`, and `:type` (absent on the
  GA model). The `delete-skill` and `delete-skill-version` maps drop `:type`.
  Skill/version list options drop `:betas`.

## [0.27.0] - 2026-08-19

### Added

- Browser and computer toolsets on the beta Messages API, as the
  `:browser-toolset` and `:computer-toolset` server tools. Each accepts
  `:allowed-callers`, `:cache-control`, and a per-action `:configs` map (every
  action a `{:enabled ... :defer-loading ...}` map): 31 browser actions and 17
  computer actions. Wired into both `create-message`/`stream` and
  `count-tokens`.
- File-based image and document sources: `{:type :file :file-id "..."}` as an
  image or document block source, on both the stable and beta Messages APIs.
- Image `:transformations` (`{:oversized-image :downsize}` or `:error`) on
  stable and beta image blocks.
- Map-form message container input carrying skills:
  `{:container {:id "..." :skills [{:skill-id "..." :type :custom :version "..."}]}}`,
  on both stable and beta. The plain-string container form is unchanged.

### Changed

- Bump `com.anthropic/anthropic-java` (core, Bedrock, Vertex) to 2.56.0 and
  adapt to the Files/Skills GA promotion: beta `DeletedFile`/`FileMetadata`
  became `BetaDeletedFile`/`BetaFileMetadata`, and the message `container`
  request param is now a `MessageCreateParamsContainer` union.
- The response container map now surfaces `:skills`
  (`{:skill-id ... :type ... :version ...}`).

## [0.26.0] - 2026-08-19

### Changed

- Bump `com.anthropic/anthropic-java` (and the Bedrock and Vertex modules) to
  2.55.0.

### Added

- User-profile `:access-type` (`:application` or `:passthrough`) on
  `create-user-profile` and `update-user-profile`, and in the returned profile
  map.
- Memory-version `:created-by` in the memory-version map, covering all actor
  variants: `:api`, `:user`, `:service-account`, and `:session`.

### Removed

- The `:mid-conversation-system` content block. Upstream removed the
  `mid_conv_system` block from the Messages API in 2.55.0, so it is no longer a
  supported content-block type.

### Fixed

- User-profile `:relationship` and environment `:description` response mapping
  now handle the `Optional` return types these accessors adopted in
  anthropic-java 2.55.0.

## [0.25.0] - 2026-08-13

### Added
- `:output-type` on `create-message` and `count-tokens`, in both the stable and
  the beta namespaces. It takes a Java `Class` and builds the schema from that
  class. Combine it with `:effort`, or use `:response-format` as before.
- `:output-behavior` on `create-dream`, either `{:type :create-new}` or
  `{:type :update-existing :memory-store-id "..."}`. Dream maps carry the same
  key.
- `:base-url` on `vertex-client`.

### Changed
- Track `com.anthropic/anthropic-java` 2.54.0.
- The test matrix covers Clojure 1.10, 1.11, and 1.12.

## [0.24.1] - 2026-08-13

### Changed
- Docstrings and prose documentation rewritten in Simplified Technical English.
  No behavior change.

## [0.24.0] - 2026-08-08

### Removed
- Breaking: `create-completion` and `stream-completion`. Anthropic has withdrawn
  `/v1/complete`, which now returns HTTP 400 pointing callers at `/v1/messages`.
  Use `create-message` and `stream-message`.

## [0.23.2] - 2026-08-08

### Fixed
- The library compiles on Clojure 1.10 and 1.11 again. Ten enum helpers passed a
  static method as a bare value, which only Clojure 1.12 accepts, so requiring
  `anthropic.beta` threw "Unable to find static field: of" on older Clojure. The
  test matrix caught it; the default 1.12 toolchain did not.

## [0.23.1] - 2026-08-08

First release verified against the live API rather than against the SDK jar alone.

### Fixed
- Beta content blocks report their `:type` as a keyword, matching the stable path.
  Only the top-level type was converted before, so a block arrived with a string
  type and code dispatching on `(= :text (:type block))` silently stopped matching
  when a request moved to the beta API. A tool call's `:input` is left as-is: it is
  caller-defined JSON where a `type` key is data, not a discriminator.

### Changed
- `create-completion` and `stream-completion` are documented as retired. Anthropic
  has withdrawn the `/v1/complete` endpoint, which now answers every request with a
  400 surfaced as `:anthropic/error :api-error`. The functions remain so the SDK
  surface stays covered, but they cannot succeed. Use `create-message` and
  `stream-message`.

## [0.23.0] - 2026-08-07

Closes every known parity gap against `anthropic-java` 2.53.0. Every non-deprecated
operation, request field, and response field the SDK exposes is now reachable through
a Clojure-shaped map. This was verified by repeated independent audits of the SDK jar
rather than asserted: the final audit reports no unreachable operation and no dropped
field.

### Added
- Every list operation takes an options map exposing the filters, pagination, ordering,
  and beta headers the SDK offers, and each still works with no options. This covers
  skills, skill versions, memory stores, agents, sessions, deployments, deployment runs,
  environments, vaults, tunnels, tunnel certificates, dreams, vault credentials, user
  profiles, message batches, and files.
- `:betas` on agent, session, deployment, environment, vault, model-list, and file
  operations, accepting strings or keywords.
- Server-tool specs take an optional `:version` selecting a dated variant of that tool
  family, on both the stable and beta paths. Omitting it keeps the latest variant, so
  existing specs are unchanged.
- Beta tool builders reach their full option sets, including computer-use input examples,
  advisor caching, web search and web fetch response inclusion, and eager input streaming.
- Custom tools accept `:eager-input-streaming` and `:input-examples` on both paths.
- Beta output config accepts `:task-budget`.
- Session create accepts `:resources` and `:vault-ids`; session update accepts `:agent`
  and `:vault-ids`. Resource specs accept `:checkout`, `:access`, and `:instructions`.
- User profiles accept `:relationship`.
- Model config carries `:speed` in and out, and session agents carry their effort,
  inference geo, and speed.
- Response maps carry every field the SDK returns, including session agent, metadata,
  outcome evaluations, resources, stats, vault ids, and deployment id; thread
  `:startup-seconds`; and the `:type` and `:metadata` of skills, memories, agents,
  dreams, credentials, profiles, tunnels, and delete responses.
- Session events, webhook payloads, agent tools, and message content map every variant
  the SDK can send instead of collapsing unrecognized ones. Guards assert every variant
  of every mapped union has a branch, so a variant added by a future SDK release fails
  the suite rather than silently mapping to unknown.
- The beta model service, through `list-beta-models` and `get-beta-model`. It is not the
  stable model service: it reports the allowed fallback models the stable one does not.
- Citations on system, text, document, and search-result blocks, on both paths.
- Token counting takes every param message creation takes.
- Tool use blocks carry their `:caller`, and session event send responses carry each
  variant's typed payload.
- Enum-valued response fields are keywords throughout, matching how the rest of the
  library represents them. Model ids stay strings: they are opaque identifiers the API
  accepts back verbatim, not a closed set.

### Added, earlier in this release
- Stable web fetch accepts `:use-cache` and `:citations`, matching the shapes the
  beta path already took.
- Tool choice accepts `:disable-parallel-tool-use` on the auto, any, and tool
  variants, on both the stable and beta paths. Tool choice `:none` has no parallel
  tool use to disable and reports `:unsupported-disable-parallel-tool-use` rather
  than dropping the key.
- Beta message creation accepts `:context-management`, `:diagnostics`, `:speed`,
  and `:output-format`. `:output-format` sets the top-level output format, which is
  a distinct wire field from the format carried inside `:response-format`'s output
  config.
- Deployment create and update accept `:resources` and `:schedule`, and the
  deployment map carries back resources, schedule, initial events, metadata, and
  type.
- Environment create and update accept `:config`, as either a cloud or a
  self-hosted config, and `:scope`. The environment map carries back all three.
- Vault maps carry `:metadata` and `:type`.

### Fixed
- A deployment resource missing a field the API requires now reports
  `:anthropic/error :missing-key` with the offending key, instead of failing with a
  null pointer raised inside the SDK.
- Beta tool choice `{:type :none}` builds the none variant. It previously returned nil,
  which dropped the tool choice from the request without an error.
- A beta `:tool-search` tool with an unknown or missing `:variant` reports
  `:anthropic/error :unsupported-tool-search-variant` instead of escaping as a raw
  `IllegalArgumentException`.

## [0.22.0] - 2026-08-07

### Added
- Beta Messages server tools. A tool spec with a `:type` now builds the matching
  `BetaToolUnion` variant instead of collapsing to a custom tool, so web search,
  web fetch, code execution, bash, text editor, memory, and both tool-search
  variants work on the beta path, alongside the beta-only computer-use, advisor,
  and MCP toolset tools. Tool specs take the same shape on the stable and beta
  paths, so a spec moves between `create-message` and `create-beta-message`
  unchanged. Token counting dispatches the same way.
- Beta tool options that were previously unreachable: `:max-uses`,
  `:max-content-tokens`, `:use-cache`, `:citations`, `:allowed-domains`,
  `:blocked-domains`, and `:user-location` on the server tools, plus
  `:defer-loading`, `:strict`, and `:allowed-callers` on custom beta tools.

## [0.21.0] - 2026-08-07

### Added
- The legacy Text Completions API: `create-completion` and `stream-completion`.
  This was the one non-deprecated SDK operation the wrapper did not reach, so
  idiomatic parity is now complete. Its sampling controls (`:temperature`,
  `:top-k`, `:top-p`) are deprecated by the SDK for models released after Claude
  Opus 4.6 and are wrapped for parity within the operation. Use `create-message`
  for new work.

## [0.20.0] - 2026-08-07

### Added
- Track `com.anthropic/anthropic-java` 2.53.0.
- Session and deployment budgets. `create-session`, `update-session`,
  `create-deployment`, and `update-deployment` accept `:budget`, shaped as
  `{:max-list-cost {:amount "1.25" :currency :usd} :type :limit}`, and the
  session, deployment, and session-updated event maps carry it back.
- `:usage` on session and session-thread maps, including `:list-cost`,
  `:active-seconds`, and `:server-tool-use` web fetch and web search counts.
- `:inference-geo` on agent create and update, and on the agent map.
- Multiagent rosters. `create-agent` and `update-agent` accept `:multiagent`,
  and the agent map carries it back. Roster entries cover a bare agent id, an
  agent reference with an optional version, self, and an advisor.
- The `session_usage` session event, the redacted content block, and the
  `session.budget_reached` webhook.
- `:created-at` and `:updated-at` on session resources.

### Changed
- Agent slots report `:type`: either `:agent` with an id and version, or
  `:advisor` with a model. This follows the SDK moving each slot behind a union.
- `list-memories` returns memory list items rather than memories, so each entry
  carries `:path` and a `:type` of `:memory` or `:memory-prefix`.

## [0.19.0] - 2026-07-24

### Added
- Track `com.anthropic/anthropic-java` 2.52.0, including the `:claude-opus-5` alias.
- Beta fallback request params: `:fallbacks` and `:fallback-credit-token`.
- Beta `:tool-addition` and `:tool-removal` request blocks.
- Dynamic tool changes in `run-beta-tools` via `:on-turn`.

## [0.18.1] - 2026-07-23

### Changed
- Track `com.anthropic/anthropic-java` 2.51.0, which adds the
  `model_context_window_exceeded` stop reason surfaced as
  `:model-context-window-exceeded`.

## [0.18.0] - 2026-07-22

### Added
- `anthropic.beta.messages`: the beta Messages API, completing idiomatic parity with the SDK. `create-beta-message`, `count-beta-tokens`, `run-beta-tools` (a native agentic tool loop), the beta message batches (`create-beta-batch`, `get-beta-batch`, `list-beta-batches`, `cancel-beta-batch`, `delete-beta-batch`, `beta-batch-results`, `reduce-beta-batch-results`), and streaming (`stream-beta-message`, `stream-beta-text`). Request maps mirror `create-message` plus `:betas` and `:mcp-servers`; responses are converted generically. Structured output (`:response-format` -> `:parsed`) is supported.

## [0.17.0] - 2026-07-22

### Added
- Beta agents-platform parity: `add-session-resource`, `redact-memory-version`, `reveal-tunnel-token`, `rotate-tunnel-token`, and `mcp-oauth-validate-vault-credential`.

## [0.16.0] - 2026-07-22

### Added
- `stream-session-events` and `stream-thread-events`: SSE streaming of beta session and thread events (blocking client, `on-event` callback, returns the event vector), with the `:event-deltas` filter.

## [0.15.0] - 2026-07-22

### Added
- Managed-agent model `:effort`, initial session events, and agent-update `:version` support.
- Environment and memory-store webhook events: environment created, updated, archived, and deleted; memory store created, archived, and deleted.

### Changed
- Track `com.anthropic/anthropic-java` 2.50.0.
- Environment deletion maps now include `:type`; self-hosted work maps now include `:secret`.

## [0.14.1] - 2026-07-21

### Changed
- Resolved the accidental reflection warnings in message batch params and tool-builder configuration (typed dispatch, no behavior change). The remaining reflection in the bedrock/vertex client builders is deliberate, so those backends stay optional dependencies.

## [0.14.0] - 2026-07-21

### Added
- Named model keyword aliases in `anthropic.core/models`: `:model` now accepts
  a keyword or a string.
- Beta agents-platform closure: dreams, tunnels and certificates, vault
  credentials, environment self-hosted work (retrieve/update/list,
  ack/heartbeat/poll/stats/stop), session resources, thread events, agent
  versions, and memory versions.

### Changed
- Track `com.anthropic/anthropic-java` 2.49.1. Its only stable-surface change,
  the `general_harms` refusal category, already flows through the refusal
  stop-details map.
- Document the concurrency stance: blocking client, Clojure-native concurrency,
  and no async namespace.

## [0.13.0] - 2026-07-16

### Added
- Closed the stable-surface parity gaps against the Anthropic Java SDK. All changes are backward compatible.
- Lossless content-block round-trip: server-tool-use / server-tool-result inputs and outputs, and document content sources (text/base64/url/file-id/content) with document citations.
- Complete stable tool configuration: per-tool `allowed-callers`, `cache-control`, `defer-loading`, and `strict` options on custom and server tools.
- Full streaming payloads: `stream`/`stream-message` events now surface message-start data, message-delta usage/container/stop-reason/stop-sequence/stop-details, content-block start/delta (text, thinking + signature, input-json, citation deltas), and content-block-stop.
- Message Batch request fidelity: batch requests carry the same params as `create-message` (cache-control, container, inference-geo, service-tier, structured system blocks).
- Model capability metadata on `list-models`/`get-model`, plus `ModelListParams` options.
- Richer error normalization: the `:anthropic/error` ex-info now includes service headers, body, request-id, SDK error type, and a finer error classification, while keeping the existing keys.
- `bedrock-client` and `vertex-client` constructors backed by optional `:bedrock` / `:vertex` deps.edn aliases (not pulled by base users).

### Changed
- Track `com.anthropic/anthropic-java` 2.49.0. (2.49.0's own additions (the dreams and MCP tunnels beta services) remain unwrapped.)

## [0.12.2] - 2026-07-12

### Changed
- Migrate the build to deps.edn and tools.build, with Leiningen supported via
  lein-tools-deps.

## [0.12.1] - 2026-07-11

Docs-only release: README tightened - streaming section reordered so
`stream-message` no longer splits `stream`'s prose from its example, and the
client-options, `create-message` controls, stream events, and beta service
lists are now bulleted. No code changes.

## [0.12.0] - 2026-07-11

### Added
- Stable client transport options for webhook keys, logging, response
  validation, proxies, default headers/query parameters, and raw builder
  configuration.
- `stream-message` for fully reconstructed streamed message maps.
- Per-call request options and optional raw HTTP response metadata on
  `create-message` and `count-tokens`.
- System text blocks, custom-tool cache control, and additional header, query,
  and body request properties for message creation and token counting.

## [0.11.1] - 2026-07-08

Docs-only release: cljdoc guide articles (Getting Started, Tool Use, Streaming,
Batches/Files/Structured Output) under doc/. No code changes.

## [0.11.0] - 2026-07-07

### Added
- `run-tools` - agentic tool-use loop over `create-message`. Tools may carry
  `:fn` (a function of the parsed tool `:input`); the loop executes every
  requested tool call per turn (parallel calls included), feeds `:tool-result`
  blocks back, and repeats until the model stops asking for tools. Options:
  `:max-iterations` (default 10; exceeding throws `:max-iterations-exceeded`)
  and `:on-message` (called with each response map). A throwing `:fn` becomes
  an `:is-error` tool result instead of aborting. Returns the final response
  map plus `:messages`, the accumulated conversation.
- `:tool-result` input blocks accept `:is-error`.

### Fixed
- `:thinking` response blocks now include `:signature`, so extended-thinking
  assistant turns replay through `:messages` without a NullPointerException
  (the API requires the signature on replayed thinking blocks).

## [0.10.0] - 2026-07-06

### Added
- `anthropic.beta` now wraps the remaining agents-platform services:
  deployments (+ runs), environments, vaults, user profiles, enrollment URLs,
  and webhook unwrapping (including the verifying arity); nested
  sub-resources: skill versions (with download-to-bytes), memories, session
  events (send/list), and session threads; agent `:skills`/`:mcp-servers`/
  `:tools` configuration.

## [0.9.0] - 2026-07-04

### Added
- New `anthropic.beta` namespace wrapping the beta agents-platform APIs:
  skills (`create-skill`/`get-skill`/`list-skills`/`delete-skill`), memory
  stores (create/get/list/update/archive/delete), agents
  (create/get/list/update/archive - update requires `:version` for
  optimistic concurrency), and sessions
  (create/get/list/update/archive/delete). Maps in/maps out, same
  `:anthropic/error` contract as `anthropic.core`. Deployments,
  environments, vaults, user profiles, webhooks, and the nested
  sub-resources are not wrapped yet.

## [0.8.0] - 2026-07-04

### Changed
- **API and I/O failures are now normalized to `ex-info`.** Service errors
  throw `ex-info` with `{:anthropic/error :api-error :status <http-status>
  :error-type <kw>}` and I/O errors with `{:anthropic/error :io-error}`; the
  original SDK exception is always `(ex-cause e)`. Callers that previously
  caught `com.anthropic.errors.AnthropicException` directly must catch
  `clojure.lang.ExceptionInfo` and inspect `ex-data`/`ex-cause` instead.
  Other SDK exceptions still propagate unchanged.

### Added
- README documents using Bedrock/Vertex-built `AnthropicClient` instances
  with this wrapper.

## [0.7.0] - 2026-07-04

### Added
- `client` accepts `:auth-token`, `:base-url`, `:timeout-ms`, and
  `:max-retries` in addition to `:api-key`.
- `create-message` accepts newer request params: `:container`,
  `:inference-geo`, `:user-profile-id`, top-level `:cache-control`,
  `:response-format`, and `:effort`; responses surface newer usage/container/
  stop-detail fields when present.
- Content block params for `:search-result`, `:thinking`,
  `:redacted-thinking`, and `:container-upload`.
- Server-side tool-search tools via
  `{:type :tool-search :variant :bm25|:regex}` for Messages and count-tokens.
- `reduce-batch-results` for streaming reduction over batch results without
  retaining the full result set.

### Changed
- `:tool-result` map/vector content is now JSON-encoded before sending instead
  of being coerced with `str`.
- `count-tokens` now maps server tools through the count-token tool union
  instead of treating server-tool specs as custom tools.

## [0.6.8] - 2026-07-03

### Changed
- Bump `com.anthropic/anthropic-java` 2.47.1 -> 2.48.0. SDK release adding the
  `agent-memory-2026-07-22` beta header for the beta memory-stores surface,
  which this wrapper does not expose; no wrapper-surface changes.

## [0.6.7] - 2026-07-02

### Changed
- Bump `com.anthropic/anthropic-java` 2.47.0 -> 2.47.1. SDK patch release
  removing an unused `MILITARY_WEAPONS` refusal-category enum value; this
  wrapper doesn't touch refusal types, so no code change.

## [0.6.6] - 2026-06-30

### Changed
- Bump `com.anthropic/anthropic-java` 2.45.0 -> 2.47.0. Purely additive on the
  wrapper's surface: SDK 2.46.0 adds the `claude-sonnet-5` model id (already
  usable today since `:model` is passed through as a plain string), and 2.47.0
  adds a new Managed Agents / Webhooks beta API surface (sessions, deployments,
  environments, memory stores) that this wrapper does not expose yet.

## [0.6.5] - 2026-06-29

### Changed
- Bump `com.anthropic/anthropic-java` 2.44.1 -> 2.45.0. The wrapper now targets
  the newest server-side tool versions: web search `20260209 -> 20260318` and
  web fetch `20260309 -> 20260318`. The Clojure tool spec (`{:type :web-search}`
  / `{:type :web-fetch}`) is unchanged.

## [0.6.4] - 2026-06-26

### Changed
- Bump `com.anthropic/anthropic-java` 2.44.0 -> 2.44.1. SDK bug-fix release only
  (Bedrock SSE transcoding uses daemon threads, a skill-creation fix, and token
  counting now accepts a User-Profile-ID); no change to the wrapper's public surface,
  and the newest server-side tool versions are unchanged.

## [0.6.3] - 2026-06-24

### Changed
- Bump `com.anthropic/anthropic-java` 2.43.0 -> 2.44.0. Additive SDK changes only
  (`system.message` streaming events, a new refusal category, and a User-Profile-ID
  request header); no change to the wrapper's public surface, and the newest
  server-side tool versions are unchanged.

## [0.6.2] - 2026-06-22

### Changed
- Bump `com.anthropic/anthropic-java` 2.42.0 -> 2.43.0. Internal SDK changes only
  (x-stainless telemetry header + refusal-fallback interceptor tagging); no change
  to the wrapper's public surface, and the newest server-side tool versions are
  unchanged.

## [0.6.1] - 2026-06-18

### Changed
- Bump `com.anthropic/anthropic-java` 2.40.1 -> 2.42.0.
- `:code-execution` now maps to the newest `code_execution_20260521` tool,
  which adds `:allowed-callers` support (the older `20260120` had none).

## [0.6.0] - 2026-06-14

### Added
- Text-block `:citations` parsing (char / page / content-block / web-search /
  search-result locations), each with `:cited-text`.

### Notes
- This release completes the **GA** Messages surface. The beta API
  (`beta.messages`, MCP connectors, `file_id` content, webhooks, the Managed
  Agents platform) is a separate parallel surface and is intentionally out of
  scope - use the official Java SDK for those.

## [0.5.0] - 2026-06-14

### Added
- Server-side tools by `:type` (latest version of each): `:web-search`,
  `:web-fetch`, `:code-execution`, `:bash`, `:text-editor`, `:memory`, with
  config (domains, max-uses, user-location, allowed-callers, max-characters,
  max-content-tokens). `->tool` now returns a `ToolUnion`.
- Response parsing for `:server-tool-use` and the server-tool result blocks
  (web-search/web-fetch/code-execution/bash/text-editor/tool-search/
  container-upload) plus `:redacted-thinking`.

## [0.4.0] - 2026-06-14

### Added
- Content blocks: `:image` (base64/url) and `:document` (base64/url/plain-text
  PDF, with `:title`/`:context`) for vision and document input.
- `:cache-control` on any content block (ephemeral, optional `:ttl`) for
  prompt-cache breakpoints.
- Files API (beta): `upload-file`, `get-file`, `list-files`, `download-file`,
  `delete-file`.

## [0.3.0] - 2026-06-14

### Added
- Structured output: `create-message` accepts `:response-format` (a JSON Schema
  map) and `:effort` (`:low`…`:max`); responses with a format carry `:parsed`.
- Models API: `list-models` (paged) and `get-model`.
- Message Batches: `create-batch`, `get-batch`, `list-batches`, `cancel-batch`,
  `delete-batch`, and `batch-results` (succeeded results carry the parsed
  `:message`). Batch requests reuse the `create-message` request shape.

### Dependencies
- Add `metosin/jsonista` for decoding structured-output JSON.

## [0.2.0] - 2026-06-14

### Added
- `count-tokens` - count a request's input tokens without sending it.
- `stream` - surfaces every normalized stream event (message and content-block
  lifecycle, plus text/thinking/input-json/signature deltas), returning the full
  text. `stream-text` is now a thin convenience over it.
- `create-message` request controls: `:temperature`, `:top-p`, `:top-k`,
  `:stop-sequences`, `:tool-choice`, `:thinking`, `:metadata`, `:service-tier`.

### Changed
- `:usage` now includes `:cache-creation-input-tokens` /
  `:cache-read-input-tokens` when the response reports prompt caching.

## [0.1.1] - 2026-06-14

### Changed
- Standardize README structure and badges (docs only).

## [0.1.0] - 2026-06-14

Initial release: an idiomatic Clojure wrapper over the official Anthropic Java
SDK (`com.anthropic/anthropic-java` 2.40.1).

### Added
- `anthropic.core/client` - construct a client (env `ANTHROPIC_API_KEY` or
  explicit `:api-key`).
- `anthropic.core/create-message` - Clojure request map to response map, with
  `:model`/`:max-tokens`/`:system`/`:messages`/`:tools`, parsed content blocks
  (text, thinking, tool_use), stop-reason, and usage.
- `anthropic.core/stream-text` - stream a request, invoking a callback per text
  delta and returning the full text.
- Tool use: tools as Clojure maps, parsed `tool_use` blocks (input keywordized),
  and `:tool-result` / assistant-echo block content to complete the agentic loop.
- Reflection-clean; CI across JDK 11/17/21 and Clojure 1.10/1.11/1.12.
