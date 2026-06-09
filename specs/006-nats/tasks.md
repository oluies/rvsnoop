---

description: "Task list for NATS Transport (adapter behind feature-004)"
---

# Tasks: NATS Transport

**Input**: Design documents from `specs/006-nats/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/nats-transport-contract.md,
quickstart.md. **Depends on feature 004** (the `Transport` port, the transport registry, the neutral
connection model, and the shared `NeutralMessage` incl. a raw-bytes leaf — research R1) and on
**feature 001** (Gradle build + version catalog + Java 17 + offline CI) for declaring the jnats
dependency. Persistence rides on **feature 002** (the project store) for connection/subscription and
record round-trip.

**Tests**: Included — Constitution Principle III and FR-019/SC-005 require automated tests for subject
mapping, wildcard matching, message→neutral conversion (binary/empty/multi-header/reply-to), config
validation, auth-mode selection, and lifecycle, all runnable **without a live NATS server** (mock
client seam by default; opt-in in-process server skipped by default).

**Organization**: Grouped by user story. US1 (capture) is the MVP. US2 (configure/persist) and US3
(resilient lifecycle) build on US1's adapter + client seam but are independent of each other and can
proceed in parallel after US1. Natural order: P1 → then P2/P3.

> ⚠ **Authoring note**: These are DRAFT planning artifacts authored WITHOUT a build environment (no
> Gradle, JDK 17, network, jnats jar, or NATS server) and before features 004/002/001 have landed.
> Tasks marked **(build-env)** require a real Gradle/JDK-17 build to compile, resolve dependencies, or
> run; tasks marked **(broker / opt-in)** require an in-process NATS server and are skipped by default.
> All such claims are **unverified** until those environments and prerequisite features exist.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks)
- **[Story]**: Which user story the task belongs to (US1/US2/US3); omitted for Setup/Foundational/Polish
- Paths are relative to the repository root; existing source is under `src/main` / `src/test`; the new
  adapter lives in `org.rvsnoop.transport.nats` (parallels feature 005's `org.rvsnoop.transport.ems`)

---

## Phase 1: Setup

**Purpose**: Add the dependency and the new package skeleton.

- [ ] T001 **(build-env)** Add `io.nats:jnats` (Apache-2.0, pure-Java, single pinned version — research R6, verify latest) to gradle/libs.versions.toml and wire it into build.gradle.kts (feature 001 files); confirm it resolves and loads on the Java 17 toolchain (FR-018; CONTRACT-NATS-DEP-1/2; SC-006)
- [ ] T002 [P] Create the package src/main/org/rvsnoop/transport/nats/ (Apache-2.0 file headers) for the adapter, config, converter, subjects, factory, and Guice module classes
- [ ] T003 [P] Create the test package src/test/org/rvsnoop/transport/nats/ (Apache-2.0 file headers) for the offline unit tests and the opt-in integration test
- [ ] T004 **(build-env, gate)** Evaluate an Apache-2.0 + Java-17 in-process/embeddable NATS server harness (candidate `io.nats:jnats-server-runner` — research R5) and, if it qualifies, add it as a pinned dev/test-scoped dependency in gradle/libs.versions.toml + build.gradle.kts; if none qualifies, record the fallback to **mock-only** tests in research.md (FR-018/FR-019; CONTRACT-NATS-DEP-1, CONTRACT-NATS-TEST-2; SC-005/SC-006)

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: Reconcile against the consumed feature-004 surface, then stand up the client seam, the
config/subscription types, the subject matcher, and the message converter — everything all three
stories build on.

**⚠️ CRITICAL**: No user story can complete until T005–T011 exist. T005 (the 004 reconciliation gate)
and T006 (the raw-bytes-leaf gate) are blocking go/no-go checks that shape every later task.

- [ ] T005 **(gate; depends on feature 004)** Reconcile against the feature-004 surface: confirm the exact `Transport` port signature (connect/subscribe/publish/close), the registry registration mechanism, the neutral connection model, and the common connection-state model; record any deltas in research.md (R3, R7). If the 004 port differs from the planned surface, only the thin adapter classes change (plan Complexity Tracking; FR-001, FR-011)
- [ ] T006 **(gate; depends on features 004/002)** Confirm the shared `NeutralMessage` permits a single **raw-bytes leaf** and **string / string-list** fields, and that the record detail view renders bytes (hex/text) without mangling; if it lacks a raw-bytes leaf, coordinate a small **additive** extension once with 004/002 (do NOT duplicate the neutral model) — research R1 (FR-009/FR-010; CONTRACT-NATS-MSG-2; SC-002)
- [ ] T007 Define `NatsAuthMode` enum (`ANONYMOUS` | `USER_PASSWORD` | `TOKEN` | `CREDS_FILE`) in src/main/org/rvsnoop/transport/nats/NatsAuthMode.java per data-model.md (FR-003)
- [ ] T008 [P] Implement `NatsSubjects` (subject validation + local NATS wildcard matcher: `*` = exactly one token, `>` = one-or-more trailing tokens only as final token, reject empty tokens / non-tail `>`) in src/main/org/rvsnoop/transport/nats/NatsSubjects.java — research R2 (FR-006, FR-014; CONTRACT-NATS-SUBJ-1/2/3/4/6; SC-003)
- [ ] T009 [P] Implement `NatsClientFactory` seam over the jnats `Connection`/dispatcher (mockable for offline tests; production impl wraps jnats) in src/main/org/rvsnoop/transport/nats/NatsClientFactory.java — research R5 (FR-019; CONTRACT-NATS-TEST-1)
- [ ] T010 Implement `NatsConnectionConfig` (transportKind=`"nats"`, name, serverUrls ≥1, authMode + credential fields, tlsEnabled, reconnectionPolicy, subscriptions) and `NatsSubscriptionConfig` (subject, optional queueGroup, runtime active) with validation rules, in src/main/org/rvsnoop/transport/nats/NatsConnectionConfig.java and src/main/org/rvsnoop/transport/nats/NatsSubscription.java, specializing the feature-004 neutral connection model — data-model.md (FR-002/003/004/005/007/014)
- [ ] T011 Implement `NatsMessageConverter`: NATS msg → shared `NeutralMessage` — concrete delivery subject, single raw-bytes payload leaf, headers as named string/string-list fields, reply-to when present, and envelope (timestamp, originating connection, sequence); **no** structural body parsing, in src/main/org/rvsnoop/transport/nats/NatsMessageConverter.java — research R1, data-model.md (FR-008/009/010; CONTRACT-NATS-MSG-1/2; SC-002)

**Checkpoint**: 004/002 surfaces reconciled; client seam, config/subscription types, subject matcher, and converter exist; user-story work can begin.

---

## Phase 3: User Story 1 - Capture messages from a NATS subject (Priority: P1) 🎯 MVP

**Goal**: Configure a NATS connection, subscribe to subjects (incl. wildcards), and see published
messages appear as records in the shared trace — same record table, filter, search, and persistence
as other transports.

**Independent Test**: quickstart Scenarios 1–5 (capture, wildcards, stop subscription, filter/search,
payload-fidelity edge cases) via the mock client seam — no live server.

### Tests for User Story 1

- [ ] T012 [P] [US1] `NatsSubjectsTest` — wildcard match correctness across the tested subject set (`foo.*` matches `foo.a`/`foo.b` not `foo.a.b`; `foo.>` matches `foo.a.b`/`foo.a`; reject `>` not in tail position and empty tokens) with **zero** false matches/misses, in src/test/org/rvsnoop/transport/nats/NatsSubjectsTest.java (CONTRACT-NATS-SUBJ-2/3/4/6; FR-006; SC-003)
- [ ] T013 [P] [US1] `NatsMessageConverterTest` — conversion preserves subject + raw payload bytes; binary payload byte-for-byte (no truncation/mangling); empty payload not dropped; no-headers and multi-valued headers; reply-to recorded, in src/test/org/rvsnoop/transport/nats/NatsMessageConverterTest.java (CONTRACT-NATS-MSG-1/2/3/4/5/6; FR-009/010; SC-002)
- [ ] T014 [P] [US1] `NatsTransportLifecycleTest` (subscribe/deliver slice) — via the mock seam, a published message on a subscribed subject delivers a `NeutralMessage` record; stopping/removing a subscription produces no further records; overlapping subscriptions yield one record per delivery received and do not corrupt the trace, in src/test/org/rvsnoop/transport/nats/NatsTransportLifecycleTest.java (CONTRACT-NATS-LIFE-5/6; FR-005/013)

### Implementation for User Story 1

- [ ] T015 [US1] Implement `NatsTransport` core — `connect(NatsConnectionConfig)` opening a jnats connection via the seam, and `close()` draining/unsubscribing and releasing the connection, in src/main/org/rvsnoop/transport/nats/NatsTransport.java (implements the 004 `Transport` port) (FR-001; CONTRACT-NATS-PORT-1)
- [ ] T016 [US1] Implement `subscribe(subject, queueGroup?)` in `NatsTransport`: subject passed to NATS verbatim, optional queue-group, message delivery on jnats dispatcher threads handing `NeutralMessage` records to the existing async ledger path off the UI thread; `publish(...)` is a no-op (passive tracer), in src/main/org/rvsnoop/transport/nats/NatsTransport.java (FR-005/006/007/008/013/020; CONTRACT-NATS-SUBJ-1/5, CONTRACT-NATS-LIFE-6/7, CONTRACT-NATS-MSG-1)
- [ ] T017 [US1] Implement `NatsTransportModule` (Guice) registering the adapter under transport kind `"nats"` in the feature-004 registry — additive, no core/UI/other-adapter edits, in src/main/org/rvsnoop/transport/nats/NatsTransportModule.java (FR-001/021; CONTRACT-NATS-PORT-1/2)
- [ ] T018 [US1] **(depends on feature 004)** Install `NatsTransportModule` in the app's Guice bootstrap (one binding line) in src/main/org/rvsnoop/RvSnoopModule.java (or the app's module) — additive only (FR-001/021; CONTRACT-NATS-PORT-1)
- [ ] T019 [US1] Verify quickstart Scenario 1 (capture from `foo.bar`), Scenario 2 (wildcards `foo.*`/`foo.>`), Scenario 3 (stop subscription), Scenario 4 (filter/search over NATS records), and Scenario 5 (payload-fidelity edge cases) via the mock seam (SC-001/002/003)

**Checkpoint**: NATS subscribe-and-display works through the shared trace via the mock seam — shippable MVP.

---

## Phase 4: User Story 2 - Configure and persist a NATS connection (Priority: P2)

**Goal**: Create a NATS connection with server URLs and any of the four auth modes (anonymous,
username/password, token, `.creds`), optional TLS, add subscriptions, save the project, reopen it, and
find everything restored and reusable — secrets handled per the project's credential policy and never
logged in plaintext.

**Independent Test**: quickstart Scenarios 6–8 (configure/persist all auth modes; auth + TLS at start;
invalid-config and auth-vs-network errors).

**Depends on**: US1 (`NatsConnectionConfig`, the adapter) and feature 002 (the project store).

- [ ] T020 [US2] Map the four auth modes onto jnats `Options`/`AuthHandler` (anonymous; `userInfo`; `token`; credentials authenticator for `.creds`) and the TLS toggle (`secure`/`sslContext`) in `NatsTransport.connect`, in src/main/org/rvsnoop/transport/nats/NatsTransport.java — research R4, data-model.md (FR-003/004; CONTRACT-NATS-CFG-2/3)
- [ ] T021 [US2] Implement config validation surfacing clear errors with no zombie connection: ≥1 well-formed server URL, the credential required by the selected auth mode present, `.creds` file readable/parseable; reject before any connect attempt, in src/main/org/rvsnoop/transport/nats/NatsConnectionConfig.java (FR-014; CONTRACT-NATS-CFG-1/4)
- [ ] T022 [US2] Distinguish authentication failures from network/connectivity failures by inspecting the jnats auth-violation callback/exception type, and ensure credentials (password, token, `.creds` path/contents) are never written to logs in plaintext, in src/main/org/rvsnoop/transport/nats/NatsTransport.java — research R4 (FR-015/017; CONTRACT-NATS-CFG-5/6)
- [ ] T023 [US2] **(depends on feature 002)** Persist/restore `NatsConnectionConfig` + its `NatsSubscriptionConfig` list through the existing project-store path (the 004 neutral connection model, kind `"nats"`); secrets follow the project credential policy, in the store-integration glue (per feature-002 store path) (FR-016/017; CONTRACT-NATS-CFG-7, CONTRACT-NATS-MSG-7)
- [ ] T024 [P] [US2] Implement `NatsConnectionPanel` plugging into the shared new-connection dialog (server URLs, auth-mode selector + credential fields, TLS toggle, subscriptions) — no NATS-specific top-level flow, in src/main/org/rvsnoop/ui/NatsConnectionPanel.java (FR-002/003/004/005/007; SC-001; CONTRACT-NATS-PORT-1)
- [ ] T025 [P] [US2] Add i18n labels for the panel in src/main/org/rvsnoop/ui/NatsConnectionPanel.properties (mirrors the existing `*.properties` convention)
- [ ] T026 [P] [US2] `NatsConnectionConfigTest` — config validation (malformed URL, missing credential, unreadable `.creds`), all four auth modes configure/persist/restore, TLS toggle, auth-vs-network error distinction, no-plaintext-secret in logs, in src/test/org/rvsnoop/transport/nats/NatsConnectionConfigTest.java (CONTRACT-NATS-CFG-1/2/3/4/5/6; FR-003/004/014/015/017; SC-004)
- [ ] T027 [US2] Verify quickstart Scenario 6 (persist all auth modes), Scenario 7 (auth + TLS at start), and Scenario 8 (invalid config + auth-vs-network errors) (SC-004)

**Checkpoint**: NATS connections (all four auth modes, optional TLS) configure, validate, persist, and restore like other transports.

---

## Phase 5: User Story 3 - Resilient connection lifecycle (Priority: P3)

**Goal**: Long captures tolerate transient disconnects (auto-reconnect + resume), explicit
pause/resume, and exhausted-reconnect → a clear failed state; the app never crashes or silently breaks.

**Independent Test**: quickstart Scenario 9 (disconnect→reconnect resume; pause/resume; exhausted
reconnect → failed) via the mock seam.

**Depends on**: US1 (the adapter + client seam) and the T005 reconciliation of the 004 state model.

- [ ] T028 [US3] Map jnats `ConnectionListener` events (`CONNECTED`/`DISCONNECTED`/`RECONNECTED`/`CLOSED`/`LAME_DUCK` — verify exact enum names) onto the feature-004 common connection-state model (started, paused, resumed, disconnected, reconnected, failed) and surface them through the same UI path as other transports, in src/main/org/rvsnoop/transport/nats/NatsTransport.java — research R3, data-model.md (FR-011; CONTRACT-NATS-LIFE-1/2)
- [ ] T029 [US3] Drive jnats reconnection options (`maxReconnects`, `reconnectWait`) from the per-connection `reconnectionPolicy`; on exhausted reconnect surface a **failed** state with a clear reason while the app stays usable, in src/main/org/rvsnoop/transport/nats/NatsTransport.java — research R3 (FR-012; CONTRACT-NATS-LIFE-3; SC-008)
- [ ] T030 [US3] Implement user pause/resume: pause suspends record dispatch (drain/unsubscribe or suspend the dispatcher, keeping TCP where practical) and resume re-enables delivery, in src/main/org/rvsnoop/transport/nats/NatsTransport.java — research R3 (FR-011; CONTRACT-NATS-LIFE-4)
- [ ] T031 [P] [US3] Extend `NatsTransportLifecycleTest` — via the mock seam: simulated transient disconnect resumes capture and transitions disconnected→reconnected; pause stops records until resume; exhausted reconnect → failed with a clear reason; capture/connect operations do not block the UI thread, in src/test/org/rvsnoop/transport/nats/NatsTransportLifecycleTest.java (CONTRACT-NATS-LIFE-1/2/3/4/7; FR-011/012/020; SC-008)
- [ ] T032 [US3] Verify quickstart Scenario 9 (disconnect/reconnect resume; pause/resume; exhausted reconnect → failed) via the mock seam (SC-008)

**Checkpoint**: Long-running NATS captures survive transient disconnects, honour pause/resume, and fail cleanly.

---

## Phase 6: Polish & Cross-Cutting Concerns

- [ ] T033 [P] **(broker / opt-in)** Implement `NatsTransportIntegrationTest` against an in-process embeddable NATS server (real subscribe/wildcard delivery + reconnection), gated by an environment/profile flag and **skipped by default**; if no Apache-2.0 server qualified (T004), document the mock-only fallback, in src/test/org/rvsnoop/transport/nats/NatsTransportIntegrationTest.java (CONTRACT-NATS-TEST-1/2; FR-019; SC-005)
- [ ] T034 [US?]-none **(build-env)** Run the full NATS test suite with **no** external server and confirm it passes on the mock seam (offline/CI), per quickstart Scenario 12 (FR-019; SC-005; CONTRACT-NATS-TEST-1)
- [ ] T035 [P] Verify additivity/coexistence (quickstart Scenario 10): a NATS connection and another transport's connection coexist, both feed the same trace with per-connection attribution, and the existing transports' tests pass unchanged — confirm no NATS/jnats type leaks outside `org.rvsnoop.transport.nats` (+ its UI panel) (FR-021; CONTRACT-NATS-PORT-2/3; SC-007)
- [ ] T036 [P] **(build-env)** Inspect the dependency graph (quickstart Scenario 12): jnats Apache-2.0 and pinned to one version, no new copyleft, no proprietary jar; reaffirm Dependabot (feature 001) tracks jnats and any test-only server (FR-018; CONTRACT-NATS-DEP-1/2; SC-006; Principles I & V)
- [ ] T037 [P] Update developer docs/README: NATS as a new transport, supported auth modes, JetStream/publish/content-decoding out of scope, offline-test approach
- [ ] T038 Run the full quickstart.md validation (Scenarios 1–12), validating earliest the high-risk Scenarios 5 (payload fidelity), 9 (lifecycle/reconnect), and 12 (offline-only + Apache-2.0 gate)

---

## Dependencies & Execution Order

### Phase Dependencies

- **Setup (Phase 1)** → **Foundational (Phase 2)** → **US1 (Phase 3)** → **US2 (Phase 4)** and **US3 (Phase 5)** (both depend on US1, independent of each other) → **Polish (Phase 6)**.
- **Cross-feature prerequisites** gate the build/run claims: **feature 004** (port + registry + neutral connection + `NeutralMessage`) must land before T005/T006/T015–T018/T028 can be wired; **feature 002** (project store) before T023; **feature 001** (Gradle + Java 17 + CI) before T001/T004/T034/T036. None of these exist in the authoring environment, so the (build-env)/(broker) tasks are **unverified**.

### Foundational gates

- **T005** (004 reconciliation) and **T006** (raw-bytes-leaf gate) are blocking go/no-go checks that shape every later task; resolve them first in Phase 2.
- **T004** (Apache-2.0 + Java-17 embeddable-server gate) decides whether T033 runs a real in-process server or the suite is mock-only (CONTRACT-NATS-TEST-2).

### Within each user story

- Tests (where listed) should be written and FAIL before the corresponding implementation.
- Config/converter/subject types (Phase 2) before the adapter wiring (US1).
- Adapter core (T015) before subscribe/delivery (T016) before registration/bootstrap (T017–T018).
- Story complete and independently testable before moving to the next priority.

### Parallel Opportunities

- **Setup**: T002 and T003 in parallel after they are created; T001/T004 are build-env and can proceed independently once feature 001 is available.
- **Foundational**: T008 (`NatsSubjects`) and T009 (`NatsClientFactory`) are independent ([P]); T007/T010/T011 follow the 004/002 reconciliation (T005/T006). T010 and T011 touch different files and may overlap once their gates clear.
- **US1**: tests T012/T013/T014 are independent ([P]); implementation tasks T015→T016 edit the same `NatsTransport.java` and must serialize; T017 (module) is separate, T018 edits the app bootstrap.
- **US2**: T024 (panel) and T025 (properties) and T026 (test) are independent ([P]); T020/T021/T022 touching `NatsTransport.java`/`NatsConnectionConfig.java` serialize per file.
- **US3**: T028/T029/T030 all edit `NatsTransport.java` → serialize; T031 (test) is [P] against them.
- After US1, **US2 and US3 can be worked in parallel** by different people.
- **Polish**: T033/T035/T036/T037 are largely independent ([P]); T034/T038 are verification gates run after their dependencies.

---

## Parallel Example: after US1 completes

```bash
# US2 and US3 build on US1's adapter + client seam but not on each other:
Task: "US2 — auth-mode mapping + config validation + panel + persistence (T020–T027)"
Task: "US3 — lifecycle/state mapping + reconnection + pause/resume (T028–T032)"
```

---

## Implementation Strategy

### MVP First (User Story 1)

1. Setup + Foundational (reconcile 004/002 surfaces; client seam, config/subscription types, `NatsSubjects`, `NatsMessageConverter`).
2. US1 — subscribe-and-display via the mock seam (subject mapping, wildcards, conversion, ledger handoff, registry registration).
3. **STOP and VALIDATE**: quickstart S1–S5. Shippable: a NATS user can point RvSnoop at a (mock/real) server and watch traffic in the shared trace.

### Incremental Delivery

1. Foundational → US1 (MVP) → validate S1–S5.
2. US2 (configure/persist all auth modes, TLS, validation, persistence) → validate S6–S8.
3. US3 (resilient lifecycle: reconnect/resume/pause, failed state) → validate S9.
4. Polish → opt-in in-process server, offline-suite + licensing checks, coexistence, docs, full quickstart.

### Highest-risk items (do early)

- **T006** — the opaque-bytes → raw-bytes-leaf reconciliation against feature 004's `NeutralMessage` (the single most consequential modelling decision; quickstart S5).
- **T005** — the feature-004 port/registry/state-model surface (drives the thin adapter shape).
- **T004 / T033** — the Apache-2.0 + Java-17 embeddable-server gate (else mock-only; Principles I/III).
- **T028–T029** — jnats lifecycle/reconnection mapping onto the 004 state model (quickstart S9).

---

## Notes

- [P] = different files, no dependencies on incomplete tasks.
- Tasks editing `NatsTransport.java` (T015, T016, T020, T021, T022, T028, T029, T030) are NOT [P] among themselves — serialize them.
- The NATS code is confined to `org.rvsnoop.transport.nats` (+ `NatsConnectionPanel`); nothing in the core, ledger, or UI references jnats types (CONTRACT-NATS-PORT-2; FR-001/021).
- Keep the app launchable throughout; the transport is additive and registers via one bootstrap line (T018).
- This feature depends on **feature 004** (abstraction), **feature 002** (project store), and **feature 001** (Gradle + Java 17). All (build-env)/(broker) tasks are **unverified** in the authoring environment and to be confirmed once those features and a build environment exist.
