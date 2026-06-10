# Feature Specification: TIBCO EMS Transport

**Feature Branch**: `005-tibco-ems`

**Created**: 2026-06-09

**Status**: Draft

**Input**: User description: "Add a TIBCO Enterprise Message Service (EMS) transport adapter behind the feature-004 abstraction. EMS is JMS-based: map RvSnoop connection/subscription/record concepts onto JMS (topics/queues, destinations, message types) and convert EMS/JMS messages to the transport-neutral message model. The EMS client library is PROPRIETARY (TIBCO) — externalize it (never committed), same pattern as the RV jars + CI secured provisioning (001/002). Tests MUST run without a live EMS broker (Principle III). [CLARIFY]-worthy: EMS jar licensing/externalization, JMS<->neutral-model mapping fidelity, broker-free testing strategy (embedded broker vs mocks)."

## Clarifications

### Session 2026-06-09

- Q: Should the EMS adapter support both publish/subscribe (topics) and point-to-point (queues), or only the pub/sub model that mirrors the existing Rendezvous "subject subscription" experience? → A: Both. EMS is JMS-based and a tracing tool must follow traffic on either domain; the default new-subscription experience mirrors today's RV subject-style flow (a topic), but a user can choose a queue destination. (Recorded as a default in Assumptions; flagged [CLARIFY].)
- Q: How are JMS messages converted into the transport-neutral message model, given JMS has several distinct body types (text, bytes, map, object, stream) plus headers and properties? → A: Each JMS message is mapped to the neutral field-tree model: standard JMS headers and user properties become named fields; the body is mapped per body type (text → a text field, bytes → a raw-bytes field, map → nested named fields, stream → ordered fields, object → opaque raw bytes with a marker). This preserves the field tree without requiring the proprietary libraries to read it back. (Recorded as a default in Assumptions; flagged [CLARIFY].)
- Q: How are tests run without a live EMS broker (Principle III)? → A: Transport logic is tested against the JMS API surface using an in-process fake/mock broker (a non-TIBCO JMS test double) and the proprietary EMS provider is exercised only behind an opt-in, environment-gated integration profile that is skipped by default. (Recorded as a default in Assumptions; flagged [CLARIFY].)

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Trace messages from an EMS topic (Priority: P1) 🎯 MVP

A user who monitors a TIBCO EMS deployment configures an EMS connection (server URL, optional
credentials), subscribes to a topic, and watches messages arrive in the RvSnoop trace exactly as
they do for a Rendezvous connection today — the same record table, columns, filtering, and search.

**Why this priority**: This is the core of the feature and the minimum shippable value: a second
transport, alongside Rendezvous, that lets RvSnoop trace EMS pub/sub traffic. Without topic
subscription delivering records into the existing ledger, nothing else in the feature matters.

**Independent Test**: Configure an EMS connection and a topic subscription against a (faked)
JMS provider, publish a set of messages to that topic, and confirm each one appears as a record in
the trace with its content converted to the neutral model and its core fields (subject/destination,
timestamp, type, originating connection, sequence) populated — all without a live TIBCO broker.

**Acceptance Scenarios**:

1. **Given** no EMS connection exists, **When** the user creates one with a server address and
   (optionally) credentials and starts it, **Then** the connection reports a connected state and is
   selectable as a source for subscriptions, using the same connection lifecycle controls as a
   Rendezvous connection.
2. **Given** a started EMS connection, **When** the user adds a topic subscription, **Then**
   messages published to that topic are received and appear as records in the trace.
3. **Given** messages are arriving on a subscribed topic, **When** the user inspects a received
   record, **Then** its content is shown as the neutral field tree (JMS headers, properties, and
   body) and its core fields are populated, identically to how RV records are presented.
4. **Given** a started EMS connection, **When** the user stops it, **Then** message delivery ceases
   and the connection reports a stopped state, releasing provider resources.
5. **Given** an EMS connection and an RV connection both active in the same project, **When**
   messages arrive from both, **Then** each record is attributed to its originating connection and
   both streams populate the same trace.

---

### User Story 2 - Trace messages from an EMS queue (Priority: P2)

A user needs to observe point-to-point traffic on an EMS queue (for example, to confirm a
producer is enqueuing the expected messages) and adds a queue destination to an EMS connection,
seeing those messages in the trace.

**Why this priority**: EMS is JMS-based and supports both pub/sub (topics) and point-to-point
(queues). Queues are common in EMS deployments, so a tracing tool should follow them; but topic
tracing (US1) is the closer analogue of today's Rendezvous experience and ships first. Queue
support depends on US1's connection/subscription machinery.

