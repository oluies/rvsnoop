# Feature Specification: NATS Transport

**Feature Branch**: `006-nats`

**Created**: 2026-06-09

**Status**: Draft

**Input**: User description: "Add a NATS transport adapter behind the feature-004 abstraction using the official NATS Java client (jnats, Apache-2.0 — Principle I friendly, unlike the proprietary TIBCO libs). Map NATS subjects to RvSnoop subjects/subscriptions and convert NATS messages to the transport-neutral message model; add NATS connection config (server URLs, auth/credentials) to the connection model. Tests without a live NATS server (embeddable/mock). [CLARIFY]-worthy: NATS payloads are opaque bytes + headers (no rich typed field tree like TibrvMsg/JMS) — decide how the neutral message model represents a raw NATS payload."

## Clarifications

### Session 2026-06-09

- Q: NATS payloads are opaque bytes + headers (no rich typed field tree like TibrvMsg or JMS). How should the transport-neutral message model represent a raw NATS payload? → A (documented default, [CLARIFY] in Assumptions): A NATS message is mapped to the neutral model as a single top-level payload field holding the raw body bytes, plus the NATS headers projected as named string/string-list fields and the standard envelope fields (subject, reply-to, timestamp, originating connection, sequence). No structural parsing of the body is attempted by the transport; any later content-type-aware decoding (e.g. JSON/Protobuf) is a separate, additive concern.
- Q: How should NATS subscriptions map onto RvSnoop's subject/subscription model, including NATS wildcards? → A: RvSnoop subscription "subjects" are passed through to NATS as NATS subjects, with NATS wildcard tokens (`*` single-token, `>` tail) supported as-is; queue-group membership is an optional per-subscription attribute.
- Q: Which NATS authentication mechanisms must the connection model support at minimum? → A: Anonymous (none), username/password, token, and credentials-file (`.creds`, i.e. NATS JWT + nkey). TLS is configurable. Other nkey-only or external/callback auth flows are out of scope for this feature.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Capture messages from a NATS subject (Priority: P1) 🎯 MVP

A user configures a NATS connection (one or more server URLs and, if required, credentials),
subscribes to one or more NATS subjects, and sees the messages published on those subjects appear
in the RvSnoop record trace alongside the existing transports — same record table, filtering,
search, and project persistence.

**Why this priority**: This is the reason for the feature. A NATS user must be able to point
RvSnoop at a NATS server and watch traffic. Without subscribe-and-display, nothing else has value.
It is the minimum shippable NATS transport.

**Independent Test**: Using an embeddable/mock NATS endpoint (no external server), configure a NATS
connection, subscribe to a subject, publish a message to that subject, and confirm a corresponding
record appears in the trace with its subject, payload, and headers intact and queryable like any
other transport's records.

**Acceptance Scenarios**:

1. **Given** a configured NATS connection and a subscription to subject `foo.bar`, **When** a
   message is published to `foo.bar`, **Then** a record appears in the trace with subject `foo.bar`,
   its payload preserved, and its headers visible.
2. **Given** a subscription using a NATS wildcard `foo.*`, **When** messages are published to
   `foo.a` and `foo.b`, **Then** both produce records and a message to `foo.a.b` does not.
3. **Given** a subscription using the tail wildcard `foo.>`, **When** a message is published to
   `foo.a.b`, **Then** it produces a record.
4. **Given** an active NATS subscription, **When** the user stops/removes the subscription, **Then**
   no further records are produced for that subject.
5. **Given** captured NATS records, **When** the user filters/searches the trace, **Then** the
   existing filter/search behaviour works over NATS records as it does for other transports.

---

### User Story 2 - Configure and persist a NATS connection (Priority: P2)

A user creates a NATS connection with server URLs and authentication (anonymous, username/password,
token, or a credentials file), optionally enabling TLS, saves the project, and reopens it to find
the connection restored and reusable without re-entering its configuration.

**Why this priority**: A transport is only useful if its connection can be configured, validated,
and persisted with the project like the existing transports. Depends on US1 (something to connect
for) but adds durable configuration and authentication, which real NATS deployments require.

**Independent Test**: Create a NATS connection with each supported auth mode, save the project,
reopen it, and confirm the server URLs, auth mode, and subscriptions are restored; confirm secrets
are handled per the project's existing credential-handling policy and not exposed in plain logs.

**Acceptance Scenarios**:

1. **Given** a new NATS connection with server URLs and a chosen auth mode, **When** the project is
   saved and reopened, **Then** the connection and its subscriptions are restored with the same
   configuration.
