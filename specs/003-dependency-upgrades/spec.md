# Feature Specification: Upgrade Dependencies to Current Versions

**Feature Branch**: `003-dependency-upgrades`

**Created**: 2026-06-09

**Status**: Draft

**Input**: User description: "Under the Gradle build + CI/Dependabot (001), upgrade the remaining open-source dependencies from their current (2007-2011-era) versions to current maintained releases and resolve Java-17 runtime incompatibilities. In scope: log4j 1.2.15 (EOL/CVE — decide target: reload4j drop-in vs log4j2/slf4j), Guava (ancient r-series -> current), Guice 2.0 -> current (REQUIRED for Java 17), beansbinding, bsaf (Better Swing App Framework), Glazed Lists 1.7 -> current, jgoodies-forms, commons-cli (snapshot -> current), XOM, JUnit 4.4 -> 4.13.x (or decide JUnit 5). EXCLUDE db4o (feature 002 removes it / keeps it import-only). Validate via CI + existing tests + app smoke launch; each major bump risks API breakage."

## Clarifications

### Session 2026-06-09

This specification was authored in BATCH mode without an interactive clarification session and
without a build environment (no Gradle, JDK 17, network, or proprietary TIBCO jars available).
The consequential decisions that an interactive session would normally resolve are recorded as
informed defaults in **Assumptions**, with the most impactful ones flagged with a leading
"[CLARIFY]" for maintainer confirmation during planning. No `[NEEDS CLARIFICATION]` markers remain.

### Session 2026-06-10

- Q: Logging target for EOL/CVE log4j 1.2.x? → A: **reload4j** drop-in (patched, CVE-fixed, API-identical; existing log4j config and call sites unchanged).
- Q: Which Guice line for Java 17? → A: **Guice 7.x on `jakarta.inject`** — migrate every `@Inject`/`@Provides`/binding annotation from `javax.inject` to `jakarta.inject`.
- Q: JUnit in-place bump vs migrate? → A: **Migrate to JUnit 5 (Jupiter)**, running existing JUnit 4 tests via the **Vintage** engine, with `useJUnitPlatform()` build wiring.
- Q: How far to upgrade Guava and Glazed Lists? → A: **To current** (Guava 33.x; Glazed Lists current at the `com.glazedlists` coordinate), absorbing the API/coordinate migration.
- Q: Abandoned BSAF + beansbinding on Java 17? → A: **Replace/retire them now** — migrate their roles (Swing application framework: lifecycle, `@Action`, `ApplicationContext`/`ResourceMap`; and JSR-295 data binding) off BSAF/beansbinding into maintained code, removing both dependencies.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Run on Java 17 with a supported dependency injection container (Priority: P1) 🎯 MVP

A contributor builds and launches RvSnoop on the Java 17 toolchain established by feature 001. The
application starts, wires its object graph, opens its main window, and is usable — because the
dependency injection container and any other libraries that fail on a modern JVM have been upgraded
to releases that actually run on Java 17.

**Why this priority**: Feature 001 raises the floor to Java 17, but the vendored Guice 2.0 (and its
old cglib/ASM bytecode machinery) is the single most likely component to fail outright at runtime
on Java 17 — a hard blocker that makes the application unlaunchable. Until the application starts
and wires itself on Java 17, no other upgrade delivers value. This is the minimum shippable result.

**Independent Test**: On a clean Java 17 checkout with the proprietary TIBCO libraries available,
build the application and launch it; confirm the object graph is constructed without
reflection/bytecode errors and the main window opens and is interactive.

**Acceptance Scenarios**:

1. **Given** the Java 17 build from feature 001, **When** the application is launched, **Then** the
   dependency injection container constructs the full object graph with no
   `IllegalAccessError`/`InaccessibleObjectException`/bytecode-generation failures.
2. **Given** the application has launched on Java 17, **When** the user performs the basic startup
   workflow (main window opens, menus respond, a connection dialog opens), **Then** it behaves as
   on the previous version with no runtime errors attributable to an outdated library.
3. **Given** the upgraded dependency injection container, **When** the test suite runs on Java 17,
   **Then** all tests that exercise DI-wired components pass.

---

### User Story 2 - No end-of-life or known-vulnerable logging dependency (Priority: P1)

A maintainer reviewing the dependency manifest sees that the end-of-life, CVE-affected logging
library (log4j 1.2.x) has been replaced with a maintained, vulnerability-free logging stack, and
the application's log output and configuration continue to work.