**Independent Test**: Configure an EMS connection and a queue destination against a faked JMS
provider, enqueue messages, and confirm they appear as records attributed to that connection and
destination — and that the chosen consume behaviour (browse vs consume) is honoured per the
documented default — without a live broker.

**Acceptance Scenarios**:

1. **Given** a started EMS connection, **When** the user adds a queue destination, **Then**
   messages on that queue appear as records in the trace, attributed to the connection and queue.
2. **Given** the user is choosing a destination, **When** they configure a subscription, **Then**
   they can select whether it targets a topic or a queue, with topic as the default.
3. **Given** a queue subscription, **When** messages are observed, **Then** the configured
   observe-without-removing behaviour (per the documented default) is applied so tracing does not
   silently destroy queued messages unless the user opts in.

---

### User Story 3 - Provide the EMS client library without committing it (Priority: P3)

A maintainer or CI operator builds and runs RvSnoop with EMS support by supplying the proprietary
TIBCO EMS client library from an externally provisioned location, with the library never present in
version control; a developer without the library can still build the project and run the full
broker-free test suite.

**Why this priority**: Licensing and supply-chain hygiene are constitutional requirements
(Principles I and V). The transport is useless if the library cannot be supplied, but equally the
project must never commit the proprietary jar and must stay buildable/testable without it. This
mirrors the established Rendezvous-jar externalization pattern (001/002).

**Independent Test**: With the EMS library absent, confirm the project compiles and the default
(broker-free) test suite passes; with the library supplied via the documented external mechanism,
confirm the EMS transport can be exercised against the (opt-in) integration profile — and confirm
the proprietary jar is not present anywhere in the repository.

**Acceptance Scenarios**:

1. **Given** the EMS client library is not provisioned, **When** a developer builds the project and
   runs the default test suite, **Then** the build succeeds and the broker-free tests pass.
2. **Given** the EMS client library is provisioned via the documented external mechanism, **When**
   the project is built, **Then** the EMS transport is available at runtime.
3. **Given** the repository contents, **When** they are inspected, **Then** the proprietary EMS jar
   is not committed anywhere (consistent with the Rendezvous-jar handling).
4. **Given** CI runs, **When** the EMS library is needed for an integration build, **Then** it is
   supplied through a secured provisioning mechanism rather than from version control, and absence
   of the secured source does not break the default (broker-free) build and test stages.

---

### Edge Cases

- **Broker unreachable / wrong address**: starting an EMS connection to an unreachable server
  surfaces a clear, actionable error and leaves the connection in a stopped/error state without
  crashing the application.
- **Authentication failure**: bad credentials produce a clear error rather than a silent failure or
  an indefinite hang.
- **Connection dropped mid-trace**: a broker disconnect during an active subscription is reported,
  the connection reflects the lost state, and the application does not crash or corrupt the trace.
- **Unsupported / unknown JMS body type**: a message whose body cannot be fully interpreted is
  still captured as a record (preserving headers, properties, and the raw body bytes with a marker)
  rather than being dropped or crashing the converter.
- **Very large message**: an unusually large JMS message is captured without truncation or failure.
- **Message with no body (headers/properties only)**: captured as a record with an empty body and
  populated header/property fields.
- **Duplicate destination subscription**: subscribing to the same destination twice is handled
  predictably (either rejected with a clear message or de-duplicated) without duplicate-delivery
  surprises beyond what the broker itself redelivers.
- **EMS library absent at runtime**: if a user attempts to use an EMS connection while the
  provider library is not on the runtime path, they receive a clear message explaining the library
  must be provisioned, and other transports (e.g. Rendezvous) remain usable.
- **Queue consume vs browse**: tracing a queue must not silently consume (remove) messages from a
  production queue unless the user explicitly chose a consuming mode.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The system MUST provide an EMS transport that plugs into the common transport
  abstraction (feature 004) as an additional transport alongside Rendezvous, without modifying the
  transport-neutral record model, ledger, or UI to be EMS-specific.
- **FR-002**: Users MUST be able to configure an EMS connection with at least a server address and
  optional authentication credentials, and to start and stop it using the same connection lifecycle
  controls used for other transports.
- **FR-003**: Users MUST be able to add subscriptions to an EMS connection that target a
  destination; the system MUST support both topic (publish/subscribe) and queue (point-to-point)
  destinations, with topic as the default destination kind.
- **FR-004**: Messages received from a subscribed EMS destination MUST be delivered into the
  existing trace/ledger as records, attributed to their originating connection and destination, and
  MUST be presented using the same record table, columns, filtering, and search as other
  transports.