2. **Given** a NATS connection requiring username/password, token, or a credentials file, **When**
   the user supplies the credential and starts the connection, **Then** the transport authenticates
   using the supplied credential.
3. **Given** a NATS connection with TLS enabled, **When** the connection starts against a
   TLS-requiring endpoint, **Then** the connection is established over TLS or fails with a clear,
   actionable error.
4. **Given** an invalid configuration (e.g. malformed server URL or missing required credential),
   **When** the user attempts to start the connection, **Then** they get a clear validation error
   and no partial/zombie connection.

---

### User Story 3 - Resilient connection lifecycle (Priority: P3)

A user runs a long NATS capture; the NATS server briefly goes away and comes back, or the user
explicitly pauses and resumes the connection. RvSnoop reflects the connection state clearly,
recovers when possible, and never crashes or silently drops into a broken state.

**Why this priority**: Long-running tracing against real infrastructure must tolerate transient
disconnects and explicit pause/resume, consistent with how the existing transports behave. Lower
priority than capturing and configuring, but expected before release.

**Independent Test**: Start a NATS connection against the mock endpoint, simulate a disconnect and
reconnect, and a user-initiated pause/resume; confirm the connection state is reported accurately,
that capture resumes after reconnect, and that no records are corrupted or duplicated beyond what
the at-most-once/at-least-once delivery semantics imply.

**Acceptance Scenarios**:

1. **Given** an active NATS connection, **When** the server becomes briefly unreachable and returns,
   **Then** the connection state is shown as disconnected then reconnected and capture resumes.
2. **Given** an active NATS connection, **When** the user pauses it, **Then** no records are produced
   until it is resumed, after which capture continues.
3. **Given** a connection that cannot be re-established within its configured policy, **When** retries
   are exhausted, **Then** the connection is shown as failed with a clear reason and the application
   remains usable.

---

### Edge Cases

- **No reachable server**: starting a connection when no configured server URL is reachable surfaces
  a clear, actionable error and leaves no zombie connection.
- **Authentication failure**: bad credentials / expired or malformed `.creds` file produce a clear
  authentication error distinct from a network error.
- **Empty / zero-length payload**: a NATS message with an empty body is captured as a record with an
  empty payload, not dropped.
- **Very large payload**: an unusually large message body is captured and persisted without
  truncation (subject to the project store's limits).
- **Binary (non-text) payload**: an arbitrary-bytes payload is preserved exactly and displayed
  without corruption (e.g. shown as bytes/hex rather than mangled text).
- **Headers present vs absent**: messages with no headers and messages with multi-valued headers are
  both represented correctly in the neutral model.
- **Reply-to / request-reply traffic**: a message carrying a reply-to subject is captured (the
  reply-to is recorded); RvSnoop does not itself answer requests.
- **Overlapping subscriptions**: two subscriptions whose subjects both match a published message
  behave consistently and do not crash (deduplication policy is defined, see FR-013).
- **Wildcard precedence**: `*` matches exactly one token and `>` matches one or more trailing tokens,
  matching NATS semantics, not RvSnoop/TIBCO semantics.
- **High-volume burst**: a rapid burst of messages does not freeze the UI or lose acknowledged
  records beyond the transport's delivery guarantees.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The NATS transport MUST be implemented as an adapter behind the common transport
  abstraction (feature 004), implementing the same connection and subscription contract as the other
  transports; the record model, ledger, and UI MUST NOT gain any NATS-specific dependency.
- **FR-002**: A user MUST be able to configure a NATS connection with one or more server URLs.
- **FR-003**: The connection model MUST support, at minimum, the following authentication modes:
  anonymous (none), username/password, token, and credentials-file (NATS JWT + nkey `.creds`).
- **FR-004**: The connection model MUST allow TLS to be enabled/disabled for a connection.
- **FR-005**: A user MUST be able to create one or more subscriptions on a NATS connection, each
  identified by a NATS subject, and start/stop them independently.
- **FR-006**: Subscription subjects MUST support NATS wildcard semantics — `*` matching exactly one
  token and `>` matching one or more trailing tokens — passed through to NATS unchanged.
- **FR-007**: Each subscription MUST optionally support a NATS queue-group name; when set, the
  subscription participates in that queue group.
- **FR-008**: Received NATS messages MUST be converted to the transport-neutral message model
  (feature 004) so they appear in the trace, are persisted, and are filtered/searched identically to
  records from other transports.
- **FR-009**: The neutral representation of a NATS message MUST preserve, without loss: the subject,
  the raw payload bytes, all NATS headers (including multi-valued headers), the reply-to subject when
  present, and the standard envelope fields (timestamp, originating connection, sequence). Because a
  NATS payload is opaque bytes (no typed field tree), the payload MUST be represented as a single raw
  byte payload field; the transport MUST NOT attempt to structurally parse the body (see Assumptions
  for the documented default and its [CLARIFY] flag).
- **FR-010**: Binary and empty payloads MUST be preserved exactly (no truncation, no text mangling,
  empty bodies not dropped).
- **FR-011**: Connection lifecycle (start, stop/pause, resume, disconnect, reconnect, failed) MUST be
  represented through the common abstraction's connection-state model and surfaced to the user the
  same way other transports' states are.
- **FR-012**: A transient loss of the NATS server SHOULD be tolerated with automatic reconnection per
  a configurable policy; when reconnection ultimately fails, the connection MUST be shown as failed
  with a clear reason and the application MUST remain usable.
- **FR-013**: When more than one active subscription matches the same delivered message, the
  transport MUST apply a defined, documented policy (default: one record per delivery the client
  receives) and MUST NOT crash or corrupt the trace.
- **FR-014**: Invalid connection configuration (malformed server URL, missing required credential,
  unreadable credentials file) MUST be rejected with a clear validation error and MUST NOT leave a
  partial or zombie connection.
- **FR-015**: Authentication failures MUST be reported distinctly from network/connectivity failures.
- **FR-016**: NATS connection configuration and subscriptions MUST be persisted with and restored
  from the project, consistent with how other transports' connections are persisted (feature 002 /
  the project store).