**Why this priority**: log4j 1.2.15 is end-of-life and carries publicly known CVEs (e.g. the
`SocketServer`/`JMSAppender`/`SMTPAppender` deserialization issues). It is the highest-risk
*security* item in the tree and a primary motivator for this feature; shipping on Java 17 while
still depending on it would be indefensible. It is independent of the DI work (US1), so it is also
P1 and can land in parallel.

**Independent Test**: Inspect the resolved dependency manifest and confirm no end-of-life/vulnerable
logging artifact is present; run the application and confirm log messages are still emitted at the
expected levels to the expected destination(s), and the existing logging configuration is honoured.

**Acceptance Scenarios**:

1. **Given** the upgraded build, **When** the dependency manifest is inspected, **Then** log4j
   1.2.x is no longer present and the replacement logging library is a currently maintained release
   with no known unresolved high/critical CVEs.
2. **Given** the application is running, **When** code emits log messages, **Then** they appear at
   the expected levels and destinations, equivalent to the previous behaviour.
3. **Given** the previous logging configuration intent (levels, appenders/targets), **When** the
   application starts, **Then** that intent is preserved or migrated, with no loss of operator
   control over log output.

---

### User Story 3 - All other open-source libraries are current and the app still works (Priority: P2)

A maintainer upgrades the remaining open-source libraries (Guava, Glazed Lists, beansbinding, BSAF,
jgoodies-forms, commons-cli, XOM) from their 2007–2011-era versions to current maintained releases.
The build compiles, the test suite passes, and the application's UI tables, data binding,
command-line handling, and XML reading/writing behave as before.

**Why this priority**: These upgrades reduce long-term maintenance and supply-chain risk and unblock
the dependency-currency principle, but none is an immediate launch blocker (US1) or a security
emergency (US2). Each carries API-breakage risk that must be absorbed without changing user-visible
behaviour. Depends on US1 (the app must launch on Java 17 first) but is otherwise independent.

**Independent Test**: For each upgraded library, build and run the existing tests plus the smoke
launch; exercise the user-facing capability that library powers (record table behaviour for Glazed
Lists, form-based dialogs for jgoodies-forms/beansbinding, command-line startup for commons-cli,
project/XML read-write for XOM) and confirm unchanged behaviour.

**Acceptance Scenarios**:

1. **Given** each in-scope library upgraded to a current release, **When** the project is compiled,
   **Then** it compiles on Java 17 with the upgraded APIs (call sites migrated where the API
   changed).
2. **Given** the upgraded libraries, **When** the existing test suite runs, **Then** all tests pass
   without a live messaging broker.
3. **Given** the upgraded UI libraries, **When** the user opens the main window and interacts with
   the record table and form dialogs, **Then** sorting, filtering, selection, and data binding
   behave as before.
4. **Given** the upgraded command-line library, **When** the application is started with its
   supported command-line options, **Then** each option is parsed and applied as before.
5. **Given** the upgraded XML library, **When** a project/configuration file is read and written,
   **Then** the round-trip is equivalent to the previous behaviour.

---

### User Story 4 - Test framework is current and reliable (Priority: P3)

A contributor writing or running tests uses a current, maintained test framework so that the test
suite stays runnable on modern toolchains and CI, with no dependence on an abandoned framework
release.

**Why this priority**: JUnit 4.4 (2007) is far behind the maintained line. Upgrading the test
framework keeps the project's safety net healthy and CI-compatible, but it changes only the
test/build surface, not the shipped application, so it is the lowest priority. Depends on the build
(001) and is best done after the production-code upgrades (US1–US3) so the suite validates them.

**Independent Test**: Build and run the full test suite on the upgraded test framework under CI on
Java 17; confirm every existing test is discovered and executed, with results reported on the pull
request as in feature 001.

**Acceptance Scenarios**:

1. **Given** the upgraded test framework, **When** the test suite runs, **Then** every existing test
   is discovered and executed (no test silently dropped by the migration).
2. **Given** the upgraded test framework, **When** CI runs on a push/PR, **Then** results are
   reported on the pull request exactly as established by feature 001.
3. **Given** an intentionally failing test, **When** the suite runs, **Then** the failure is
   reported and (per 001) blocks merge under the green-only policy.

---

### Edge Cases

- **Library has no compatible Java 17 release**: if an in-scope library (e.g. BSAF / beansbinding,
  both effectively unmaintained) has no current release that runs on Java 17, the feature must reach
  a documented decision — pin the latest viable release, replace it, or vendor a patched build —
  rather than leaving an unbuildable or unlaunchable state.
- **Transitive version conflict**: upgrading one library pulls a transitive dependency that
  conflicts with another library's expectation (e.g. competing ASM/cglib, Guava, or SLF4J
  versions); the build must surface the conflict and resolve to a single pinned version per library
  (Constitution principle V), never silently pick one.
