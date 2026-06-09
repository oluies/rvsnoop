# Feature Specification: Transport-Agnostic Messaging Core

**Feature Branch**: `004-transport-abstraction`

**Created**: 2026-06-09

**Status**: Draft

**Input**: User description: "Refactor the Rendezvous-specific code behind a common transport abstraction so backends (Rendezvous now; EMS, NATS later) are pluggable (constitution Principle II). Introduce a Transport/MessageBus port (connect/subscribe/publish/close), a neutral connection model generalizing rvsnoop.RvConnection, and a transport-neutral message model that ALIGNS WITH / SHARES feature 002's NeutralMessage (do not duplicate it). Decouple rvsnoop.Record and the ledger/UI from com.tibco.tibrv.* (~15 files). Implement a RendezvousTransport adapter that wraps the existing TIBCO RV code with NO behaviour change. This is a large architectural change; the KEY risk to flag is coordination/overlap with feature 002 (which already decouples Record from TibrvMsg and defines NeutralMessage) — the two must converge, not conflict."

## Clarifications

### Session 2026-06-09

- Q: Is this refactor allowed to change any user-visible behaviour of the existing Rendezvous capture path? → A: No — this is a behaviour-preserving refactor. The Rendezvous backend wrapped by the new adapter must connect, subscribe, capture, display, and republish exactly as it does today; no observable behaviour change is permitted.
- Q: Should this feature define its own neutral message model, or share feature 002's `NeutralMessage`? → A: Share. There is exactly ONE transport-neutral message model across the codebase. Whichever of 002/004 lands first defines it; the other consumes it. The model lives in the transport-agnostic core and depends on no specific messaging library.
- Q: How should a transport backend be selected/registered for a given connection? → A: Each connection declares its transport kind (e.g. "rendezvous"); the application resolves the matching transport adapter from a registry of available backends at connect time. New backends register without changes to the core or the UI (additive, per Constitution Principle II).
- Q: Are EMS and NATS backends delivered by this feature? → A: No. This feature delivers the abstraction plus the Rendezvous adapter (proving the seam). EMS (005) and NATS (006) are separate features that add adapters against this port.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Existing Rendezvous capture works unchanged through the abstraction (Priority: P1) 🎯 MVP

A user opens RvSnoop, configures a Rendezvous connection, starts it, and watches messages stream
into the record ledger exactly as they do today. They inspect a message's field tree, filter and
search the trace, copy/paste a record, and republish a captured message — all behaving identically
to the current version. Internally the Rendezvous code now runs behind a new transport abstraction,
but the user perceives no difference.

**Why this priority**: This is the whole point and the only shippable outcome. The refactor has
value only if it preserves the existing Rendezvous experience with zero regressions while moving
the TIBCO-specific code behind a port. If capture, display, filter, or republish change in any
observable way, the feature has failed regardless of how clean the new seam is.

**Independent Test**: Run the application against a Rendezvous source, configure and start a
connection, capture a set of messages, and confirm: messages appear in the ledger; the detail
panel shows the full field tree; filter/search/copy/paste work; and republishing a captured
message produces the same on-bus result as the current version — with the Rendezvous logic invoked
solely through the new transport port.

**Acceptance Scenarios**:

1. **Given** a configured Rendezvous connection, **When** the user starts it and messages arrive,
   **Then** records appear in the ledger with the same subject, timestamp, size, and ordering as
   the current version.
2. **Given** a captured Rendezvous message, **When** the user opens its detail view, **Then** the
   complete field tree (names, types, values, nesting) is displayed identically to today.
3. **Given** an active connection, **When** the user pauses, resumes, stops, and restarts it,
   **Then** the connection lifecycle behaves exactly as in the current version.
4. **Given** a captured message, **When** the user republishes it, **Then** the message is sent on
   the Rendezvous bus with the same content and subject as the current version.