- **FR-005**: Each received JMS message MUST be converted into the transport-neutral field-tree
  message model such that JMS standard headers, user-defined properties, and the message body are
  preserved as named fields; the converted record MUST NOT require the proprietary TIBCO libraries
  to be read back.
- **FR-006**: The converter MUST handle all standard JMS body kinds (text, bytes, map, stream,
  object); a body kind that cannot be fully interpreted MUST still be captured as raw bytes with a
  marker rather than being dropped, and MUST NOT cause the receiving pipeline to fail.
- **FR-007**: Each received record MUST expose the core fields used for filtering/searching
  (destination/subject, timestamp, type, originating connection, sequence) consistent with how
  records from other transports expose them.
- **FR-008**: Connection and subscription failures (unreachable broker, authentication failure,
  mid-trace disconnect) MUST be reported to the user with clear, actionable messages and MUST leave
  the application stable and the trace uncorrupted.
- **FR-009**: Stopping or removing an EMS connection or subscription MUST cease delivery and release
  the underlying provider resources (sessions, consumers, connections).
- **FR-010**: The proprietary TIBCO EMS client library MUST NOT be committed to version control; it
  MUST be supplied through an external provisioning mechanism (the same pattern used for the
  Rendezvous client libraries), and CI MUST obtain it through a secured mechanism rather than from
  the repository.
- **FR-011**: The project MUST compile and the default (broker-free) test suite MUST pass when the
  proprietary EMS library is absent; EMS provider-specific behaviour MAY be gated behind an opt-in
  build/test profile that is skipped by default.
- **FR-012**: Automated tests for the EMS transport logic (connection lifecycle, subscription
  management, JMS→neutral conversion, error handling) MUST run without a live EMS broker, using an
  in-process test double for the messaging provider.
- **FR-013**: Tracing an EMS queue MUST NOT silently remove messages from the queue; the system
  MUST default to an observe-without-consuming behaviour and MUST require explicit user opt-in
  before using a consuming mode.
- **FR-014**: The EMS library and any new third-party dependencies introduced by this feature MUST
  comply with the project's licensing and supply-chain principles (Apache-2.0-compatible for
  committed/redistributed code; no new copyleft; the proprietary EMS jar externalized and pinned to
  a single declared version).
- **FR-015**: Adding the EMS transport MUST NOT change the behaviour of the existing Rendezvous
  transport or the persistence layer; an EMS connection and a Rendezvous connection MUST be able to
  coexist in the same project and feed the same trace.
- **FR-016**: When a user attempts to use an EMS connection while the provider library is not
  available at runtime, the system MUST present a clear message explaining the library must be
  provisioned and MUST keep other transports usable.

### Key Entities *(include if feature involves data)*

- **EMS connection**: A configured connection to a TIBCO EMS server (address, optional credentials,
  optional client identifier); a transport-specific implementation of the common connection
  abstraction, with the same start/stop lifecycle as other connections.
- **EMS subscription**: A subscription belonging to an EMS connection that targets a destination
  (topic or queue), optionally with a selector and a consume/observe mode; a transport-specific
  implementation of the common subscription abstraction.
- **Destination**: A JMS topic or queue identified by name; the EMS analogue of a Rendezvous
  subject for the purpose of routing received messages into the trace.
- **JMS message**: An incoming provider message comprising standard headers, user properties, and a
  typed body (text/bytes/map/stream/object); the input to the neutral-model conversion.
- **Neutral message record**: The transport-neutral field-tree record (shared with other
  transports and the persistence layer) produced by converting a JMS message; carries the core
  fields plus the preserved header/property/body field tree.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A user can create an EMS connection, subscribe to a topic, and see published messages
  appear as records in the trace — using the same connection/subscription/record experience as the
  existing transport — demonstrated end-to-end against a faked provider with no live broker.
- **SC-002**: A user can subscribe to an EMS queue and see enqueued messages as records attributed
  to that connection and queue, with the default observe-without-consuming behaviour leaving the
  queued messages intact.
- **SC-003**: 100% of received JMS messages across the standard body kinds (text, bytes, map,
  stream, object) are captured as records with their headers, properties, and body recoverable from
  the neutral field tree, with no message dropped and no pipeline failure on an uninterpretable
  body.
- **SC-004**: The complete EMS transport test suite (lifecycle, subscription, conversion, error
  handling) runs and passes with no live EMS broker present.
- **SC-005**: The project compiles and the default test suite passes with the proprietary EMS
  library absent; supplying the library via the documented external mechanism makes the EMS
  transport available, and the proprietary jar appears nowhere in the repository.
- **SC-006**: An EMS connection and a Rendezvous connection coexist in one project and both feed the
  same trace, with each record correctly attributed to its originating connection, and existing
  Rendezvous behaviour unchanged.