- **Logging-bridge gap**: after the logging upgrade, a library that logs through the old API still
  needs its output captured; if a bridge/adapter is missing, those messages must not silently
  vanish.
- **Behaviour drift on a major bump**: a major-version upgrade (Guava, Glazed Lists, Guice) changes
  a default or removes/renames an API such that the application compiles but behaves differently;
  this must be caught by tests and the smoke launch and corrected to preserve behaviour.
- **Snapshot/unreleased baseline from 001**: libraries that 001 pinned to a *nearest release* of a
  vendored snapshot (commons-cli, Guava, Guice) start from that mapped version, not the true
  snapshot; the upgrade target and the migration delta are measured from the mapped baseline.
- **Removed/renamed API in a UI library**: a removed Glazed Lists / jgoodies-forms / beansbinding
  API used by RvSnoop forces a code change; the change must preserve the user-visible UI behaviour.
- **Interaction with feature 002 (db4o)**: db4o is excluded here; if 002 has not yet removed it,
  db4o must remain pinned and untouched by this feature and must not block the other upgrades or the
  Java 17 launch (it remains, at most, an isolated read-only import path per 002).
- **CVE in a newly chosen target**: the chosen replacement/target version itself must be free of
  known unresolved high/critical vulnerabilities at selection time, not merely newer.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Every in-scope open-source dependency MUST be brought current: the logging library
  (→ reload4j), Guava, Guice (→ 7.x/jakarta), Glazed Lists, jgoodies-forms, commons-cli, XOM, and
  the test framework (→ JUnit 5) MUST be upgraded to a currently maintained release; **BSAF and
  beansbinding MUST be removed entirely** and their roles migrated into maintained code (see FR-007
  and Assumptions). Each target MUST be a documented, justified decision.
- **FR-002**: The dependency injection container MUST be upgraded to **Guice 7.x** (running
  correctly on the Java 17 toolchain from feature 001, object graph constructed at runtime without
  reflection/bytecode-generation failures), and **all `javax.inject` annotations MUST be migrated to
  `jakarta.inject`** across the codebase as part of this upgrade.
- **FR-003**: The application MUST launch and complete its basic startup workflow (main window
  opens, menus and dialogs respond) on Java 17 with no runtime errors attributable to an outdated
  library.
- **FR-004**: The end-of-life, CVE-affected `log4j:log4j 1.2.x` artifact MUST be removed from the
  dependency tree and replaced with **reload4j** (`ch.qos.reload4j`) — an API-identical, maintained,
  CVE-fixed drop-in with no known unresolved high/critical vulnerabilities at selection time.
- **FR-005**: The application's logging behaviour MUST be preserved or cleanly migrated — log
  messages continue to be emitted at the expected levels to the expected destinations, and operator
  control over log configuration (levels, targets) is retained.
- **FR-006**: Output from any third-party library that logs through the legacy logging API MUST
  continue to be captured after the logging upgrade (via an appropriate bridge/adapter), with no
  silent loss of log messages.
- **FR-007**: Where an upgraded library changes its public API, the affected RvSnoop call sites MUST
  be migrated to the new API while preserving existing user-visible behaviour. This explicitly
  includes **retiring BSAF and beansbinding**: the application lifecycle, `@Action` framework,
  `ApplicationContext`/`ResourceMap`, and JSR-295 property binding MUST be migrated onto maintained
  code (or hand-written equivalents) so both dependencies can be removed, with no user-visible
  behaviour change.
- **FR-008**: Each open-source library MUST resolve to exactly one pinned version on the build path
  (no duplicate or conflicting versions of the same library), consistent with the project's
  dependency-currency and supply-chain principles.
- **FR-009**: A transitive dependency conflict introduced by an upgrade (e.g. competing
  ASM/cglib/Guava/SLF4J versions) MUST be surfaced by the build and resolved to a single pinned
  version, never silently chosen.
- **FR-010**: The test framework MUST be migrated to **JUnit 5 (Jupiter)** with the **Vintage**
  engine and `useJUnitPlatform()` build wiring, and every existing test MUST remain discovered and
  executed (no test silently dropped by the migration).
- **FR-011**: The full test suite MUST pass on Java 17 after the upgrades, runnable without a live
  messaging broker (Constitution principle III).
- **FR-012**: The validation pipeline from feature 001 MUST compile and test the upgraded project on
  every push and pull request and report results on the pull request, with no regression to the CI
  behaviour established by 001.
- **FR-013**: The automated dependency-update mechanism from feature 001 MUST continue to track the
  upgraded libraries at their new versions and propose future updates.