- **FR-017**: Credentials MUST be handled according to the project's existing credential-handling
  policy and MUST NOT be written to logs in plain text.
- **FR-018**: All NATS client libraries and any test dependencies introduced MUST be
  Apache-2.0-compatible and MUST NOT introduce new copyleft (Constitution Principle I); no
  proprietary jars are introduced by this feature.
- **FR-019**: The transport MUST have automated tests for subject mapping, wildcard matching,
  message-to-neutral-model conversion (including binary, empty, and header cases), connection
  configuration/validation, and lifecycle, runnable WITHOUT a live NATS server (using an
  embeddable/in-process or mock endpoint) — Constitution Principle III.
- **FR-020**: Message capture and connection operations MUST NOT block the user interface.
- **FR-021**: Adding the NATS transport MUST be additive: it MUST NOT change the behaviour of, or
  require changes to, the existing transports beyond what the shared abstraction already provides
  (Constitution Principle II).

### Key Entities *(include if feature involves data)*

- **NATS connection**: A configured connection to a NATS server set — server URLs, authentication
  mode and its credential, TLS setting, and reconnection policy. A specialization of the common
  connection abstraction (feature 004).
- **NATS subscription**: A subscription on a NATS connection — its NATS subject (possibly wildcarded)
  and optional queue-group name. Maps onto the common subscription abstraction.
- **NATS message (incoming)**: A received message — subject, raw payload bytes, headers (name to
  one-or-more string values), optional reply-to subject — that is converted into a neutral message
  record.
- **Neutral message record**: The transport-neutral representation (feature 004) carrying the subject,
  raw payload field, headers, reply-to, and envelope fields (timestamp, connection, sequence) shared
  with the rest of the application.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A user can configure a NATS connection, subscribe to a subject, and see published
  messages appear as records in the trace, using only the standard connection/subscription workflow
  shared with the other transports (no NATS-specific detours in the core UI flow).
- **SC-002**: 100% of captured NATS messages round-trip through the neutral model and the project
  store with their subject, raw payload bytes, headers, and reply-to recoverable without loss or
  truncation, including binary and empty payloads.
- **SC-003**: NATS wildcard subscriptions match exactly the subjects NATS itself would match (`*` =
  one token, `>` = trailing tokens) across the tested subject set, with zero false matches or misses.
- **SC-004**: All four authentication modes (anonymous, username/password, token, credentials-file)
  can be configured, persisted, restored, and used to authenticate against an appropriately
  configured endpoint; an invalid credential yields an authentication-specific error.
- **SC-005**: The full NATS test suite runs and passes with no live external NATS server (offline /
  in-process / mock), satisfying the offline-CI requirement.
- **SC-006**: No new copyleft or proprietary dependency is introduced; every dependency added by the
  feature is Apache-2.0-compatible.