5. **Given** the running application, **When** the Rendezvous capture path executes, **Then** the
   record model, ledger, and UI invoke messaging only through the transport abstraction and never
   reference TIBCO Rendezvous types directly.

---

### User Story 2 - Core, ledger, and UI no longer depend on TIBCO Rendezvous types (Priority: P2)

A developer builds and tests the record model, the ledger, the record-detail rendering, and the
matchers/filters without the proprietary TIBCO Rendezvous libraries on the compile or test
classpath. The transport-neutral message model carries everything these layers need (subject,
timestamp, sequence, originating connection, and the full field tree), so they compile and pass
their tests using only the neutral model.

**Why this priority**: This is the structural payoff (Constitution Principle II): the
record/ledger/UI core becomes transport-agnostic and testable without a proprietary dependency or a
live broker (Principle III). It is separable from US1 — the seam can exist and the core can be
decoupled even before the Rendezvous adapter is fully wired — but it depends on the neutral model
existing, so it sits below the working-capture MVP.

**Independent Test**: Compile and run the record-model, ledger, and detail/matcher tests with the
TIBCO Rendezvous libraries removed from the test classpath; confirm they build and pass against the
neutral message model alone.

**Acceptance Scenarios**:

1. **Given** the decoupled core, **When** the record model, ledger, and UI rendering are compiled,
   **Then** none of them reference `com.tibco.tibrv.*` types.
2. **Given** the neutral message model, **When** the detail panel renders a message, **Then** it
   displays the full field tree from the neutral model without consulting any TIBCO type.
3. **Given** the matcher/filter logic, **When** it evaluates a record, **Then** it reads message
   data through the neutral model and produces the same matches as the current version.
4. **Given** the test suite for the core, **When** it runs without the TIBCO libraries and without a
   live broker, **Then** it builds and passes.

---

### User Story 3 - A new transport backend can be added without changing the core (Priority: P3)

A developer adds a new messaging backend by writing a transport adapter that implements the common
port (connect / subscribe / publish / close) and registering it under a transport kind. The new
backend becomes usable for connections that declare that kind, with no changes to the record model,
ledger, UI, or the other adapters.

**Why this priority**: This proves the abstraction is genuinely pluggable and is the prerequisite
that features 005 (EMS) and 006 (NATS) build on. It is validated within this feature by the
Rendezvous adapter plus a minimal in-memory/loopback test adapter; the real EMS/NATS backends are
out of scope here.

**Independent Test**: Provide a minimal test transport adapter (e.g. an in-memory loopback) that
implements the port and registers under its own kind; configure a connection of that kind, publish
through it, and confirm messages flow into the same neutral model, record, and ledger pipeline as
Rendezvous — with no edits to the core or to the Rendezvous adapter.

**Acceptance Scenarios**:

1. **Given** the transport port and registry, **When** a new adapter is registered under a new
   transport kind, **Then** connections of that kind resolve to it at connect time with no core or
   UI changes.
2. **Given** a registered test adapter, **When** a connection of its kind captures a message,
   **Then** the message reaches the ledger through the same neutral-model pipeline as Rendezvous.
3. **Given** two adapters registered (Rendezvous + test), **When** the application runs, **Then**
   each connection uses the adapter matching its declared transport kind, independently.
4. **Given** an unknown or unregistered transport kind on a connection, **When** the user starts it,
   **Then** the application reports a clear, actionable error and does not crash.

---

### Edge Cases

- **Unregistered transport kind**: a connection whose declared kind has no registered adapter
  surfaces a clear error at connect time; other connections are unaffected.
- **Backend connect failure**: a transport that fails to connect (host unreachable, daemon down)
  reports the failure through the same error path the current Rendezvous code uses; no crash.
- **Subscribe to an invalid subject/destination**: an illegal subject pattern is rejected with the
  same behaviour as today, surfaced through the port rather than as a raw TIBCO exception.