- **FR-014**: The upgrades MUST NOT change user-facing application behaviour beyond the intended
  effects (running on Java 17, current libraries, equivalent logging); the application's features,
  UI behaviour, command-line options, and file formats MUST behave as before.
- **FR-015**: db4o MUST be excluded from this feature — neither upgraded nor removed here — and MUST
  remain pinned at its current version, coordinated with feature 002 (which removes it / keeps it as
  an isolated read-only import-only dependency). This feature MUST NOT introduce a db4o change and
  MUST NOT be blocked by db4o's presence.
- **FR-016**: Every in-scope upgraded dependency MUST be Apache-2.0-compatible and MUST NOT
  introduce a NEW copyleft obligation (Constitution principle I); the licence of each chosen target
  MUST be recorded.
- **FR-017**: Each upgrade decision (chosen target version, rationale, API-migration delta, and any
  replace/vendor decision) MUST be documented so the maintainer can review what changed and why.
- **FR-018**: The build MUST remain capable of completing without network access once its dependency
  cache is populated (offline-capable, per feature 001 / Constitution principle IV), after the
  version bumps.

### Key Entities *(include if feature involves data)*

- **Dependency manifest**: The version-pinned record (from feature 001) of each open-source
  dependency; this feature changes the pinned versions and, where applicable, the coordinates
  (e.g. logging artifact, test framework).
- **In-scope dependency**: An open-source library being upgraded — its current version, its chosen
  target version/coordinate, its licence, and the RvSnoop call sites that touch its API.
- **Logging stack**: The replacement for log4j 1.2.x — the logging facade/implementation plus any
  bridge/adapter capturing legacy-API output, and the migrated logging configuration.
- **Upgrade decision record**: For each library, the documented target choice, rationale, licence
  check, API-migration notes, and risk (especially the Java 17 / unmaintained-library cases).
- **Excluded dependency**: db4o — explicitly out of scope, pinned and untouched, coordinated with
  feature 002.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: The application launches on Java 17 and completes its basic startup workflow (main
  window opens, menus/dialogs respond) with zero runtime errors attributable to an outdated library,
  including zero dependency-injection/bytecode-generation failures.
- **SC-002**: The end-of-life log4j 1.2.x artifact is absent from the resolved dependency tree, and
  the replacement logging library is a currently maintained release with no known unresolved
  high/critical CVEs at selection time.
- **SC-003**: Application log output after the upgrade is equivalent to before (same messages at the
  same levels reaching the same destinations), and output from libraries using the legacy logging
  API is still captured (no silent loss).
- **SC-004**: 100% of the in-scope open-source libraries are on a current maintained release, OR
  carry a documented, justified decision where no maintained release is viable; none remains on its
  original 2007–2011-era version without such a record.
- **SC-005**: The full existing test suite passes on Java 17 with the upgraded test framework, with
  the same number of tests discovered and executed as before the migration (none silently dropped),
  runnable without a live broker.
- **SC-006**: The build resolves exactly one version per library with no unresolved version
  conflicts, and completes offline with a warm cache.
- **SC-007**: Every in-scope upgraded dependency is Apache-2.0-compatible with its licence recorded,
  and no new copyleft obligation is introduced.
- **SC-008**: db4o is unchanged by this feature (same pinned version, no upgrade, no removal) and
  does not block the Java 17 launch or any other upgrade.
- **SC-009**: CI compiles and tests the upgraded project on every push/PR and reports results on the
  pull request, with no regression to the behaviour established by feature 001.
- **SC-010**: User-facing behaviour is unchanged apart from the intended effects — UI tables/forms,
  command-line options, and file read/write all behave as before the upgrades.

## Assumptions

- **Builds on feature 001**: this feature assumes 001 has landed and is authoritative — the Gradle
  build, the version-pinned manifest (`gradle/libs.versions.toml`), the Java 17 toolchain, the
  GitHub Actions CI, and the Dependabot configuration all exist and work. The upgrades are expressed
  as changes to that manifest. Because these artifacts are DRAFTS authored without a build
  environment, every version target below is **UNVERIFIED** against a public repository and must be
  confirmed during planning/implementation.
- **Baseline versions (as vendored / as mapped by 001)**: log4j `1.2.15`; Guava mapped to `r08`
  (from vendored snapshot `r144`); Guice `2.0` (from vendored snapshot `r564`); beansbinding
  `1.2.1`; BSAF `1.9`; Glazed Lists `1.7.0` (artifact `glazedlists_java15`); jgoodies-forms `1.2.0`;
  commons-cli `1.2` (mapped from snapshot `679881`); XOM `1.2.6`; JUnit `4.4`. The 001 mappings mean
  three libraries (commons-cli, Guava, Guice) are upgraded *from a mapped nearest-release baseline*,
  not from their literal vendored snapshot.
