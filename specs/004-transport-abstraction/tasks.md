---

description: "Task list for Transport-Agnostic Messaging Core (Transport port + Rendezvous adapter)"
---

# Tasks: Transport-Agnostic Messaging Core

**Input**: Design documents from `specs/004-transport-abstraction/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/transport-port-contract.md,
quickstart.md. Depends on feature 001 (Gradle build + Java 17) for the test-source-set / TIBCO-free
test tagging. **Overlaps feature 002** on the single `NeutralMessage` model and the one-time
`rvsnoop.Record` decoupling (research R2, FR-014); **prerequisite for** features 005 (EMS) and 006
(NATS), which add adapters against this port.

**Tests**: Included — Constitution Principle III and FR-011/FR-012 require automated tests for the
port, registry, neutral `Connection`, `NeutralMessage`, and the loopback adapter that run **without a
live broker** and **without the proprietary TIBCO libraries** on the classpath. The `TibrvMessageCodec`
round-trip test (CONTRACT-CODEC-1) is the one test that **needs the TIBCO libs** and is tagged/segregated.

**Organization**: Grouped by user story (P1 → P2 → P3). US1 (capture works unchanged) is the only
shippable MVP. US2 (core decoupled from TIBCO) and US3 (pluggability) build on the Phase 2 foundation.

**Build-environment caveat**: These are DRAFT planning artifacts authored WITHOUT a build environment
(no Gradle, JDK 17, network, TIBCO jars, or broker). Tasks marked **[needs build env]** /
**[needs TIBCO libs]** / **[needs broker]** cannot be run or verified here and are flagged for execution
once that environment exists.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Which user story the task serves (US1, US2, US3); foundational/polish tasks have no label
- Paths are relative to the repository root; existing source is under `src/main` / `src/test`

---

## Phase 1: Setup

**Purpose**: Create the new package skeletons and the TIBCO-free test wiring everything else relies on.

- [ ] T001 [P] Create the transport core package src/main/org/rvsnoop/transport/ and the Rendezvous
  adapter package src/main/org/rvsnoop/transport/rv/ (Apache 2.0 license headers) per plan.md Project
  Structure
- [ ] T002 [P] Create the shared message package src/main/org/rvsnoop/message/ (Apache 2.0 headers) for
  `NeutralMessage` / `NeutralField` — coordinate ownership with the feature 002 branch BEFORE creating
  it (research R2 single-owner rule, FR-014); if 002 has already created this package, consume it
  instead of recreating
- [ ] T003 **[needs build env]** Add a TIBCO-free test classpath/source-set (or JUnit tag) in
  gradle/libs.versions.toml + build.gradle.kts (feature 001 files) so the core test suite runs with the
  proprietary TIBCO jar **absent**, and the TIBCO-dependent codec test is segregated to run only where
  the externalized jar is present (FR-011, research R8/Complexity "adapter test needs the proprietary jar")

**Checkpoint**: Packages exist; the offline test set can exclude TIBCO-dependent tests.

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Define the transport-neutral surface — the port, the neutral message model, the neutral
connection, the registry/factory/exception — and do the one-time `rvsnoop.Record` decoupling. Every
user story builds on these; no story can complete until they exist.

**⚠️ CRITICAL**: No user-story work can begin until T004–T012 exist. T005 (`NeutralMessage`) and T011
(`Record` decoupling) are the **shared merge contract with feature 002** (research R2) — land them once,
shared, never duplicated.

- [ ] T004 [P] Define the `Transport` port (connect / subscribe(subject,sink)→Subscription / publish /
  pause / resume / close) with **no** messaging-library types in its signatures, in
  src/main/org/rvsnoop/transport/Transport.java (FR-001, CONTRACT-PORT-1/2, research R1)
- [ ] T005 [P] Implement the single shared `NeutralMessage` (sendSubject/destination, replySubject,
  timestamp, sequence, connectionId, sizeInBytes, ordered `NeutralField` tree) and `NeutralField`
  (name, id, type, value, ordered children) in src/main/org/rvsnoop/message/NeutralMessage.java and
  src/main/org/rvsnoop/message/NeutralField.java — **no** `com.tibco.tibrv.*` types; this is the SAME
  model feature 002 uses (FR-003/FR-014, CONTRACT-MSG-1/2/3/4, data-model.md, research R2)
- [ ] T006 [P] Define `Subscription` (closeable handle hiding the backend's native subscription type) in
  src/main/org/rvsnoop/transport/Subscription.java (FR-001, data-model.md)
- [ ] T007 [P] Define the neutral `TransportException` wrapping backend-specific exceptions so they never
  leak to the core, preserving current error messaging, in
  src/main/org/rvsnoop/transport/TransportException.java (FR-010, CONTRACT-PORT-3)
- [ ] T008 [P] Define `TransportKind` (stable string id, e.g. "rendezvous"; registry key and persisted
  value) in src/main/org/rvsnoop/transport/TransportKind.java (FR-004/FR-015, data-model.md)
- [ ] T009 [P] Define the neutral `Connection` model (id/identity, description, subjects, transportKind,
  opaque backend-params bag — RV service/network/daemon NOT in core) in
  src/main/org/rvsnoop/transport/Connection.java (FR-004, CONTRACT-CONN-1, research R3)
- [ ] T010 Define the `TransportFactory` SPI (kind()→TransportKind, create(Connection)→Transport) and the
  `TransportRegistry` (kind→factory resolution at connect time; unknown kind → clear `TransportException`)
  in src/main/org/rvsnoop/transport/TransportFactory.java and
  src/main/org/rvsnoop/transport/TransportRegistry.java (FR-005/FR-009, CONTRACT-REG-1/3, research R4)
- [ ] T011 Decouple src/main/rvsnoop/Record.java from `com.tibco.tibrv.TibrvMsg`: wrap `NeutralMessage`
  for subject/size/detail/identity, keep identity on `sequence`; the native `TibrvMsg` for live
  republish is held by the adapter, NOT by `Record` (FR-002/FR-007/FR-016, research R2/R6, data-model.md)
  — **this is the one-time shared refactor with feature 002**
- [ ] T012 **[needs build env]** Wire the `TransportRegistry` as a Guice singleton populated by a
  `TransportFactory` multibinding in src/main/org/rvsnoop/ui/RvSnoopApplication.java — additive: a new
  backend contributes one binding, no core/UI edit (FR-005, research R4, SC-005)

**Checkpoint**: The port, neutral message/connection models, registry, and the decoupled `Record` exist
and compile with the TIBCO jar absent (CONTRACT-MSG-4). The shared 002 surface (`NeutralMessage`,
`NeutralField`, `Record` shape) is settled.

---

## Phase 3: User Story 1 - Existing Rendezvous capture works unchanged through the abstraction (Priority: P1) 🎯 MVP

**Goal**: Connect, subscribe, capture, ordering, field-tree display, filter/search, copy/paste, and
republish behave identically to today, with the Rendezvous logic invoked **only** through the
`Transport` port and confined to the adapter (FR-006/FR-016, SC-001/SC-007).

**Independent Test**: quickstart Scenarios 1, 2, and 9 — run against a Rendezvous source: messages
appear with the same subject/timestamp/size/ordering; the detail tree is identical; pause/resume/
stop/restart behave as today; republish is byte-equivalent; connect/subject failures surface as today.

**Depends on**: Phase 2 (port, `NeutralMessage`, `Connection`, registry, decoupled `Record`).

### Tests for User Story 1

- [ ] T013 [P] [US1] **[needs TIBCO libs]** `TibrvMessageCodec` round-trip test (TibrvMsg → NeutralMessage
  → TibrvMsg preserves names, ids, types, values, nested submessages, repeated names, deep nesting,
  binary values) in src/test/org/rvsnoop/transport/rv/TibrvMessageCodecTest.java — tagged TIBCO-only
  (CONTRACT-CODEC-1, CONTRACT-MSG-2, FR-008)
- [ ] T014 [P] [US1] **[needs build env]** Adapter error-path test: a simulated backend connect/subscribe/
  publish failure surfaces as a `TransportException` (no `TibrvException` escapes) in
  src/test/org/rvsnoop/transport/rv/RendezvousTransportErrorTest.java (CONTRACT-PORT-3, FR-010, SC-006)

### Implementation for User Story 1

- [ ] T015 [US1] Implement `TibrvMessageCodec` (inbound TibrvMsg → NeutralMessage walking `TibrvMsgField`,
  mirroring the existing tree walkers; outbound NeutralMessage → TibrvMsg for publish/republish) in
  src/main/org/rvsnoop/transport/rv/TibrvMessageCodec.java — the **shared bridge with feature 002**
  (FR-008, CONTRACT-CODEC-2, research R5)
- [ ] T016 [US1] Move RV-specific connection params (service/network/daemon + DEFAULT_DAEMON/NETWORK/
  SERVICE) out of the core into src/main/org/rvsnoop/transport/rv/RendezvousConnectionParams.java
  (FR-004, CONTRACT-CONN-1, research R3)
- [ ] T017 [US1] Implement `RendezvousTransport` (implements `Transport`): split the driver logic out of
  `rvsnoop.RvConnection` — `Tibrv.open/close`, `TibrvRvdTransport`, listeners, the `TibrvMsgCallback`,
  the queue/dispatcher, pause/resume; convert inbound via `TibrvMessageCodec`; retain the native
  `TibrvMsg` for byte-equivalent live republish; keep the static RV singleton/queue internal — in
  src/main/org/rvsnoop/transport/rv/RendezvousTransport.java (FR-006/FR-007/FR-013/FR-016, research
  R3/R6/R7, CONTRACT-RV-1/2, the **only** production class importing `com.tibco.tibrv.*`)
- [ ] T018 [US1] Implement `RendezvousTransportFactory` registering kind "rendezvous" in
  src/main/org/rvsnoop/transport/rv/RendezvousTransportFactory.java; add its Guice multibinding (FR-005,
  research R4)
- [ ] T019 [US1] Split src/main/rvsnoop/RvConnection.java: fold its model aspect (description, subjects,
  identity) into the neutral `Connection`; route start/stop/pause/resume and message capture through the
  `Transport`/`TransportRegistry` so the `MessageReceivedEvent` hand-off is unchanged (FR-002/FR-004,
  research R3, SC-001) — depends on T017/T018
- [ ] T020 [US1] Rewire src/main/rvsnoop/actions/PauseAllConnections.java to pause/resume through the
  `Transport` port instead of the static RV queue (FR-001/FR-013, research R7)
- [ ] T021 [US1] Update connection persistence in src/main/org/rvsnoop/Connections.java: write a
  `transport-kind` attribute; on read default to "rendezvous" when absent (legacy projects); load RV
  service/network/daemon into `RendezvousConnectionParams` (FR-004/FR-015, CONTRACT-CONN-2, research R9,
  data-model.md persistence touch-point)
- [ ] T022 [US1] Update src/main/org/rvsnoop/ui/MainFrame.java to drop direct `com.tibco.tibrv.*` imports
  and operate via `Connection`/`Transport`/`TransportRegistry` (FR-002/FR-007, SC-002)
- [ ] T023 [US1] **[needs broker]** **[needs TIBCO libs]** Validate quickstart Scenario 1 (capture +
  field tree + filter/search + copy/paste + republish unchanged), Scenario 2 (pause/resume/stop/restart),
  and Scenario 9 (connect/subject/publish error handling) (CONTRACT-RV-1/2, CONTRACT-PORT-3,
  SC-001/SC-006/SC-007)

**Checkpoint**: Rendezvous capture, lifecycle, and byte-equivalent republish work entirely through the
port — shippable MVP with the TIBCO code wrapped, not rewritten.

---

## Phase 4: User Story 2 - Core, ledger, and UI no longer depend on TIBCO Rendezvous types (Priority: P2)

**Goal**: The record model, ledger, detail rendering, and matchers/filters compile and pass tests with
the proprietary TIBCO libraries removed from the classpath, operating solely on `NeutralMessage`; every
`com.tibco.tibrv.*` reference is confined to the Rendezvous adapter (FR-002/FR-007, SC-002/SC-003/SC-004).

**Independent Test**: quickstart Scenarios 3, 4, and 5 — build/run the record-model, ledger, and
detail/matcher tests with the TIBCO libs removed and no broker; grep the production source for
`com.tibco.tibrv.` and confirm references are confined to the adapter; confirm exactly one neutral
message type exists.

**Depends on**: Phase 2 (`NeutralMessage`, decoupled `Record`). Independent of US1's adapter wiring —
the core can be decoupled before the adapter is fully wired (spec US2 rationale).

### Tests for User Story 2

- [ ] T024 [P] [US2] `NeutralMessage`/`NeutralField` tests: field-tree ordering, repeated field names,
  deep nesting, and verbatim binary values preserved; compiles/passes with the TIBCO jar absent, in
  src/test/org/rvsnoop/message/NeutralMessageTest.java (CONTRACT-MSG-1/2/4, FR-003, SC-003) — coordinate
  with feature 002 so there is one test owner for the shared model
- [ ] T025 [P] [US2] Matcher/filter test: evaluating a record through `NeutralMessage` produces the same
  matches as the current version, with no TIBCO libs, in
  src/test/org/rvsnoop/matchers/DataAccessorNeutralTest.java (FR-002, SC-001/SC-003, spec US2 scenario 3)
- [ ] T026 [P] [US2] **[needs build env]** TIBCO-free core compile/test gate: assert the record-model,
  ledger, detail, and matcher tests build and pass with the TIBCO jar removed from the test classpath
  (CONTRACT-TEST-1, FR-011, SC-003) — exercises the T003 segregated test set

### Implementation for User Story 2

- [ ] T027 [P] [US2] Render detail tree from `NeutralField` (not `TibrvMsg`/`TibrvMsgField`) in
  src/main/org/rvsnoop/RvMessageTreeNode.java and src/main/org/rvsnoop/RvFieldTreeNode.java
  (FR-002/FR-007, SC-002)
- [ ] T028 [P] [US2] Render the AE/ActiveEnterprise view from `NeutralMessage` in
  src/main/org/rvsnoop/AeMessageTreeNode.java (FR-002/FR-007, SC-002)
- [ ] T029 [P] [US2] Read message data through `NeutralMessage` in
  src/main/org/rvsnoop/matchers/DataAccessor.java (FR-002, SC-001/SC-002)
- [ ] T030 [P] [US2] Render the detail panel from `NeutralMessage` in
  src/main/rvsnoop/ui/RvDetailsPanel.java; render the ledger table via the neutral model in
  src/main/org/rvsnoop/ui/RecordLedgerTable.java (FR-002/FR-007, SC-002)
- [ ] T031 [US2] Marshal via `NeutralMessage` / the adapter codec instead of `TibrvMsg` in
  src/main/rvsnoop/Marshaller.java (FR-002/FR-008, SC-002)
- [ ] T032 [US2] Move TIBCO-typed helpers out of shared code into the adapter package: relocate
  src/main/org/rvsnoop/TibrvUtils.java into src/main/org/rvsnoop/transport/rv/ and strip TIBCO-typed
  helpers from src/main/rvsnoop/ui/UIUtils.java (FR-007, SC-002)
- [ ] T033 [US2] Decouple copy/paste from `TibrvMsg`: serialize/deserialize selections via the neutral
  model + the adapter codec in src/main/rvsnoop/RecordSelection.java and
  src/main/org/rvsnoop/actions/Paste.java; hold a neutral `Connection` list in
  src/main/org/rvsnoop/Connections.java (FR-002/FR-008, SC-002)
- [ ] T034 [US2] **[needs build env]** Grep-gate: confirm `com.tibco.tibrv.` appears only in
  src/main/org/rvsnoop/transport/rv/ (adapter + shared codec) and in 0 record-model/ledger/UI/matcher
  files — validates quickstart Scenarios 4 and 5 (CONTRACT-RV-3, CONTRACT-MSG-3, FR-007/FR-014,
  SC-002/SC-004)

**Checkpoint**: The core compiles/tests with no TIBCO libs and no broker; all `com.tibco.tibrv.*` lives
in the adapter; exactly one neutral message model exists.

---

## Phase 5: User Story 3 - A new transport backend can be added without changing the core (Priority: P3)

**Goal**: A new backend is added purely by implementing and registering the port; its messages flow into
the same neutral-model → Record → ledger pipeline as Rendezvous, with zero core/ledger/UI/RV-adapter
edits; an unknown kind errors clearly; two backends coexist without interference (FR-005/FR-009/FR-012/
FR-013, SC-005/SC-006).

**Independent Test**: quickstart Scenarios 6, 7, and 8 — register the loopback adapter under its own
kind; publish through it and confirm messages reach the ledger via the same pipeline; run loopback +
Rendezvous concurrently without interference; start a connection with an unknown kind and get a clear,
non-crashing error.

**Depends on**: Phase 2 (port, registry). Validates the seam that features 005/006 depend on, BEFORE
they exist. Broker-free and TIBCO-free.

### Tests for User Story 3

- [ ] T035 [P] [US3] `TransportRegistry` test: a declared `TransportKind` resolves to its
  `TransportFactory`; an unknown/unregistered kind yields a clear `TransportException` and does not crash
  or affect other connections, in src/test/org/rvsnoop/transport/TransportRegistryTest.java
  (CONTRACT-REG-1/3, FR-005/FR-009, SC-006)
- [ ] T036 [P] [US3] Pluggability test: register the loopback adapter under a new kind, publish a
  message, and assert it flows into the same `NeutralMessage` → Record → ledger pipeline as Rendezvous
  with **zero** edits to the core/ledger/UI/RV adapter, in
  src/test/org/rvsnoop/transport/PluggabilityTest.java (CONTRACT-REG-2, CONTRACT-TEST-2, FR-005/FR-012,
  SC-005)
- [ ] T037 [P] [US3] Coexistence test: register Rendezvous + loopback factories together (Rendezvous
  factory present without instantiating the TIBCO driver) and assert each connection uses the adapter
  for its declared kind with no shared mutable global state leaking, in
  src/test/org/rvsnoop/transport/CoexistenceTest.java (CONTRACT-REG-4, FR-013)

### Implementation for User Story 3

- [ ] T038 [P] [US3] Implement the in-memory `LoopbackTransport` (publish delivers back to its own
  subscribers as `NeutralMessage`) in src/test/org/rvsnoop/transport/LoopbackTransport.java (FR-012,
  research R8)
- [ ] T039 [P] [US3] Implement `LoopbackTransportFactory` registering the loopback kind in
  src/test/org/rvsnoop/transport/LoopbackTransportFactory.java (FR-012)
- [ ] T040 [US3] Validate quickstart Scenario 6 (add a backend without core change), Scenario 7 (two
  backends coexist), and Scenario 8 (unknown kind errors clearly, no crash) (CONTRACT-REG-2/3/4,
  CONTRACT-TEST-2, FR-005/FR-009/FR-012/FR-013, SC-005/SC-006)

**Checkpoint**: The port is proven pluggable by two independent adapters (Rendezvous + loopback);
features 005/006 can build against a validated seam.

---

## Phase 6: Polish & Cross-Cutting Concerns

**Purpose**: Cross-story validation, documentation, and the convergence sign-off with feature 002.

- [ ] T041 **[needs build env]** **[needs broker]** Run the full quickstart.md validation (Scenarios
  1–10), including the byte-equivalent live-republish check (Scenario 1 republish) and the
  legacy-project load (Scenario 10) (CONTRACT-CONN-2, FR-015/FR-016, SC-001/SC-007)
- [ ] T042 **[needs build env]** Performance check: confirm no capture-throughput or UI-responsiveness
  regression from the added per-message indirection (one virtual dispatch per connect/subscribe/publish
  + one inbound conversion) vs. the current version (SC-001, plan.md Performance Goals)
- [ ] T043 [P] Update README/developer docs: the new `Transport` port + registry, how to add a backend
  (implement `TransportFactory`, add one Guice binding), and that TIBCO is now confined to the adapter
  (SC-002/SC-005)
- [ ] T044 [P] Record the feature-002 convergence sign-off in research.md: confirm the single
  `NeutralMessage`, the shared `TibrvMessageCodec` bridge, and the one-time `Record` refactor are owned
  jointly and merged as one unit (FR-014, research R2 convergence contract, SC-004)
- [ ] T045 Update dependency/governance notes: zero new dependencies; the proprietary TIBCO surface is
  reduced from ~15 files to the adapter only — reaffirms Principles I, II, and V (SC-002)

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: No dependencies — can start immediately.
- **Foundational (Phase 2)**: Depends on Setup — **BLOCKS all user stories**. T012 (Guice wiring) and
  T003 (test set) need the build env.
- **User Stories (Phase 3–5)**: All depend on Phase 2.
  - **US1 (P1)** and **US2 (P2)** are largely independent: US2 decouples the core/UI onto `NeutralMessage`
    while US1 wires the adapter. They touch mostly different files (US1: adapter + RvConnection/
    PauseAllConnections/MainFrame/Connections; US2: tree nodes, matcher, detail/table, marshaller,
    selection/paste). They can proceed in parallel after Phase 2.
  - **US3 (P3)** depends only on the port + registry (Phase 2); independent of US1's adapter and US2's
    UI decoupling. It needs neither broker nor TIBCO libs and can start as soon as Phase 2 lands.
- **Polish (Phase 6)**: Depends on the user stories being complete (T041/T042 need US1; T044 needs the
  shared model from Phase 2 settled with 002).

### Cross-feature ordering (with 002)

- **Recommended landing order**: 004 defines the port + `NeutralMessage` + the `TibrvMessageCodec` bridge
  (T004–T011, T015); feature 002 consumes them for persistence. The shared surface (`NeutralMessage`,
  `NeutralField`, the codec, `Record`'s new shape) is the explicit merge contract (research R2).
- If 002 lands `NeutralMessage`/`Record` first, T002/T005/T011 **consume** the existing artifacts rather
  than recreating them — never ship a second neutral model (FR-014, SC-004).

### Within Each User Story

- Tests are written FIRST and expected to FAIL before implementation (Phase 3 T013/T014; Phase 4
  T024–T026; Phase 5 T035–T037).
- Codec (T015) before `RendezvousTransport` (T017) before `RvConnection` split (T019).
- Loopback adapter (T038/T039) before the registry/pluggability/coexistence tests can pass (T035–T037).
- Story complete before moving to the next priority (P1 → P2 → P3) when staffed by one developer.

### Parallel Opportunities

- **Setup**: T001 and T002 in parallel; T003 needs the build env.
- **Foundational**: T004–T009 are independent new files ([P]); T010 depends on T004 (factory/registry
  reference the port); T011 depends on T005; T012 depends on T010.
- **US1**: T013 and T014 ([P], different test files); implementation T015→T017→T019 is a serial chain
  (codec → adapter → connection split); T016/T018/T020/T021/T022 touch distinct files and parallelize
  around that chain.
- **US2**: T024/T025/T026 tests in parallel; T027/T028/T029/T030 touch distinct rendering/matcher files
  ([P]); T031/T032/T033 are file-distinct but T033 also edits `Connections.java` — serialize T033 with
  T021 if both run.
- **US3**: T035/T036/T037 tests in parallel; T038/T039 in parallel; T040 after them.
- **After Phase 2, US1 / US2 / US3 can be worked in parallel** by three developers.
- **Polish**: T043/T044 in parallel.

---

## Parallel Example: after Phase 2 completes

```bash
# US1, US2, US3 build on the Phase 2 foundation but not on each other:
Task: "US1 — Rendezvous adapter: codec + RendezvousTransport + RvConnection split (T015–T019)"
Task: "US2 — decouple core/UI/matchers onto NeutralMessage (T027–T034)"
Task: "US3 — loopback adapter + registry/pluggability/coexistence tests (T035–T040)"
```

---

## Implementation Strategy

### MVP First (User Story 1)

1. Phase 1 Setup + Phase 2 Foundational (port, `NeutralMessage`, neutral `Connection`, registry,
   one-time `Record` decoupling) — coordinate the shared model with the 002 branch FIRST.
2. US1 — wrap the TIBCO RV code behind `RendezvousTransport`, route capture/lifecycle/republish through
   the port.
3. **STOP and VALIDATE**: quickstart Scenarios 1, 2, 9 — capture, lifecycle, and byte-equivalent
   republish unchanged. Shippable MVP.

### Incremental Delivery

1. Setup + Foundational → foundation ready.
2. US1 (MVP) → validate S1/S2/S9 → demo (Rendezvous works through the port, byte-equivalent republish).
3. US2 (core/UI decoupled from TIBCO) → validate S3/S4/S5 (TIBCO-free core build, confinement, one model).
4. US3 (pluggability via loopback) → validate S6/S7/S8 (add a backend, coexistence, unknown-kind error).
5. Polish → full quickstart, perf check, docs, 002 convergence sign-off, governance notes.

### Parallel Team Strategy

After Phase 2: Developer A → US1 (Rendezvous adapter), Developer B → US2 (core/UI decoupling), Developer
C → US3 (loopback + pluggability tests). US3's tests give the earliest broker-free, TIBCO-free signal
that the port surface is right before 005/006 depend on it.

### Highest-risk items (do early)

- **T002/T005/T011** — the shared `NeutralMessage` + one-time `Record` decoupling: the dominant 002↔004
  convergence risk (research R2). Settle ownership with the 002 branch before anything else.
- **T015/T017** — `TibrvMessageCodec` + `RendezvousTransport` splitting `RvConnection` into model +
  driver, keeping the native message for byte-equivalent republish (research R3/R6) — largest blast
  radius and the FR-016/SC-007 risk.
- **T036** — the loopback pluggability proof (SC-005): de-risks the port surface that 005/006 inherit.

---

## Notes

- [P] = different files, no dependencies on incomplete tasks.
- Tasks editing the same file are NOT [P] among themselves (e.g. T021 and T033 both touch
  `Connections.java`; the codec→adapter→connection chain T015→T017→T019).
- This is a **behaviour-preserving refactor** (FR-006): the TIBCO RV integration is **wrapped, not
  rewritten**. Keep the app launchable throughout; the RvConnection→Transport switch lands at T017–T019.
- `com.tibco.tibrv.*` MUST end up only in src/main/org/rvsnoop/transport/rv/ (adapter + shared codec);
  T034 is the grep gate proving SC-002.
- There is exactly **one** `NeutralMessage` (SC-004); never create a second/competing model — consume
  feature 002's if it lands first (FR-014).
- **[needs build env] / [needs TIBCO libs] / [needs broker]** tasks cannot be run or verified in the
  current DRAFT-planning environment and are deferred to a real build/CI environment.