- **SC-007**: Introducing the NATS transport changes none of the existing transports' observable
  behaviour (the existing transports' tests continue to pass unchanged).
- **SC-008**: After a simulated transient disconnect, an active NATS capture resumes automatically
  and the connection state shown transitions through disconnected and back to connected.

## Assumptions

- **NATS Java client (jnats)** is the selected client library. It is Apache-2.0 licensed
  (Constitution Principle I friendly, unlike the proprietary TIBCO libraries), pure-Java (no native
  libraries, helping cross-platform), and is the official NATS client. Recorded here, not in the
  requirements, to keep requirements technology-agnostic.
- **Offline testing approach**: tests use an in-process/embeddable or mock NATS endpoint rather than
  a live server. The default is to use a mockable client seam plus, where a real protocol is needed,
  an embeddable NATS server started in-process for the test run; either way no external broker and no
  network is required. ⚠ Risk to assess in planning: a suitable embeddable/in-process server must
  itself be Apache-2.0-compatible (Principle I) and Java-17-compatible; if none qualifies, tests fall
  back to mocking the client seam only.
- **[CLARIFY] Neutral representation of an opaque NATS payload** (documented default): unlike a
  `TibrvMsg` or JMS message, a NATS message body is opaque bytes with no typed field tree. The
  default chosen here is to map a NATS message to the neutral model as **a single top-level raw-bytes
  payload field plus the NATS headers projected as named string/string-list fields and the standard
  envelope fields** (subject, reply-to, timestamp, connection, sequence). The transport performs **no
  structural parsing** of the body; content-type-aware decoding (JSON/Protobuf/etc.) is explicitly a
  later, additive concern. This is the single most consequential modelling decision and should be
  confirmed against the feature-004 neutral message model's shape (does it require/permit a "raw
  payload" leaf, and how does the UI render bytes — hex/text toggle?).
- **[CLARIFY] Authentication scope** (documented default): the supported auth modes are anonymous,
  username/password, token, and credentials-file (`.creds` = JWT + nkey). Bare-nkey-only and
  external/custom callback auth flows are **out of scope** for this feature. Confirm this covers the
  maintainer's target NATS deployments.
- **Subject mapping** (documented default): RvSnoop subscription "subjects" are passed through to
  NATS verbatim and NATS wildcard tokens are honoured as-is. RvSnoop does not impose TIBCO-style
  subject semantics on NATS. Confirm there is no desired translation layer between RvSnoop's
  subject-syntax expectations and NATS subject syntax.
- **JetStream / persistence streams** are assumed **out of scope** for the initial feature — this is
  core (publish/subscribe) NATS only. JetStream pull/push consumers, durable consumers, and
  acknowledgement semantics are a possible later, additive feature.
- **Request-reply**: RvSnoop captures messages that carry a reply-to subject but does **not** itself
  participate in request-reply (it is a passive tracer), consistent with its role.
- **Dependency on feature 004 (transport abstraction)**: this feature consumes the common
  connection/subscription abstraction and the transport-neutral message model from 004. The exact
  field/leaf shape of the neutral model is defined by 004; this spec's payload-mapping default
  (above) must be reconciled with it during planning. Until 004 lands, the wiring cannot be verified.
- **Dependency on feature 001 (Gradle build + CI + Dependabot)**: declaring the jnats dependency,
  pinning its version in the version catalog, building on the Java 17 toolchain, and running the
  offline tests in CI all assume 001's build is real and authoritative. Until then, the dependency
  wiring and CI integration cannot be verified.
- **Dependency on feature 002 (project store)** for persisting NATS connection configuration and
  subscriptions: NATS connections are persisted through the same project-store path as other
  connections.
- These are **DRAFT planning artifacts** authored without a build environment (no Gradle, JDK 17,
  network, NATS server, or jnats jar present), so all build/runtime claims here are **unverified**
  and to be confirmed in planning/implementation.

## Out of Scope

- **JetStream** and any stream/durable-consumer/acknowledgement features — core publish/subscribe
  NATS only for this feature.
- **Publishing** messages to NATS from RvSnoop and participating in request-reply (RvSnoop remains a
  passive tracer).
- **Content-type-aware decoding** of NATS payloads (JSON/Protobuf/Avro field-tree extraction) — the
  payload is captured as opaque bytes; structured decoding is a separate, additive concern.
- **nkey-only and external/custom callback authentication** flows beyond the four modes in FR-003.
- The **feature-004 transport abstraction itself** and the **feature-002 project store** — consumed
  here, defined and delivered by those features.
- The **Gradle build migration and CI** (feature 001) and any other dependency upgrades.
- Adding **other transports** (TIBCO EMS is feature 005; TIBCO Rendezvous is the existing transport).
