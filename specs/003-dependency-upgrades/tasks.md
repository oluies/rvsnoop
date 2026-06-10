---

description: "Task list for Upgrade Dependencies to Current Versions"
---

# Tasks: Upgrade Dependencies to Current Versions

**Input**: Design documents from `specs/003-dependency-upgrades/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/dependency-and-ci-contract.md,
quickstart.md. Hard predecessor: **feature 001** (Gradle build + version catalog + Java 17 toolchain
+ GitHub Actions CI + Dependabot) — there is no manifest to edit and no CI to inherit until 001 has
landed. Coordinates with **feature 002** (db4o): db4o is excluded here and left exactly as 001 pinned
it (FR-015/SC-008).

**Tests**: Included where the spec requests them (Constitution Principle III). This feature ships no
new production code, so most tasks are build-manifest edits + bounded call-site migrations validated
by the **existing** JUnit suite (FR-010/FR-011) plus the manual **smoke launch** (the only acceptance
gate for UI-library behaviour — there is no automated UI/E2E harness, spec Assumptions). US4 adds one
intentionally-failing test to prove the CI green-only gate (CONTRACT-TEST-3).

**Build-environment note**: These are DRAFT planning artifacts authored WITHOUT a build environment
(no Gradle, JDK 17, network/public Maven repo, or proprietary TIBCO jars). Every version, coordinate,
and availability claim is **(verify)**. Tasks tagged **[ENV]** below REQUIRE a real environment to
execute and cannot be performed at authoring time:
- **[ENV:build]** — needs Gradle + JDK 17 (compile / dependency report / offline build).
- **[ENV:launch]** — needs Gradle + JDK 17 **and** the proprietary TIBCO jars (smoke launch / UI).
- **[ENV:ci]** — needs the GitHub Actions runners from feature 001.

**Organization**: Grouped by user story in priority order. US1 (Java-17 + Guice) and US2 (logging)
are both **P1** and independent of each other (can proceed in parallel after Foundational). US3 (P2)
depends on US1 (the app must launch first). US4 (P3) is best done last so the suite validates US1–US3.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies on incomplete tasks).
- **[Story]**: US1 / US2 / US3 / US4 (omitted for Setup, Foundational, and Polish).
- Paths are relative to the repository root; existing source is under `src/main` / `src/test`; the
  build manifest is `gradle/libs.versions.toml` + `build.gradle.kts` (feature 001 files).

---

## Phase 1: Setup

**Purpose**: Establish the predecessor baseline and the per-library decision ledger that every later
phase writes to. No version changes yet.

- [ ] T001 Confirm feature 001 has landed and is the authoritative baseline: `gradle/libs.versions.toml`, `build.gradle.kts`, the Java 17 toolchain, GitHub Actions CI, and Dependabot all exist; record the 001-mapped baseline versions (log4j 1.2.15, Guava r08, Guice 2.0, beansbinding 1.2.1, BSAF 1.9, Glazed Lists 1.7.0/`glazedlists_java15`, jgoodies-forms 1.2.0, commons-cli 1.2, XOM 1.2.6, JUnit 4.4) so every delta is measured from the mapped baseline, not the literal vendored snapshot (plan Complexity "entanglement with 001"; spec Assumptions)
- [ ] T002 [P] Create the upgrade-decision ledger `specs/003-dependency-upgrades/upgrade-decisions.md` with one row per in-scope library (fields: library, baseline coordinate/version, target, decision, rationale, licence_check, api_delta, risk, verified=no) per data-model.md "Upgrade-decision record" (FR-017; satisfies SC-004's "documented decision" requirement)
- [ ] T003 [P] [ENV:build] Capture a pre-upgrade reference dependency report (`./gradlew dependencies`) and the current test count + names, to diff against after the bumps (baseline for FR-009/SC-006 conflict checks and FR-010/SC-005 "no test silently dropped")

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: The two earliest go/no-go risk gates that determine whether the rest of the feature is
viable, plus the catalog scaffolding the stories edit. Per research.md, the items to de-risk first
are **R1** (Guice on Java 17 — the launch blocker) and **R5** (BSAF on Java 17 — the most likely place
a documented exception is needed); the contract names `CONTRACT-DI-1` and `CONTRACT-MIG-6` as the
earliest go/no-go checks.

**⚠️ CRITICAL**: No user story should be broadly migrated until T004 (Guice-on-17 spike) and T005
(BSAF-on-17 spike) report GO or a recorded decision; T006 wires the shared resolution-constraint block
US1–US3 all rely on for FR-008/FR-009.

- [ ] T004 [ENV:launch] **Guice-on-Java-17 go/no-go spike (R1)**: in a throwaway branch, bump `com.google.inject:guice` to the default Guice 5.1.x line in `gradle/libs.versions.toml`, build, and confirm the object graph wires with no `IllegalAccessError`/`InaccessibleObjectException`/bytecode-generation failure; record GO/decision in `specs/003-dependency-upgrades/upgrade-decisions.md` (CONTRACT-DI-1; FR-002/SC-001) — gates US1
- [ ] T005 [ENV:launch] **BSAF-on-Java-17 availability + run spike (R5, edge case)**: confirm a `org.bsaf:bsaf` (and `org.jdesktop:beansbinding`) release that runs on Java 17 exists (VERIFY-AVAIL); launch far enough to exercise the BSAF-driven `RvSnoopApplication` lifecycle; if none runs, record the documented decision (pin-latest-viable / vendor-patched / replace) in the ledger (CONTRACT-MIG-6; FR-001/FR-017) — gates the US3 BSAF/beansbinding work
- [ ] T006 [ENV:build] Add the single-version resolution scaffolding in `build.gradle.kts` — a `resolutionStrategy.force` (or catalog `constraints`) block for the clash-prone coordinates ASM/cglib, Guava, and SLF4J — and enable a Gradle dependency-conflict report in CI so conflicts are surfaced, never silently picked (research R8; FR-008/FR-009; CONTRACT-DEP-2; CONTRACT-CI-2)
- [ ] T007 Verify `gradle/libs.versions.toml` leaves the **db4o** entry byte-identical to feature 001's pin and that no task in this feature references db4o; note this guard in the ledger (research R10; FR-015/SC-008; CONTRACT-DEP-6)

**Checkpoint**: Guice-on-17 and BSAF-on-17 outcomes recorded; resolution-constraint block + conflict
report in place; db4o exclusion guarded. User-story migration can begin.

---

## Phase 3: User Story 1 - Run on Java 17 with a supported DI container (Priority: P1) 🎯 MVP

**Goal**: The application builds, wires its object graph, and launches an interactive main window on
the feature-001 Java 17 toolchain, because Guice (the single most likely component to fail outright)
is on a Java-17-capable line and the one removed internal-Guice API is migrated.

**Independent Test**: quickstart **Scenario 1** (GO/NO-GO) — clean Java-17 checkout with TIBCO libs,
build + launch, object graph constructs with no reflection/bytecode error, main window opens, menus
respond, connection dialog opens; DI-wired tests pass.

**Depends on**: Foundational T004 (Guice-on-17 GO) and T006 (resolution constraints).

**[CLARIFY] carried**: default **Guice 5.1.x (`javax.inject`)** — keeps every existing
`com.google.inject.*`/`javax.inject` import. Guice 7.x (`jakarta.inject`) is the flagged alternative
and, if chosen, adds the namespace-migration tasks noted in T013.

### Tests for User Story 1

- [ ] T008 [P] [US1] [ENV:build] Run the existing DI-wired tests on Java 17 to confirm the upgraded container wires test-exercised components without error (no new test file needed — reuses the existing suite under `src/test/org/rvsnoop/`) (CONTRACT-DI-4; FR-011, US1 acceptance #3)

### Implementation for User Story 1

- [ ] T009 [US1] Retarget the DI coordinate in `gradle/libs.versions.toml`: `com.google.inject:guice` 2.0 → Guice 5.1.x (verify latest 5.x); record target + Apache-2.0 licence check in the decision ledger (research R1; FR-001/FR-016/FR-017)
- [ ] T010 [US1] Rewrite the removed **internal** Guice API in `src/main/org/rvsnoop/matchers/RvSnoopMatcherEditor.java`: replace `com.google.inject.internal.ToStringBuilder` with a public equivalent (`com.google.common.base.MoreObjects.toStringHelper`, which also advances R3, or a hand-written `toString`) (research R1; CONTRACT-DI-3; FR-007)
- [ ] T011 [P] [US1] [ENV:build] Recompile the `@Inject`/`Module`/`Injector` call sites against Guice 5.x, fixing any 2.0→5.x API drift while keeping behaviour, in `src/main/org/rvsnoop/Application.java`, `src/main/org/rvsnoop/ui/RvSnoopApplication.java`, `src/main/org/rvsnoop/ProjectService.java`, `src/main/org/rvsnoop/Connections.java`, `src/main/org/rvsnoop/ui/RecordLedgerFormat.java`, `src/main/rvsnoop/RecordTypes.java` (research R1; FR-007) — these import `com.google.inject.*`/`javax.inject`, which 5.x preserves
- [ ] T012 [US1] [ENV:build] Run the Gradle dependency report and confirm exactly one ASM/cglib version on the path after the Guice bump (modern Guice relocates its ASM); adjust the T006 force block if a conflict appears (FR-008/FR-009; CONTRACT-DEP-2)
- [ ] T013 [US1] **(only if Guice 7.x is selected over the 5.x default)** Migrate `@Inject`/`@Singleton`/`@Named` from `javax.inject`/`com.google.inject` to `jakarta.inject` across all sites in T011 (+ `RvSnoopMatcherEditor`), and confirm no other library still binds `javax.inject`; record the namespace decision in the ledger (data-model.md "Annotation namespace"; research R1 `[CLARIFY]`; FR-007)
- [ ] T014 [US1] [ENV:launch] Validate quickstart **Scenario 1**: object graph constructs with no `IllegalAccessError`/`InaccessibleObjectException`/bytecode failure; main window opens, menus respond, connection dialog opens (CONTRACT-DI-1/2; FR-002/FR-003, SC-001)

**Checkpoint**: The application launches and is interactive on Java 17 — the minimum shippable result
(MVP). db4o (if it cannot run on 17) does not block this; that is feature 002's isolated concern.

---

## Phase 4: User Story 2 - No end-of-life or known-vulnerable logging dependency (Priority: P1)

**Goal**: EOL/CVE-affected log4j 1.2.x is removed from the tree and replaced with a maintained stack
behind the single existing facade `org.rvsnoop.Logger`, with a legacy-API bridge so third-party output
is still captured and the operator's logging config intent is preserved.

**Independent Test**: quickstart **Scenarios 2 + 3** — manifest shows no `log4j:log4j:1.2.x` and a
maintained, CVE-clean replacement; running app emits the same messages at the same levels/destinations;
a library logging through the old `org.apache.log4j` API is still captured (no silent loss).

**Depends on**: Foundational T006 (SLF4J single-version constraint). Independent of US1 — can run in
parallel.

**[CLARIFY] carried**: default **SLF4J API + Logback backend + Log4j-1.2 bridge** (`log4j-1.2-api` or
`log4j-over-slf4j`). The lighter-touch **reload4j** drop-in (keeps `Logger.java`, every
`org.apache.log4j.*` import, and `log4j.properties` verbatim) is the flagged alternative; the tasks
below note where reload4j makes a step a no-op.

### Tests for User Story 2

- [ ] T015 [P] [US2] [ENV:build] Add a focused logging test asserting `org.rvsnoop.Logger` emits at DEBUG/INFO/WARN/ERROR with the levels mapped unchanged onto the new backend, in `src/test/org/rvsnoop/LoggerTest.java` (no broker required) (CONTRACT-LOG-4; FR-005)

### Implementation for User Story 2

- [ ] T016 [US2] Retarget the logging coordinates in `gradle/libs.versions.toml`: remove `log4j:log4j:1.2.15`; add the SLF4J API + Logback backend + Log4j-1.2 bridge (default), OR `ch.qos.reload4j:reload4j` (alternative) (verify coordinates/versions); record the chosen stack + licence (SLF4J MIT / Logback EPL-or-LGPL — verify Principle I acceptability / reload4j Apache-2.0) in the decision ledger (research R2; FR-004/FR-016/FR-017; CONTRACT-LOG-1)
- [ ] T017 [US2] Migrate the single logging seam `src/main/org/rvsnoop/Logger.java` from `org.apache.log4j.Logger`/`org.apache.log4j.Level` to the SLF4J API, preserving the level mapping and public method behaviour (no-op if reload4j is chosen — the facade keeps the log4j API) (research R2; CONTRACT-LOG-4; FR-005/FR-007)
- [ ] T018 [US2] Migrate the logging configuration `src/main/log4j.properties` → Logback `logback.xml` (or Log4j2 config), preserving levels/appenders/targets so operator control is retained (left verbatim if reload4j is chosen) (research R2; FR-005; CONTRACT-LOG-2)
- [ ] T019 [US2] [ENV:build] Ensure the Log4j-1.2 legacy bridge is on the runtime path so third-party libraries calling `org.apache.log4j.*` are still captured; confirm exactly one SLF4J major resolves (no `log4j:log4j:1.2.x`, no duplicate SLF4J), adjusting the T006 force block if needed (research R2/R8; FR-006/FR-009; CONTRACT-LOG-3, CONTRACT-DEP-2)
- [ ] T020 [US2] [ENV:launch] Validate quickstart **Scenarios 2 + 3**: manifest free of EOL/CVE log4j 1.2.x; messages appear at the same levels/destinations; legacy-API output captured with no silent loss (CONTRACT-LOG-1/2/3; FR-004/FR-005/FR-006, SC-002/SC-003)

**Checkpoint**: The highest-risk security item is gone; logging behaviour and operator control are
preserved and legacy-API output is bridged.

---

## Phase 5: User Story 3 - All other open-source libraries are current and the app still works (Priority: P2)

**Goal**: Guava, Glazed Lists, beansbinding, BSAF, jgoodies-forms, commons-cli, and XOM are on current
maintained releases (or carry a documented decision), call sites migrated where APIs changed, with no
user-visible behaviour change to the record table, form dialogs, command-line handling, or XML
round-trip.

**Independent Test**: quickstart **Scenario 4** (+ **Scenario 8** for the unmaintained-library edge):
the build compiles with all seven libraries current; smoke launch shows the record table
(sort/filter/select/binding), form dialogs, command-line options, and XML round-trip all behave as
before; BSAF/beansbinding either run on 17 or carry a documented decision.

**Depends on**: US1 (the app must launch on Java 17 first) and Foundational T005 (BSAF go/no-go) +
T006 (Guava/ASM constraints). The library blocks below touch disjoint file sets and are mostly **[P]**
with respect to each other.

**[CLARIFY] carried**: default **Guava 33.x**, **Glazed Lists current** (`com.glazedlists:glazedlists`
coordinate change), **BSAF/beansbinding pin-latest-viable-on-17**.

### Tests for User Story 3

- [ ] T021 [P] [US3] [ENV:build] Run the existing `src/test/org/rvsnoop/` suite (no broker) after each library block lands to confirm no behaviour regression the tests can see; record the green run against US3 acceptance #2 (FR-011, SC-010)

### Implementation for User Story 3 — Guava (R3)

- [ ] T022 [US3] Retarget `com.google.guava:guava` r08 → 33.x in `gradle/libs.versions.toml` (verify latest); record target + Apache-2.0 licence in the ledger (research R3; FR-001/FR-016/FR-017)
- [ ] T023 [US3] Migrate the `com.google.common.base.Objects` `equals/hashCode/toStringHelper` helper to `MoreObjects`/`java.util.Objects` at the affected sites — `src/main/rvsnoop/RvConnection.java`, `RecordType.java`, `RecordMatcher.java`, `RecordSelection.java`, `SubjectElement.java`, `RecordTypes.java` (research R3; CONTRACT-MIG-1; FR-007) — `Preconditions.checkArgument/checkNotNull` are stable, no change
- [ ] T024 [P] [US3] [ENV:build] Recompile the remaining ~14 `com.google.common.*` users and fix any other removed/renamed API surfaced by the compiler in `src/main/org/rvsnoop/RvMessageTreeNode.java`, `RvFieldTreeNode.java`, `XMLTreeNode.java`, `NLSUtils.java`, `UserPreferences.java`, `ProjectService.java`, `ui/FooterPanel.java`, `ui/RecordLedgerFormat.java`, `actions/ExportToFile.java`, `matchers/DataAccessorFactory.java`, `matchers/PredicateFactory.java`, `matchers/DataAccessor.java`, `matchers/Predicate.java` (research R3; CONTRACT-MIG-1; FR-007)
- [ ] T025 [US3] [ENV:build] Confirm exactly one Guava version resolves after the bump (no transitive Guava pulled by another lib), adjusting the T006 force block if needed (FR-008/FR-009; CONTRACT-DEP-2)

### Implementation for User Story 3 — Glazed Lists (R4)

- [ ] T026 [US3] Change the Glazed Lists coordinate in `gradle/libs.versions.toml`: `net.java.dev.glazedlists:glazedlists_java15:1.7.0` → `com.glazedlists:glazedlists` (verify coordinate + latest version); record target + licence (LGPL-2.1/MPL-1.1 dual, pre-existing — verify the new coordinate keeps a compatible posture, flag the maintainer if changed) in the ledger (research R4; FR-001/FR-016/FR-017; CONTRACT-MIG-1)
- [ ] T027 [US3] [ENV:build] Migrate removed/renamed `ca.odell.glazedlists.*` API across the ~21 importing files (the `EventList<Record>`/`Matcher<Record>`/`FilteredLedgerView` record-table + filter stack), guided by the compiler; preserve behaviour (research R4; CONTRACT-MIG-1; FR-007)

### Implementation for User Story 3 — beansbinding & BSAF (R5, edge case)

- [ ] T028 [US3] Apply the T005 BSAF/beansbinding decision in `gradle/libs.versions.toml`: pin-latest-viable-on-17 (default) or the recorded vendor-patched/replace escalation for `org.bsaf:bsaf:1.9` and `org.jdesktop:beansbinding:1.2.1`; record decision + licence (BSAF BSD-style; beansbinding LGPL/BSD — verify Apache-compatibility) in the ledger (research R5; CONTRACT-MIG-6; FR-001/FR-016/FR-017)
- [ ] T029 [P] [US3] [ENV:build] Migrate any changed `org.jdesktop.application` (BSAF, ~17 files driving app lifecycle/`@Action`s/resource injection) and beansbinding (data-bound dialog) call sites surfaced by the compiler at the pinned versions; preserve behaviour (research R5; FR-007)

### Implementation for User Story 3 — jgoodies-forms, commons-cli, XOM (R6)

- [ ] T030 [P] [US3] Retarget jgoodies Forms in `gradle/libs.versions.toml`: `com.jgoodies:forms:1.2.0` → `com.jgoodies:jgoodies-forms:1.9.x` (verify coordinate + version); migrate the 2 dialogs `src/main/rvsnoop/ui/RvConnectionDialog.java` and `src/main/rvsnoop/ui/RvDetailsPanel.java` if the API changed; record licence (BSD) (research R6; CONTRACT-MIG-1/5; FR-001/FR-007/FR-016)
- [ ] T031 [P] [US3] Retarget `commons-cli:commons-cli` 1.2 → current 1.x (verify latest) in `gradle/libs.versions.toml`; migrate the single site `src/main/org/rvsnoop/ui/RvSnoopApplication.java`, replacing deprecated `OptionBuilder` with `Option.builder()`; record licence (Apache-2.0) (research R6; CONTRACT-MIG-1/3; FR-001/FR-007/FR-016)
- [ ] T032 [P] [US3] Retarget `xom:xom` 1.2.6 → 1.3.x (verify latest) in `gradle/libs.versions.toml`; migrate any changed `nu.xom.*` API across the ~9 project/config read-write files; record licence (LGPL-2.1, pre-existing — verify Apache-compatibility) (research R6; CONTRACT-MIG-1/4; FR-001/FR-007/FR-016)
- [ ] T033 [US3] [ENV:launch] Validate quickstart **Scenario 4** (record table sort/filter/select/binding; form dialogs; command-line options; XML round-trip — all unchanged) and **Scenario 8** (BSAF/beansbinding run on 17 or carry a documented decision) (CONTRACT-MIG-2/3/4/5/6; FR-014, SC-010)

**Checkpoint**: All in-scope OSS libraries are current (or documented); user-facing behaviour is
unchanged per the smoke launch.

---

## Phase 6: User Story 4 - Test framework is current and reliable (Priority: P3)

**Goal**: The test framework is on a current maintained release, every existing test stays discovered
and executed (none silently dropped), and the CI green-only gate still reports/blocks on the PR.

**Independent Test**: quickstart **Scenario 5** — full suite runs on Java 17 with the upgraded
framework; the same test count is discovered/executed (incl. the two `junit.framework.TestCase`
classes); an intentionally failing test is reported and blocks merge.

**Depends on**: the build (001) and best done after US1–US3 so the suite validates the production-code
upgrades.

**[CLARIFY] carried**: default **in-place JUnit 4.4 → 4.13.2** (no rewrites; JUnit 4 keeps the legacy
`junit.framework` API). JUnit 5 (Jupiter) + Vintage engine is the flagged alternative; if chosen, it
adds the wiring/rewrite tasks noted in T036.

### Tests for User Story 4

- [ ] T034 [P] [US4] [ENV:build] After the framework bump, run the full suite and diff the discovered/executed test list against the T003 pre-upgrade baseline to prove none was silently dropped — incl. `InMemoryLedgerTest`, `FilteredLedgerViewTest`, `NLSUtilsTest` (the abstract `RecordLedgerTest` stays excluded per 001) under `src/test/org/rvsnoop/` (CONTRACT-TEST-1; FR-010, SC-005)
- [ ] T035 [P] [US4] [ENV:ci] Add an intentionally-failing test on a throwaway branch and confirm CI reports it and blocks merge under 001's green-only policy, then remove it (CONTRACT-TEST-3; FR-012, US4 acceptance #3)

### Implementation for User Story 4

- [ ] T036 [US4] Retarget `junit:junit` 4.4 → 4.13.2 (verify latest 4.x) in `gradle/libs.versions.toml`; record licence (EPL-1.0) in the ledger (research R7; FR-001/FR-010/FR-016) — **(only if JUnit 5 is selected instead)** add the JUnit 5 + Vintage-engine dependencies, switch the build to `useJUnitPlatform()`, and keep/rewrite the two `junit.framework.TestCase` classes so no test is dropped (research R7 `[CLARIFY]`; SC-005)
- [ ] T037 [US4] [ENV:build] Confirm the two JUnit-3-style classes (`junit.framework.TestCase`) still compile and run under 4.13.2 (or under the Vintage engine if JUnit 5 was chosen) — `src/test/org/rvsnoop/` (CONTRACT-TEST-1; FR-010, SC-005)
- [ ] T038 [US4] [ENV:ci] Validate quickstart **Scenario 5**: full suite passes on Java 17 without a broker, same test count as before, results reported on the PR as in 001 (CONTRACT-TEST-1/2; FR-010/FR-011/FR-012, SC-005)

**Checkpoint**: The safety net is current and complete; CI behaviour matches feature 001.

---

## Phase 7: Polish & Cross-Cutting Concerns

**Purpose**: Whole-feature gates that span all stories — single-version resolution, offline build,
Dependabot continuity, licence sweep, and the full quickstart pass.

- [ ] T039 [P] Finalise the upgrade-decision ledger `specs/003-dependency-upgrades/upgrade-decisions.md`: every in-scope library carries a target + decision + rationale + recorded licence; flip `verified` to yes once confirmed against a real build; confirm none remains in the original 2007–2011 state without a record (FR-001/FR-017; SC-004, CONTRACT-DEP-1)
- [ ] T040 [P] Licence sweep: confirm every chosen target is Apache-2.0-compatible with no NEW copyleft introduced (Glazed Lists / XOM dual/copyleft licences are pre-existing, not introduced here) and recorded (Constitution I; FR-016; SC-007, CONTRACT-DEP-3)
- [ ] T041 [ENV:build] Run the Gradle dependency report and confirm exactly **one version per library** with no unresolved conflict (ASM/cglib, Guava, SLF4J pinned via the T006 force/constraints block) (FR-008/FR-009; SC-006, CONTRACT-DEP-2)
- [ ] T042 [ENV:build] Confirm the build **completes offline with a warm cache** after all bumps (Constitution IV; FR-018; SC-006, CONTRACT-DEP-4)
- [ ] T043 [P] [ENV:ci] Confirm Dependabot (configured by 001 for the `gradle` ecosystem) now tracks every upgraded library at its new pinned version and continues proposing updates (FR-013; CONTRACT-DEP-5)
- [ ] T044 Re-confirm the db4o guard: its `gradle/libs.versions.toml` pin is byte-identical to feature 001's, nothing in this feature's change set touches db4o, and the Java-17 launch (Scenario 1) succeeded regardless of db4o (FR-015; SC-008, CONTRACT-DEP-6; quickstart Scenario 9)
- [ ] T045 [ENV:ci] Confirm CI compiles + tests the upgraded project on every push/PR on Java 17 and reports results on the PR with no regression to 001; a red build (compile error, test failure, or unresolved dependency conflict) blocks merge (FR-012; SC-009, CONTRACT-CI-1/2; quickstart Scenario 6)
- [ ] T046 [ENV:launch] Run the **full quickstart.md validation** (Scenarios 1–9), confirming the two GO/NO-GO gates (Scenario 1 DI-on-17, Scenario 7 single-version + offline) and the BSAF edge (Scenario 8) all pass (all FR-/SC-/CONTRACT- ids)

---

## Dependencies & Execution Order

### Phase dependencies

- **Setup (Phase 1)** → **Foundational (Phase 2)** → user stories → **Polish (Phase 7)**.
- **Foundational T004 (Guice-on-17 GO)** gates **US1**; **T005 (BSAF-on-17)** gates the US3
  BSAF/beansbinding block (T028–T029); **T006 (resolution constraints)** is relied on by every
  per-library conflict check (T012, T019, T025, T041).
- **US1 (P1)** and **US2 (P2-priority… P1)** are both **P1** and independent of each other → can run
  in parallel after Foundational.
- **US3 (P2)** depends on **US1** (the app must launch on 17 first); its library blocks are mutually
  independent.
- **US4 (P3)** depends on the build (001) and is best done after US1–US3 so the suite validates them.

### Within each user story

- **US1**: T009 (bump) + T010 (internal-API rewrite) → T011 (recompile `@Inject` sites) → T012
  (ASM single-version) → T014 (smoke launch); T013 only if Guice 7.x chosen; T008 alongside.
- **US2**: T016 (coordinate swap) → T017 (Logger seam) + T018 (config) → T019 (bridge + SLF4J
  single-version) → T020 (smoke launch); T015 alongside.
- **US3**: per-library blocks (Guava T022–T025; Glazed Lists T026–T027; BSAF/beansbinding T028–T029;
  jgoodies/cli/XOM T030–T032) are independent → T033 (smoke launch) after all land; T021 after each.
- **US4**: T036 (bump) → T037 (JUnit-3 classes still run) → T034/T038 (count + suite) + T035 (red-build
  gate).

### Cross-feature

- **Feature 001** is a hard predecessor (no manifest/CI without it).
- **Feature 002** (db4o): no ordering dependency on 002 landing first for US1–US4; this feature only
  requires db4o to stay pinned/untouched (T007/T044) and not block the Java-17 launch (T014).

## Parallel Opportunities

- **Setup**: T002 and T003 are independent ([P]).
- **Foundational**: T004 and T005 are independent spikes ([P] in effect, different branches); T006 and
  T007 touch different files.
- **US1 ‖ US2**: the two P1 stories touch disjoint files (Guice/DI vs logging) → run in parallel after
  Foundational.
- **Within US3**: the four library blocks touch disjoint file sets — Guava (`rvsnoop/*`, tree-node,
  matchers), Glazed Lists (table/filter stack), BSAF/beansbinding (`org.jdesktop.*`), and
  jgoodies/commons-cli/XOM — so T030, T031, T032 are [P], and the Guava/Glazed/BSAF blocks proceed in
  parallel (mind shared files: `RecordTypes.java` and `RecordLedgerFormat.java` appear in both the
  Guice and Guava sets → serialise those individual edits).
- **Polish**: T039, T040, T043 are [P]; the [ENV:build]/[ENV:ci]/[ENV:launch] gates (T041, T042, T045,
  T046) are validation runs that can overlap once the code is frozen.

### Parallel example: after Foundational

```bash
# The two P1 stories are independent (Guice/DI vs logging):
Task: "US1 — Guice 5.x bump + internal-API rewrite + @Inject recompile (T009–T014)"
Task: "US2 — SLF4J/Logback swap + Logger seam + legacy bridge (T015–T020)"
```

```bash
# Within US3, disjoint library blocks:
Task: "Guava 33.x + Objects→MoreObjects (T022–T025)"
Task: "Glazed Lists coordinate move + API migration (T026–T027)"
Task: "jgoodies-forms / commons-cli / XOM bumps (T030–T032)"
```

## Implementation Strategy (MVP first)

### MVP First (User Story 1 only)

1. **Setup** (T001–T003): confirm 001 baseline, open the decision ledger, capture the reference
   dependency + test reports.
2. **Foundational** (T004–T007): Guice-on-17 and BSAF-on-17 go/no-go spikes; resolution constraints;
   db4o guard. **Do T004 and T005 earliest — they are the highest-risk gates.**
3. **US1** (T008–T014): bump Guice to 5.x, rewrite the one internal-Guice API, recompile `@Inject`
   sites, pin a single ASM, smoke-launch.
4. **STOP and VALIDATE**: quickstart Scenario 1 — the app launches and is interactive on Java 17.
   This is the minimum shippable result.

### Incremental delivery

1. Setup + Foundational → both go/no-go gates recorded.
2. **US1 (MVP)** → validate Scenario 1 → the app runs on Java 17.
3. **US2** (in parallel with US1 if staffed) → validate Scenarios 2–3 → EOL/CVE logging gone.
4. **US3** → validate Scenarios 4 + 8 → all OSS libraries current, behaviour unchanged.
5. **US4** → validate Scenario 5 → test framework current and complete.
6. **Polish** → single-version + offline + Dependabot + licence sweep + full quickstart
   (Scenarios 6, 7, 9 and the whole run).

### Highest-risk items (do early)

- **T004** — Guice on Java 17 (the launch blocker; also the guaranteed internal-API compile break in
  `RvSnoopMatcherEditor`).
- **T005** — BSAF on Java 17 (the most likely place a documented exception rather than a clean bump is
  needed; BSAF drives the app lifecycle, so it can block the smoke launch even after the Guice fix).
- **T026/T027** — Glazed Lists coordinate move + API churn across ~21 files (the largest breadth of
  change; only the smoke launch can confirm record-table behaviour).

## Notes

- **No build environment at authoring time**: every version/coordinate/availability claim is
  **(verify)**; tasks tagged **[ENV:build]/[ENV:launch]/[ENV:ci]** require a real Gradle + JDK 17
  (+ TIBCO jars / CI) environment and cannot be executed in this DRAFT.
- **Smoke launch is the UI acceptance gate** (T014, T020, T033, T046) — there is no automated UI/E2E
  harness in scope.
- **[P]** = different files, no dependencies on incomplete tasks. Edits to the same file
  (`gradle/libs.versions.toml`, `build.gradle.kts`, and the shared `RecordTypes.java` /
  `RecordLedgerFormat.java` across the Guice + Guava sets) are NOT [P] among themselves — serialise
  them.
- **Keep the app launchable throughout**: US1 lands first; US2/US3/US4 must not regress Scenario 1.
- **db4o is untouched** (T007/T044) and is **not** referenced by any task here (FR-015/SC-008).
- The five **[CLARIFY]** maintainer decisions (logging strategy, Guice 5.x-vs-7.x / inject namespace,
  Guava/Glazed Lists targets, JUnit 4-vs-5, unmaintained-library handling) each have a chosen default
  that lets work proceed; the alternative-path tasks (T013, T016/T017/T018 reload4j no-ops, T036 JUnit 5)
  are gated on the maintainer selecting the alternative.
