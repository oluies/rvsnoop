---

description: "Task list for TIBCO EMS Transport"
---

# Tasks: TIBCO EMS Transport

**Input**: Design documents from `specs/005-tibco-ems/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/ems-transport-contract.md,
quickstart.md. **Depends on feature 004** (the transport port + registry + shared `NeutralMessage`)
and **feature 001** (Gradle build + Java 17 toolchain + version catalog + CI) — neither is owned or
modified here.

**Tests**: Included — Principle III and FR-011/FR-012 require the **complete** EMS transport suite
(lifecycle, subscription, JMS→neutral conversion, error handling) to run and pass **without a live
EMS broker and without the proprietary TIBCO jar**, via an in-process non-TIBCO JMS test double
(SC-004). Real-provider behaviour is opt-in only.

**Organization**: Grouped by user story. US1 (topic tracing, MVP) carries the connection/subscription
machinery US2/US3 build on. US2 (queue tracing) and US3 (externalized jar / broker-free build) are
independent of each other and can proceed in parallel after US1. Natural order: P1 → then P2/P3.

**⚠ Build-environment caveat**: These are DRAFT planning artifacts authored **without** a build
environment — no Gradle, JDK 17, network, proprietary TIBCO EMS jar, or live EMS broker was
available. Tasks marked **(needs build env)** cannot be verified here and require a real
Gradle/JDK 17 environment; tasks marked **(needs broker/jar)** additionally require the provisioned
proprietary jar and/or a reachable EMS server (the opt-in `ems-integration` profile). The feature-004
port surface (method signatures, registry mechanism, `NeutralMessage` API) is **provisional** until
004 lands and is authoritative; re-check after 004 merges (research R2).

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Which user story the task belongs to (US1, US2, US3)
- Paths are relative to the repository root; existing source is under `src/main` / `src/test`. All new
  EMS/JMS-API references are confined to `src/main/org/rvsnoop/transport/ems/` (Principle II).

---

## Phase 1: Setup

**Purpose**: Add the committed/permissive build dependencies, declare the externalized proprietary
jar, and create the adapter package skeleton. All build-file work is in feature-001-owned files.

- [ ] T001 [P] Add the **JMS API** artifact (`javax.jms`/`jakarta.jms` matching the pinned EMS client namespace — research R7) to gradle/libs.versions.toml and wire it as a compile+test dependency in build.gradle.kts, pinned to a single version, Dependabot-tracked (FR-014, CONTRACT-LIB-5; research R1/R7) **(needs build env)**
- [ ] T002 [P] Add the **in-process non-TIBCO JMS test double** dependency (test scope only — embeddable Apache-2.0 broker such as ActiveMQ Artemis, or a mocking library; final choice in T011) to gradle/libs.versions.toml + build.gradle.kts, pinned, Apache-2.0-compatible (FR-012/FR-014, CONTRACT-LIB-5; research R3) **(needs build env)**
- [ ] T003 [P] Declare the **externalized proprietary EMS jar** (`tibjms.jar` + companions) via a build property pointing at a local/secured path in build.gradle.kts — runtime/integration scope only, **never committed** — mirroring the Rendezvous-jar externalization (FR-010/FR-014, CONTRACT-LIB-1; research R8) **(needs build env)**
- [ ] T004 [P] Add the opt-in, environment-gated `ems-integration` test profile/flag in build.gradle.kts, **skipped by default**, so the default build/test runs without the EMS jar or a broker (FR-011, CONTRACT-LIB-2/4/6; research R3/R8) **(needs build env)**
- [ ] T005 Create the package src/main/org/rvsnoop/transport/ems/ and src/test/org/rvsnoop/transport/ems/ (with Apache-2.0 license headers) for the adapter and its tests, plus src/test/org/rvsnoop/transport/ems/support/ for the JMS test double

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: The seams every story depends on — verify feature 004's delivered port/registry/neutral
model, stand up the broker-free JMS test double, the runtime-availability guard, and the jar-free
compile strategy. No user story can complete until T006–T011 exist.

**⚠️ CRITICAL**: T006 confirms the 004 port surface this whole feature codes against (provisional
until then, research R2). T011 (the JMS test double) gates **every** broker-free test in Phases 3–5.

- [ ] T006 Confirm feature 004's delivered transport port + registry + `NeutralMessage` API against the provisional surface assumed in plan.md/data-model.md (connect/subscribe/receive/close; registry kind registration; neutral field-tree API); record any signature deltas and re-check the contract/Constitution gate (FR-001/FR-015; research R2, CONTRACT-EMS-2) **(blocked until 004 lands)**
- [ ] T007 Implement the **jar-free compile seam**: code the adapter against the standard JMS API only, and reach the EMS-specific `ConnectionFactory` (`com.tibco.tibjms.TibjmsConnectionFactory` or JNDI) **reflectively/by configuration** so the proprietary type never lands on the compile classpath, in src/main/org/rvsnoop/transport/ems/EmsConnectionFactoryProvider.java (FR-010/FR-011, CONTRACT-CONV-7/LIB-2; research R1) **(needs build env to verify factory class/JNDI name)**
- [ ] T008 [P] Implement `EmsDestination` (name + kind enum {TOPIC, QUEUE}, default TOPIC) in src/main/org/rvsnoop/transport/ems/EmsDestination.java (FR-003; data-model)
- [ ] T009 [P] Implement `EmsConnection` config type (id, serverUrl required, optional username/password/clientId, fixed transportKind `"ems"`, bounded connect timeout) realizing 004's neutral connection, in src/main/org/rvsnoop/transport/ems/EmsConnection.java (FR-002; data-model, CONTRACT-EMS-1)
- [ ] T010 [P] Implement `EmsProviderAvailability` runtime guard (guarded `Class.forName` of the EMS factory; clear "library must be provisioned" message when absent; never throw `NoClassDefFoundError` into the UI) in src/main/org/rvsnoop/transport/ems/EmsProviderAvailability.java (FR-016; research R9, CONTRACT-ERR-4)
- [ ] T011 Implement the in-process non-TIBCO JMS test double (Connection/Session/MessageConsumer/QueueBrowser + the five Message subtypes, with injectable connect/auth/disconnect failures), in src/test/org/rvsnoop/transport/ems/support/FakeJmsProvider.java — the broker-free, jar-free harness for all Phase 3–5 tests (FR-012, CONTRACT-LIB-6; research R3) **([CLARIFY] mock vs embedded Artemis — research R3)**

**Checkpoint**: 004 port confirmed; jar-free compile seam, config/destination types, runtime guard,
and the JMS test double all exist — user-story implementation can begin.

---

## Phase 3: User Story 1 - Trace messages from an EMS topic (Priority: P1) 🎯 MVP

**Goal**: Configure an EMS connection, subscribe to a topic, and see published messages arrive as
records in the existing trace (same table/columns/filter/search as Rendezvous), with content as the
neutral field tree and core fields populated — all without a live broker or the proprietary jar.

**Independent Test**: quickstart Scenarios 1, 2, 4, 5 (topic MVP, lossless conversion, RV coexistence,
lifecycle) against the faked JMS provider.

### Tests for User Story 1 ⚠️

> Write these FIRST against the FakeJmsProvider (T011); ensure they FAIL before implementation.

- [ ] T012 [P] [US1] Connection lifecycle test (start → CONNECTED, selectable as source; stop → delivery ceases, sessions/consumers/connection released) in src/test/org/rvsnoop/transport/ems/EmsTransportTest.java (CONTRACT-EMS-1/3; FR-002/FR-009, SC-001) **(needs build env)**
- [ ] T013 [P] [US1] Topic subscription test (messages published to a subscribed topic appear as records attributed to connection+topic) in src/test/org/rvsnoop/transport/ems/EmsSubscriptionTest.java (CONTRACT-SUB-1; FR-003/FR-004, SC-001) **(needs build env)**
- [ ] T014 [P] [US1] `JmsMessageConverter` test covering all five body kinds + headers/properties + empty-body + very-large + uninterpretable body, run with the proprietary jar **absent** from the classpath (CONTRACT-CONV-1..7; FR-005/FR-006, SC-003) in src/test/org/rvsnoop/transport/ems/JmsMessageConverterTest.java **(needs build env)**
- [ ] T015 [P] [US1] Core-field population test (subject/destination, timestamp, type, originating connection, sequence) consistent with other transports, in src/test/org/rvsnoop/transport/ems/JmsMessageConverterTest.java (CONTRACT-CONV-8; FR-007) **(needs build env)**
- [ ] T016 [P] [US1] RV-coexistence test: an EMS connection (faked) and an RV connection both feed the same trace, each record attributed to its originating connection, RV behaviour unchanged, in src/test/org/rvsnoop/transport/ems/EmsCoexistenceTest.java (CONTRACT-EMS-4; FR-015, SC-006) **(needs build env)**

### Implementation for User Story 1

- [ ] T017 [US1] Implement `JmsMessageConverter` (JMS → `NeutralMessage`): standard headers → `headers` subtree, user properties → `properties` subtree (typed); body by type — text→text field, bytes→raw-bytes, map→nested fields, stream→ordered fields, object→opaque raw bytes + marker (no Java deserialization); unknown/uninterpretable→raw bytes + marker, never throws; populate core fields, in src/main/org/rvsnoop/transport/ems/JmsMessageConverter.java (FR-005/FR-006/FR-007; data-model, CONTRACT-CONV-1..8) **([CLARIFY] object-body policy + exact header set — research R4)**
- [ ] T018 [US1] Implement `EmsSubscription` (destination, optional selector, mode enum {OBSERVE, CONSUME} default OBSERVE) in src/main/org/rvsnoop/transport/ems/EmsSubscription.java; topic path attaches a live `MessageConsumer` (FR-003; data-model)
- [ ] T019 [US1] Implement `EmsTransport` connect/start (factory via T007 → Connection + `ExceptionListener` → Session(s) → `Connection.start()`; CONNECTED), topic subscribe (MessageConsumer + `MessageListener` → converter → existing event/ledger pipeline off the UI thread), and close (release consumers/sessions/connection), in src/main/org/rvsnoop/transport/ems/EmsTransport.java (FR-002/FR-004/FR-009; research R6, CONTRACT-EMS-1/3, CONTRACT-SUB-1)
- [ ] T020 [US1] Add the additive Guice binding registering `EmsTransport` under transport kind `"ems"` in 004's registry (no core/UI/RV change) in src/main/org/rvsnoop/transport/ems/EmsTransportModule.java, and contribute the module to the application's injector (FR-001/FR-015, CONTRACT-EMS-2) **(depends on T006 registry mechanism)**
- [ ] T021 [US1] Verify quickstart Scenario 1 (topic MVP), Scenario 2 (jar-free lossless conversion), Scenario 4 (RV coexistence), Scenario 5 (lifecycle/resource release) (SC-001/SC-003/SC-006) **(needs build env)**

**Checkpoint**: EMS topic tracing works end-to-end against the faked provider, broker-free and
jar-free — shippable MVP (a second transport alongside Rendezvous).

---

## Phase 4: User Story 2 - Trace messages from an EMS queue (Priority: P2)

**Goal**: Add a queue destination (topic remains the default), observe enqueued messages as records
without consuming them by default; a consuming mode requires explicit opt-in.

**Independent Test**: quickstart Scenario 3 (queue, non-destructive observe) against the faked
provider.

**Depends on**: US1 (connection/subscription machinery + converter).

### Tests for User Story 2 ⚠️

- [ ] T022 [P] [US2] Queue subscription test: enqueued messages appear as records attributed to connection+queue; topic is the default kind and queue is an explicit choice, in src/test/org/rvsnoop/transport/ems/EmsSubscriptionTest.java (CONTRACT-SUB-2/3; FR-003/FR-004, SC-002) **(needs build env)**
- [ ] T023 [P] [US2] Non-destructive-default test: a queue subscription in OBSERVE mode leaves the queue's messages **intact** (browse semantics); CONSUME mode used only on explicit opt-in, in src/test/org/rvsnoop/transport/ems/EmsQueueObserveTest.java (CONTRACT-SUB-4; FR-013, SC-002) **(needs build env)**
- [ ] T024 [P] [US2] Duplicate-subscription test: subscribing to the same destination twice on one connection is rejected with a clear message or de-duplicated (no double-delivery surprises), in src/test/org/rvsnoop/transport/ems/EmsSubscriptionTest.java (CONTRACT-SUB-5; edge case) **(needs build env)**

### Implementation for User Story 2

- [ ] T025 [US2] Extend `EmsTransport` subscribe to resolve queue destinations: QUEUE + OBSERVE → non-destructive `QueueBrowser` (default); QUEUE + CONSUME → `MessageConsumer` only on explicit opt-in, in src/main/org/rvsnoop/transport/ems/EmsTransport.java (FR-003/FR-013; research R5, CONTRACT-SUB-2/4) **([CLARIFY] queue observe semantics: browse vs non-ack consume — research R5)**
- [ ] T026 [US2] Implement duplicate-destination handling on a connection (reject-with-message or de-duplicate) in src/main/org/rvsnoop/transport/ems/EmsTransport.java (CONTRACT-SUB-5; edge case)
- [ ] T027 [US2] Verify quickstart Scenario 3 (queue traced non-destructively; topic default honoured) (SC-002) **(needs build env)**

**Checkpoint**: US1 and US2 both work independently — topic and queue tracing, queues observed
without draining production traffic.

---

## Phase 5: User Story 3 - Provide the EMS client library without committing it (Priority: P3)

**Goal**: Build and run RvSnoop with EMS support by supplying the proprietary jar externally (never
in version control); a developer without the jar still builds the project and runs the full
broker-free suite. CI provisions the jar securely for the opt-in integration stage only.

**Independent Test**: quickstart Scenarios 7 (jar-free build + broker-free suite), 8 (jar never
committed; secured CI provisioning), 9 ⚙ (real provider, opt-in).

**Depends on**: US1 (the adapter exists to be exercised); Setup T001–T004 (build wiring).

### Tests for User Story 3 ⚠️

- [ ] T028 [P] [US3] Runtime-missing-library test: with the EMS provider absent at runtime, attempting an EMS connection yields a clear "must be provisioned" message and other transports stay usable — no uncaught `NoClassDefFoundError` reaches the UI, in src/test/org/rvsnoop/transport/ems/EmsErrorHandlingTest.java (CONTRACT-ERR-4; FR-016, SC-007) **(needs build env)**
- [ ] T029 [P] [US3] Repository-inspection check: the proprietary EMS jar appears nowhere in version control (verifiable now) — assert via a build/CI check or test in src/test/org/rvsnoop/transport/ems/EmsLibraryAbsenceTest.java (CONTRACT-LIB-1; FR-010, SC-005)
- [ ] T030 [P] [US3] Default-build / broker-free-suite assertion: the complete EMS suite (lifecycle, subscription, conversion, error handling) compiles and passes with the EMS jar absent and no live broker (CONTRACT-LIB-2/6; FR-011/FR-012, SC-004/SC-005) — gate in CI default stage **(needs build env)**

### Implementation for User Story 3

- [ ] T031 [US3] Wire CI to obtain the EMS jar through a **secured** mechanism (not version control) for the `ems-integration` stage **only**; ensure absence of the secured source does not break the default build/test stages, in .github/workflows/*.yml (feature 001 files) (FR-010/FR-011, CONTRACT-LIB-4; research R8) **(needs build env)**
- [ ] T032 [US3] Verify quickstart Scenario 7 (jar-free build + broker-free suite) and Scenario 8 (jar never committed; secured CI provisioning) (SC-004/SC-005) **(needs build env)**
- [ ] T033 [US3] ⚙ Integration smoke (opt-in `ems-integration` profile): provision the EMS jar, connect to a reachable EMS server, subscribe to a real topic and queue, confirm runtime availability and tracing parity with the faked scenarios — quickstart Scenario 9; skipped by default (CONTRACT-LIB-3; FR-010, SC-005) **(needs broker/jar)**

**Checkpoint**: The proprietary jar is provisionable and never committed; the project builds and the
full suite passes without it; CI handles provisioning securely.

---

## Phase 6: Polish & Cross-Cutting Concerns

- [ ] T034 [US?] Error & stability handling for unreachable/wrong address (bounded connect timeout — no hang), authentication failure, and mid-trace disconnect via the `ExceptionListener` (clear actionable messages, stopped/error state, trace uncorrupted, no crash) in src/main/org/rvsnoop/transport/ems/EmsTransport.java, with tests in src/test/org/rvsnoop/transport/ems/EmsErrorHandlingTest.java (CONTRACT-ERR-1/2/3; FR-008, SC-007; research R6) **(needs build env)**

> Note: T034 spans US1 (topic) error paths but is grouped in Polish as a cross-cutting hardening
> task. Move the unreachable/auth/disconnect assertions earlier into US1 if SC-007 must be met at MVP.

- [ ] T035 [P] Update README/developer docs: a second EMS transport, how to provision the proprietary jar externally (never committed), the default broker-free test path, and the opt-in `ems-integration` profile (FR-010/FR-016)
- [ ] T036 [P] Update dependency/governance notes: JMS API + test double added (Apache-2.0-compatible, pinned, Dependabot-tracked); proprietary EMS jar externalized and pinned — reaffirms Principles I, IV, V (FR-014, CONTRACT-LIB-5)
- [ ] T037 Run the full quickstart.md validation (Scenarios 1–8; Scenario 9 only if the integration profile is provisioned), confirming zero crashes across all error scenarios (SC-001..SC-007) **(needs build env; Scenario 9 needs broker/jar)**

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)**: depends on feature 001's build files existing; T001–T004 are independent of each other ([P]); T005 (package skeleton) can proceed independently.
- **Foundational (Phase 2)**: depends on Setup; **T006 is blocked until feature 004 lands** and confirms the port. T011 (JMS test double) blocks all Phase 3–5 tests.
- **User Stories (Phase 3+)**: all depend on Foundational. US1 (Phase 3) is the MVP and carries the connection/subscription/converter machinery US2 and US3 build on.
- **Polish (Phase 6)**: depends on the desired user stories being complete (T034 hardens US1 paths; T037 validates the whole quickstart).

### User Story Dependencies

- **US1 (P1)**: starts after Foundational — no dependency on other stories.
- **US2 (P2)**: depends on US1 (reuses connection/subscription/converter); independent of US3.
- **US3 (P3)**: depends on US1 (an adapter to exercise) + Setup build wiring; independent of US2.

### Within Each User Story

- Tests (written against the FakeJmsProvider) MUST be written and FAIL before implementation.
- Value types (EmsDestination/EmsConnection/EmsSubscription) before the transport that uses them.
- Converter and transport before the Guice registry binding.
- Story complete (and quickstart-verified) before moving to the next priority.

### Parallel Opportunities

- **Setup**: T001, T002, T003, T004 in parallel ([P]); T005 alongside.
- **Foundational**: T008, T009, T010 in parallel ([P], different files) after T006/T007; T011 in parallel with them.
- **US1 tests**: T012–T016 in parallel ([P]) — but T014 and T015 both touch JmsMessageConverterTest.java, so serialize those two.
- **US2 tests**: T022 and T024 both touch EmsSubscriptionTest.java → serialize; T023 ([P]) is a separate file.
- **US1/US2/US3 implementation**: tasks editing EmsTransport.java (T019, T025, T026, T034) are NOT [P] among themselves.
- **After US1**, US2 and US3 can be worked in parallel by different people.
- **Polish**: T035 and T036 in parallel ([P]).

---

## Parallel Example: after US1 completes

```bash
# US2 and US3 build on US1 but not on each other:
Task: "US2 — queue browse/consume + duplicate handling (T025–T026)"
Task: "US3 — runtime-guard test, jar-absence checks, CI provisioning (T028–T031)"
```

---

## Implementation Strategy

### MVP First (User Story 1 only)

1. Complete Phase 1 (Setup) — committed deps, externalized jar declaration, opt-in profile, package skeleton.
2. Complete Phase 2 (Foundational) — **confirm the 004 port (T006)**, jar-free compile seam (T007), config/destination types, runtime guard, and the JMS test double (T011).
3. Complete Phase 3 (US1) — EMS topic tracing through 004's port, broker-free and jar-free.
4. **STOP and VALIDATE**: quickstart Scenarios 1, 2, 4, 5. Shippable: a second transport alongside Rendezvous.

### Incremental Delivery

1. Setup + Foundational → foundation ready.
2. US1 → validate S1/S2/S4/S5 → demo (MVP: topic tracing).
3. US2 → validate S3 → demo (queue tracing, non-destructive).
4. US3 → validate S7/S8 (+ S9 ⚙ if provisioned) → demo (externalized jar, broker-free build).
5. Polish → error hardening (S6), docs, governance, full quickstart.

### Parallel Team Strategy

1. Team completes Setup + Foundational together (T006 may block on 004 landing).
2. Then: Developer A → US1; once US1 lands, Developer B → US2 and Developer C → US3 in parallel.

### Highest-risk items (do early)

- **T006** — confirm feature 004's delivered port/registry/neutral-model surface (this feature is provisional against it until then; research R2). **004 MUST land before 005.**
- **T007 + T014** — the jar-free compile seam and the jar-absent conversion tests prove the proprietary jar is needed only at runtime (FR-010/FR-011, the dominant Principle I/III constraint).
- **T011** — the JMS test double gates every broker-free test; deciding mock vs embedded Artemis ([CLARIFY]) unblocks Phases 3–5.

---

## Notes

- [P] = different files, no dependencies on incomplete tasks.
- Every EMS/JMS-API reference stays inside `src/main/org/rvsnoop/transport/ems/` (and its test/support packages) so the core record model, ledger, and UI remain transport-agnostic (Principle II; FR-001).
- Tasks editing EmsTransport.java (T019, T025, T026, T034) and the two shared test files (JmsMessageConverterTest.java, EmsSubscriptionTest.java) are NOT [P] among themselves.
- **(needs build env)** tasks require Gradle/JDK 17 and cannot be verified in these DRAFT artifacts; **(needs broker/jar)** tasks (T033) additionally require the provisioned proprietary jar and a reachable EMS server (opt-in profile, skipped by default).
- **[CLARIFY]** items carried from research/spec: JMS test double mock-vs-Artemis (T011, R3), object-body policy + exact header set (T017, R4), queue observe semantics browse-vs-non-ack-consume (T025, R5), and exact EMS jar set / pinned version / provisioning mechanism (T003/T031, R8).
- Keep the app launchable throughout; the EMS adapter is additive and lands at the T020 registry binding without touching the core or the Rendezvous path (FR-015).
- This feature depends on feature 004 (transport abstraction) and feature 001 (Gradle + Java 17 + version catalog + CI).
</content>