- **Message a backend cannot represent**: a republish/publish of a message whose shape the target
  backend cannot express fails with a clear error rather than silently dropping or corrupting it.
- **Field tree with deep nesting / repeated field names / binary values**: the neutral model
  preserves these exactly so the detail view and matchers behave as today.
- **Concurrent message arrival during connect/close**: messages arriving while a connection is
  starting or stopping are handled with the same semantics as the current version (no loss of
  acknowledged records, no corruption).
- **Two backends loaded at once**: Rendezvous and another adapter active simultaneously do not
  interfere (no shared mutable global state leaking between them).
- **Legacy project / saved connections**: existing saved connections (which predate an explicit
  transport kind) load and default to the Rendezvous kind, preserving current behaviour.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The system MUST define a single transport abstraction (a port) exposing the lifecycle
  operations connect, subscribe, publish, and close, through which all messaging is performed.
- **FR-002**: The record model, the record ledger, and the message-display/matcher/filter UI MUST
  NOT depend on any specific messaging library; they MUST operate solely on the transport-neutral
  message model and the transport abstraction.
- **FR-003**: A single transport-neutral message model MUST carry everything the core needs:
  subject/destination, timestamp, sequence, originating connection, send/reply subject, size, and
  the complete message field tree (each field's name, type, value, and nesting). This model MUST be
  the SAME model used by feature 002 (NeutralMessage) — exactly one such model exists in the
  codebase; this feature MUST NOT introduce a duplicate or competing neutral message type.
- **FR-004**: The connection model MUST be generalized so that a connection is transport-neutral and
  declares which transport kind it uses; the Rendezvous-specific connection details MUST live with
  the Rendezvous adapter, not in the core connection abstraction.
- **FR-005**: A registry MUST resolve a connection's declared transport kind to a matching transport
  adapter at connect time. Registering a new adapter MUST require no changes to the core, the
  ledger, the UI, or other adapters (additive extension, per Constitution Principle II).
- **FR-006**: A Rendezvous transport adapter MUST wrap the existing TIBCO Rendezvous code and
  preserve its behaviour with NO observable change to connect, subscribe, capture, display, filter,
  copy/paste, or republish.
- **FR-007**: All references to `com.tibco.tibrv.*` MUST be confined to the Rendezvous adapter (and
  any unavoidable serialization bridge it shares with feature 002); no other production code,
  including the record model, ledger, and UI, may reference those types.
- **FR-008**: Conversion between a backend's native message form and the neutral message model MUST
  be performed by the adapter (inbound: native → neutral; outbound/republish: neutral → native),
  keeping the conversion knowledge with the backend.
- **FR-009**: Starting a connection whose declared transport kind has no registered adapter MUST
  produce a clear, actionable error and MUST NOT crash the application or affect other connections.
- **FR-010**: A backend connect/subscribe/publish failure MUST be reported through the abstraction
  in a way that preserves the current Rendezvous error-reporting behaviour (same user-visible
  messaging and error handling), rather than leaking backend-specific exception types to the core.
- **FR-011**: The transport abstraction, the neutral message model, the generalized connection
  model, and the registry MUST have automated tests that run WITHOUT a live broker and WITHOUT the
  proprietary TIBCO libraries on the classpath (Constitution Principle III).
- **FR-012**: The feature MUST provide a minimal non-Rendezvous test transport adapter (e.g. an
  in-memory loopback) used to demonstrate, in tests, that a new backend can be added purely by
  implementing and registering the port — with no core, ledger, UI, or Rendezvous-adapter changes.
- **FR-013**: Multiple transport adapters MUST be able to coexist at runtime without interfering
  with one another (no shared mutable global state that leaks between backends); each connection
  uses only the adapter matching its declared kind.
- **FR-014**: This feature MUST converge with feature 002 on the neutral message model: whichever of
  002/004 lands first defines the single NeutralMessage; the other consumes it. The two features
  MUST NOT each ship a separate neutral message model.
- **FR-015**: Existing saved connections that predate an explicit transport-kind attribute MUST load
  and default to the Rendezvous kind so current projects continue to work unchanged.
- **FR-016**: The refactor MUST preserve byte-equivalent republish behaviour for the Rendezvous
  backend — a captured Rendezvous message republished through the adapter MUST produce the same
  on-bus result as the current version. (For the Rendezvous adapter, the round-trip is internal and
  retains the native form; the field-tree-only limitation noted in feature 002 applies to *stored*
  projects, not to live in-session republish.)

### Key Entities *(include if feature involves data)*

- **Transport (MessageBus port)**: The abstraction every backend implements — connect, subscribe,
  publish, close — through which all messaging flows. Backend-agnostic; no messaging-library types
  in its surface.
- **Transport registry**: Maps a transport kind to an available transport adapter and resolves the
  adapter for a connection at connect time. New backends register here without core changes.
- **Connection (neutral)**: A transport-neutral connection definition that declares its transport
  kind plus the parameters that kind needs; generalizes today's `RvConnection`. The
  Rendezvous-specific parameters belong to the Rendezvous adapter.
- **NeutralMessage**: The single transport-neutral message model (shared with feature 002): core
  fields (subject/destination, timestamp, sequence, originating connection, send/reply, size) plus
  the complete field tree. Carries no TIBCO types.
- **Record**: A captured message in the trace; decoupled from `com.tibco.tibrv.TibrvMsg` to wrap the
  NeutralMessage instead.
- **Rendezvous transport adapter**: The backend that wraps the existing TIBCO Rendezvous code,
  converts native ↔ neutral, and preserves all current behaviour.
- **Test transport adapter**: A minimal in-memory/loopback backend used in tests to prove pluggability.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: 100% of the current user-visible Rendezvous behaviours — connect, subscribe, capture,
  ordering, field-tree display, filter/search, copy/paste, and republish — behave identically after
  the refactor, with zero observed regressions across the test pass.
- **SC-002**: The record model, the ledger, and the message-display/matcher/filter UI reference zero
  TIBCO Rendezvous types; all `com.tibco.tibrv.*` references are confined to the Rendezvous adapter
  (and its shared serialization bridge), reducing the TIBCO-touching file set from the current ~15
  files to the adapter only.
- **SC-003**: The core (transport port, neutral message model, neutral connection, registry, record,
  ledger, matchers) compiles and its tests pass with the proprietary TIBCO libraries removed from
  the test classpath and with no live broker running.
- **SC-004**: Exactly one transport-neutral message model exists in the codebase; a search finds no
  second/duplicate neutral message type, and it is the same model feature 002 uses.
- **SC-005**: A new transport backend is added in tests by implementing and registering the port
  alone, with zero lines changed in the core, the ledger, the UI, or the Rendezvous adapter — and
  its messages flow into the ledger through the same pipeline as Rendezvous.
- **SC-006**: Starting a connection with an unknown transport kind yields a clear error in 100% of
  cases and never crashes the application or disrupts other connections.
- **SC-007**: A captured Rendezvous message republished through the adapter produces an on-bus result
  identical to the current version (byte-equivalent for the Rendezvous path).

## Assumptions

- **Single neutral message model shared with 002** (confirmed in clarification): there is exactly
  one transport-neutral message model (`NeutralMessage`), living in the transport-agnostic core and
  depending on no messaging library. Whichever of 002/004 lands first owns its definition; the other
  consumes it. ⚠ **[CLARIFY] This is the dominant risk for this feature.** 002 and 004 BOTH decouple
  `rvsnoop.Record` from `TibrvMsg` and BOTH introduce a neutral message model; if they are
  implemented independently they will conflict. The required convergence: (a) agree a landing order
  (recommended default: 004's transport core defines the port and the NeutralMessage, 002's
  persistence consumes it), (b) ensure the `Record`-decoupling refactor is done ONCE and shared, and
  (c) ensure the neutral model satisfies BOTH the live-capture needs here and the lossless-storage
  needs of 002 (field-tree level). The two teams/branches MUST coordinate the merge of this shared
  surface.
- **[CLARIFY] Republish vs. lossless-storage scope boundary**: feature 002 states byte-exact
  reproduction of the original wire format is out of scope for *stored* projects (field-tree-level
  losslessness only). This feature requires byte-equivalent *live* republish for Rendezvous (FR-016).
  These are not in conflict — live republish keeps the native message in memory; the field-tree-only
  limitation applies to messages reconstructed from a saved project. Planning MUST confirm the
  neutral model does not force the live path through a lossy field-tree round-trip and thereby break
  republish.
- **Transport selection** (confirmed in clarification): each connection declares a transport kind;
  a registry resolves the adapter at connect time; backends register additively. The default kind
  for connections lacking an explicit kind is Rendezvous (FR-015), preserving existing projects.
- **Behaviour-preserving refactor** (confirmed in clarification): no user-visible change to the
  Rendezvous experience is permitted. The Rendezvous adapter wraps the *existing* TIBCO code; this
  feature does not rewrite the RV integration, only relocate it behind the port.
- **TIBCO library names**: the proprietary types are `com.tibco.tibrv.*` (e.g. `TibrvMsg`,
  `TibrvMsgField`, `TibrvListener`, `TibrvMsgCallback`). They are currently referenced in ~15 source
  files: `rvsnoop.Record`, `rvsnoop.RvConnection`, `rvsnoop.Marshaller`, `rvsnoop.RecordSelection`,
  `org.rvsnoop.TibrvUtils`, `org.rvsnoop.RvMessageTreeNode`, `org.rvsnoop.RvFieldTreeNode`,
  `org.rvsnoop.AeMessageTreeNode`, `org.rvsnoop.matchers.DataAccessor`,
  `org.rvsnoop.ui.MainFrame`, `org.rvsnoop.ui.RecordLedgerTable`, `rvsnoop.ui.RvDetailsPanel`,
  `rvsnoop.ui.UIUtils`, `rvsnoop.actions.PauseAllConnections`, `org.rvsnoop.actions.Paste`. After
  this feature these references must be confined to the Rendezvous adapter and its shared bridge.
- **DI / wiring**: the existing Guice dependency-injection setup wires the transport registry and
  available adapters; adding a backend means contributing an adapter binding (additive). This is the
  assumed mechanism; planning may select another, but it must remain additive per Principle II.
- **EMS (005) and NATS (006) are out of scope here**; this feature only delivers the abstraction and
  the Rendezvous adapter (plus a test adapter). 005 and 006 depend on this feature landing.
- **Build dependency**: like 002, this feature assumes the Gradle build (001) and the Java-17
  toolchain are authoritative; the proprietary TIBCO jar remains externalized (never committed) per
  Constitution Principle I. These DRAFT artifacts are authored without a build environment and are
  unverified.

## Out of Scope

- Adding the TIBCO EMS backend (feature 005) and the NATS backend (feature 006). This feature
  delivers only the abstraction and the Rendezvous adapter, validated by a minimal test adapter.
- Any change to the user-visible Rendezvous behaviour (capture, display, filter, republish). This is
  a behaviour-preserving refactor.
- Rewriting or modernizing the underlying TIBCO Rendezvous integration logic; it is wrapped as-is.
- Defining a second/alternative neutral message model — there is exactly one, shared with 002.
- Project persistence and the on-disk format (feature 002), beyond converging on the shared neutral
  message model.
- The Gradle build migration (001) and dependency upgrades (003), which are separate features.
- New cross-transport features (e.g. bridging messages between backends, protocol translation
  between EMS/NATS/RV) beyond the common connect/subscribe/publish/close port.