- **Logging strategy (decided 2026-06-10)**: replace the unmaintained `log4j:log4j 1.2.15` with the
  **reload4j** drop-in (`ch.qos.reload4j:reload4j`) — a patched, CVE-fixed, API-identical
  replacement. Existing `org.apache.log4j` call sites and log4j configuration are unchanged; this is
  a manifest-only swap that satisfies "no EOL/vulnerable logging dependency" with minimal risk.
- **Guice / Java 17 (decided 2026-06-10)**: upgrade to **Guice 7.x on `jakarta.inject`** (modern
  Guice ships its own current ASM, fixing the cglib failure of 2.0 on Java 17). This requires
  migrating **every** `javax.inject` annotation (`@Inject`, `@Named`, `@Provides`, `Provider`, etc.)
  across the codebase to `jakarta.inject` — a consequential, codebase-wide annotation migration that
  this feature must carry.
- **Guava / Glazed Lists (decided 2026-06-10)**: upgrade **Guava** to a current `33.x`-era release
  and **Glazed Lists** to its current maintained release (modern coordinate `com.glazedlists`,
  changed from the vendored `net.java.dev.glazedlists:glazedlists_java15`), absorbing the required
  call-site migration (e.g. Guava `Objects`/`MoreObjects`, collection-factory changes; Glazed Lists
  package/coordinate changes). Exact target versions remain (verify) against a public repository.
- **JUnit (decided 2026-06-10)**: migrate to **JUnit 5 (Jupiter)**, running the existing JUnit 4
  tests via the **Vintage** engine so they keep passing, and wiring the build with
  `useJUnitPlatform()`. New tests target Jupiter; existing tests may be migrated incrementally.
- **BSAF + beansbinding — retire (decided 2026-06-10)**: BSAF (Better Swing Application Framework)
  and JSR-295 beansbinding are abandoned; this feature **removes both dependencies** and migrates
  their roles into maintained code. ⚠ This is a substantial refactor, not a version bump: BSAF
  provides the application's lifecycle (`SingleFrameApplication`/`ApplicationContext`), the `@Action`
  framework, and `ResourceMap` resource injection; beansbinding provides JSR-295 property binding in
  dialogs/forms. Retiring them touches the UI/startup layer broadly and carries real behaviour risk
  (validated by the smoke launch). Because of its size, this sub-scope is a candidate to split into
  its own feature if it dominates 003 — flagged for the plan.
- **jgoodies-forms / XOM / commons-cli**: assumed to have straightforward current maintained
  releases (jgoodies Forms `1.9.x`, XOM `1.3.x`, commons-cli `1.x` current) with small or no API
  deltas; targets to be confirmed during planning.
- **db4o is excluded**: per the task, db4o is neither upgraded nor removed here; feature 002 owns it
  (removal / isolated read-only import). This feature coordinates with 002 but does not depend on it
  landing first for US1–US4, except that the Java 17 launch (US1) must not be blocked by db4o.
- **Validation method**: correctness is judged by the feature 001 CI (compile + existing tests on
  Java 17) plus a manual **smoke launch** of the application; there is no automated end-to-end UI
  test harness, so the smoke launch is the acceptance gate for UI-library behaviour. RvSnoop's TIBCO
  Rendezvous transport code (~15 files) is compiled/tested with the licensed TIBCO jars supplied to
  CI as in 001; the upgrades here are to open-source libraries, not the TIBCO libraries.
- **No build environment during authoring**: as DRAFT planning artifacts, no Gradle/JDK17/network/
  TIBCO-jar verification was performed; all target versions, coordinates, availability, and
  API-migration scopes are unverified and marked accordingly for planning.

## Out of Scope

- Upgrading, downgrading, or removing **db4o** (owned by feature 002).
- The Gradle build migration, CI, and Dependabot setup themselves (delivered by feature 001; this
  feature only changes the pinned versions within that build).
- Upgrading the **proprietary TIBCO Rendezvous** libraries or any other proprietary middleware
  (sourced externally per 001; never committed).
- Refactoring toward a **transport-agnostic core** or adding **TIBCO EMS / NATS** transports
  (separate features).
- New application features, UI redesign, or any user-facing behaviour change beyond running on
  Java 17 with current libraries and equivalent logging.
- Byte-exact message republish or message-model changes (owned by feature 002).
- Comprehensive automated UI/end-to-end test coverage (the smoke launch is the acceptance gate for
  UI-library behaviour; building such a harness is a separate effort).