- **SC-007**: Every error scenario (unreachable broker, bad credentials, mid-trace disconnect,
  uninterpretable body, runtime-missing library) results in a clear user-facing message and leaves
  the application running and the trace uncorrupted, with zero crashes across the tested scenarios.

## Assumptions

- **EMS transport sits behind the feature-004 abstraction.** This feature depends on 004 (the
  common connection/subscription/transport abstraction and the transport-neutral message model)
  being in place; it adds the EMS transport additively (Principle II) and does not introduce
  EMS-specific concepts into the core record model, ledger, or UI. The neutral field-tree model is
  the same one introduced for persistence (002). Until 004 lands, the exact plug-in points cannot
  be verified.
- **Depends on 001** (Gradle build + CI + Dependabot, Java 17 toolchain) for declaring the EMS
  dependency, the externalization/provisioning mechanism, and the opt-in integration profile. Until
  001's build is authoritative, the dependency wiring and CI provisioning cannot be verified.
- **[CLARIFY] EMS client library licensing/externalization.** Assumed default: the TIBCO EMS client
  library (`tibjms.jar` and any companion jars) is **proprietary**, is **never committed**, and is
  supplied through the **same external-provisioning pattern as the Rendezvous client jars** (a
  build property pointing at a local/secured path, with CI fetching it from a secured source). The
  exact jar set, version to pin, redistribution terms, and the precise provisioning mechanism are
  the consequential decisions to confirm with the maintainer.
- **[CLARIFY] JMS↔neutral-model mapping fidelity.** Assumed default: each JMS message maps to the
  neutral field tree as — standard JMS headers and user properties become named fields; body by
  type: text → text field, bytes → raw-bytes field, map → nested named fields, stream → ordered
  fields, object → opaque raw bytes with a marker (no Java deserialization of provider objects).
  Conversion is **field-tree lossless** at this level; **byte-exact reproduction / republish of the
  original JMS wire form is out of scope** (consistent with 002). The exact header set captured and
  the object-body policy should be confirmed.
- **[CLARIFY] Broker-free testing strategy.** Assumed default: transport logic is tested against the
  **JMS API** using an **in-process non-TIBCO JMS test double (fake/mock provider)**, so the default
  suite needs neither the proprietary library nor a live broker (Principle III); provider-specific
  behaviour against the real EMS client is exercised only behind an **opt-in, environment-gated
  integration profile that is skipped by default**. Whether to use a mock vs an embeddable
  Apache-2.0 JMS broker for the in-process double, and how much integration coverage to require,
  should be confirmed.
- **Destination support** (recorded default): both topic (pub/sub) and queue (point-to-point) are
  supported, with **topic as the default** new-subscription kind to mirror today's Rendezvous
  subject-style experience.
- **Queue consume behaviour** (recorded default): queue tracing **observes without consuming** by
  default (e.g. a browse/non-destructive mode) so tracing does not drain a production queue;
  a consuming mode requires explicit user opt-in (FR-013).
- **Authentication** (recorded default): username/password authentication is supported; richer
  schemes (SSL/TLS client certificates, JAAS, token-based auth) are assumed configurable later and
  not required for the MVP.
- **Connectivity model** (recorded default): a single server address per connection for the MVP;
  fault-tolerant/load-balanced server URL lists and automatic reconnection policies are not required
  for the MVP and can be added later.
- This feature is **additive and behaviour-preserving** for existing transports and persistence; it
  introduces a new transport but no new project file format and no change to the record table's
  display semantics.

## Out of Scope

- **Publishing/sending** messages to EMS (RvSnoop is a tracing tool; this feature is receive/observe
  only). Byte-exact republish of captured messages back onto EMS is out of scope (consistent with
  002).
- **Byte-exact reproduction of the original JMS/EMS wire format** — conversion is field-tree
  lossless only.
- **Advanced JMS features** beyond basic topic/queue subscription: durable subscriptions, message
  selectors as a first-class UI feature, transactions, and acknowledgement-mode tuning are not
  required for the MVP (a default acknowledgement mode is used).
- **Fault-tolerant connection URLs, automatic reconnection policies, and connection failover**
  beyond reporting a lost connection.
- **Non-username/password authentication** (SSL/TLS mutual auth, JAAS, tokens).
- **The transport abstraction itself** (feature 004), the build/dependency wiring (feature 001),
  the persistence/neutral-model definition (feature 002), and the NATS transport (feature 006) —
  each a separate feature.
- **Bundling or redistributing the proprietary TIBCO EMS library** in any RvSnoop artifact.
