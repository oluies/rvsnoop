# Phase 0 Research: Upgrade Dependencies to Current Versions

**Date**: 2026-06-09 · **Feature**: 003-dependency-upgrades

Resolves the technical unknowns behind each upgrade. Every version, coordinate, availability claim,
and migration-scope estimate is marked **(verify)** — these are best-known values authored without a
build environment (no Gradle/JDK17/network/public-repo/TIBCO jars). They must be confirmed against
the public repository and a real Java-17 build during implementation. Baselines are the versions
**as feature 001 pinned/mapped them**, not the literal vendored snapshots.

---

## R1. Guice 2.0 → Java-17-capable line (US1, the MVP blocker)

- **Decision**: Upgrade Guice to a **current Java-17-capable line**. Default **Guice 5.1.x** which
  keeps the `javax.inject` annotation namespace and ships a modern, JDK-17-capable bytecode
  generator (Guice no longer relies on the old standalone cglib that fails on 17) **(verify
  latest 5.x)**. The flagged alternative is **Guice 7.x**, which moved to the **`jakarta.inject`**
  namespace — a consequential decision touching every `@Inject` site.
- **Rationale**: The vendored Guice 2.0's old cglib/ASM cannot generate proxies for Java-17
  bytecode, so the object graph fails to wire at runtime — the single un-launchable risk (US1). A
  5.x line is the smallest change that runs on 17 *and* preserves the existing
  `com.google.inject.Inject` / `javax.inject` imports already in the code, avoiding a project-wide
  annotation rewrite.
- **Concrete code impact found in the source**:
  - `com.google.inject.internal.ToStringBuilder` is used in
    `src/main/org/rvsnoop/matchers/RvSnoopMatcherEditor.java` — an **internal** Guice API removed in
    modern Guice → guaranteed compile break; rewrite to a public equivalent (e.g.
    `MoreObjects.toStringHelper`, also resolving R3, or a hand-written `toString`).
  - `@Inject` / module / `Injector` sites: `Application.java`, `ui/RvSnoopApplication.java`,
    `ProjectService.java`, `Connections.java`, `ui/RecordLedgerFormat.java`,
    `rvsnoop/RecordTypes.java`. All currently import `com.google.inject.*` (not `javax.inject`); 5.x
    keeps these working.
- **Annotation-namespace note (the `[CLARIFY]`)**: choosing 7.x requires migrating `@Inject` (and
  any `@Singleton`/`@Named`) from `javax.inject`/`com.google.inject` to `jakarta.inject`, plus
  ensuring no other library still binds `javax.inject`. Defer to 5.x unless the maintainer wants the
  jakarta move now.
- **Validation**: launch on Java 17 and confirm the full graph wires with **no**
  `IllegalAccessError` / `InaccessibleObjectException` / bytecode-generation failure (SC-001); run
  DI-wired tests (US1 acceptance #3).
- **Alternatives considered**: keep Guice 2.0 + JVM `--add-opens` (rejected — opens does not make
  old cglib emit JDK-17 proxies); replace Guice with another DI container (rejected — far larger
  blast radius than a version bump). **License**: Apache-2.0 (verify) — compatible.

## R2. log4j 1.2.15 → maintained logging stack (US2)

- **Decision (default)**: Replace `log4j:log4j:1.2.15` with **SLF4J API + Logback backend**
  **(verify latest stable of each)**, and add the **`log4j-1.2-api` bridge** (Log4j 2's 1.x bridge)
  *or* SLF4J's `log4j-over-slf4j` so any third-party code calling `org.apache.log4j.*` is still
  captured (FR-006). The migration is funnelled through the **single existing seam**
  `src/main/org/rvsnoop/Logger.java`, which today wraps `org.apache.log4j.Logger` and uses
  `org.apache.log4j.Level`.
- **Decision (flagged lighter-touch alternative `[CLARIFY]`)**: **reload4j** — a CVE-patched,
  drop-in `log4j 1.2.x`-compatible artifact (`ch.qos.reload4j:reload4j` **(verify coordinate)**).
  This keeps `org.rvsnoop.Logger`, every `org.apache.log4j.*` import, and `log4j.properties` exactly
  as-is, fixing only the CVEs — minimal effort, no facade migration. Trade-off: modern facade +
  future-proofing (SLF4J/Logback) vs. minimal-change drop-in (reload4j). The spec accepts either.
- **Config migration**: `src/main/log4j.properties` → Logback `logback.xml` (or Log4j2 config) under
  the SLF4J path, preserving levels/appenders/targets (FR-005); **unchanged** if reload4j is chosen.
- **Rationale**: log4j 1.2.x is EOL with known CVEs (SocketServer/JMSAppender/SMTPAppender
  deserialization) — the highest-risk *security* item (US2). A single-seam swap keeps the blast
  radius to one class plus the config file. The bridge prevents silent log loss from libraries on
  the old API.
- **Validation**: dependency manifest shows no `log4j:log4j:1.2.x` and a maintained backend with no
  unresolved high/critical CVEs at selection time (SC-002); running app emits the same
  messages/levels/destinations and legacy-API output is still captured (SC-003).
- **License**: SLF4J (MIT), Logback (EPL-1.0 **or** LGPL-2.1 dual — EPL is Apache-compatible;
  **verify** the dual-licence choice is acceptable under Principle I), reload4j (Apache-2.0). Record
  the chosen stack's licence (FR-016/FR-017).
- **Alternatives considered**: Log4j 2 core directly as the backend (heavier than Logback for a
  desktop app, but viable); java.util.logging (the j.u.l support classes were just removed from the
  repo per recent commits — not a fit). Confirm with maintainer via the `[CLARIFY]`.

## R3. Guava (mapped r08) → current 33.x-era (US3)

- **Decision**: Upgrade to a current **Guava 33.x** release **(verify latest)**. Migrate the in-use
  **`com.google.common.base.Objects`** `equals/hashCode` helper to **`MoreObjects`** /
  `java.util.Objects` where the old `Objects.equal`/`hashCode` methods were removed or moved.
- **Concrete code impact found in the source** (`com.google.common.*` imports):
  - `com.google.common.base.Objects` is imported by `rvsnoop/RvConnection.java` (and similar
    value-type classes) — its `toStringHelper`/equality helpers were superseded by `MoreObjects`;
    migrate those sites.
  - `com.google.common.base.Preconditions.checkArgument/checkNotNull` (static imports in
    `RvConnection.java` and elsewhere) are **stable** across the jump — no change expected.
  - Other `com.google.common` users (≈20 files incl. `ProjectService`, `UserPreferences`,
    `NLSUtils`, tree-node classes, matchers, `RecordType`, `RecordMatcher`, `RecordSelection`,
    `SubjectElement`, `RecordTypes`, `ui/FooterPanel`, `ui/RecordLedgerFormat`,
    `actions/ExportToFile`) compile against stable collection/`base` APIs unless they touch a removed
    method — confirm during compile.
- **Rationale**: r08-era Guava is ancient; 33.x is maintained and Java-17-clean. The migration is
  narrow because the only widely-removed API in use is the `Objects` helper.
- **Validation**: compiles on 17 with migrated call sites (US3 acceptance #1); tests + smoke launch
  show unchanged behaviour (SC-010). **License**: Apache-2.0 — compatible.
- **Alternatives considered**: pin an intermediate Guava (rejected — still stale, defeats the goal);
  remove Guava in favour of JDK equivalents (rejected — far larger change, out of scope).

## R4. Glazed Lists 1.7.0 → current (coordinate change) (US3)

- **Decision**: Upgrade to the current maintained Glazed Lists release; **the artifact coordinate
  moves** from `net.java.dev.glazedlists:glazedlists_java15:1.7.0` to **`com.glazedlists:glazedlists`**
  **(verify coordinate + latest version)**. Migrate any removed/renamed `ca.odell.glazedlists.*` API
  used across the ~21 files that import it.
- **Rationale**: Glazed Lists powers the entire record table + filter/search stack
  (`EventList<Record>`, `Matcher<Record>`, `FilteredLedgerView`). It is a 2007-era release; the
  modern line is maintained and Java-17-clean but has package/coordinate and some API churn.
- **Validation**: the **smoke launch** is the behaviour gate (no automated UI test) — open the main
  window and confirm sorting, filtering, selection, and data binding on the record table behave as
  before (US3 acceptance #3; SC-010). Compile surfaces removed/renamed APIs first.
- **License**: Glazed Lists is **LGPL-2.1 / MPL-1.1 dual** (already shipped; pre-existing, not newly
  introduced — MPL is Apache-compatible). Confirm the new coordinate keeps a compatible licence and
  record it (FR-016/FR-017); flag to the maintainer if the dual-licence posture changed.
- **Alternatives considered**: stay on 1.7 (rejected — fails the currency goal and Java-17 hygiene);
  replace Glazed Lists with a custom table model (rejected — huge blast radius, owned by other work).

## R5. Unmaintained UI libraries: BSAF & beansbinding (US3, edge case)

- **Decision (default)**: **Pin the latest viable release that runs on Java 17** for **BSAF**
  (`org.bsaf:bsaf` / `org.jdesktop.application`, ~17 files — it underpins the application lifecycle,
  `@Action`s, and resource injection) and **JSR-295 beansbinding**
  (`org.jdesktop:beansbinding:1.2.1`). If no release runs on 17, escalate to a **vendor-patched
  build or replacement**, recorded as an upgrade-decision (FR-001/FR-017).
- **Rationale**: Both are effectively abandoned with no recent releases; their *availability* on a
  public repository is itself uncertain — **VERIFY-AVAIL** (mirrors feature 001's BSAF note). They
  load as old bytecode but must be exercised on 17 to confirm no reflective-access breakage.
- **Risk**: this is the most likely place the feature needs a **documented exception** rather than a
  clean bump; if BSAF cannot run on 17, it could block the smoke launch even after the Guice fix
  (BSAF drives `RvSnoopApplication` lifecycle). Validate early, alongside US1.
- **Validation**: app launches and the BSAF-driven lifecycle/actions and beansbinding-bound dialogs
  behave as before (SC-001/SC-010). **License**: BSAF BSD-style; beansbinding (LGPL/BSD per the
  jdesktop release — **verify**) — record and confirm Apache-compatibility.
- **Alternatives considered**: drop BSAF and rewire the app lifecycle (rejected — out of scope, huge
  change); leave beansbinding at 1.2.1 with a documented exception (acceptable fallback if no 17
  release exists).

## R6. jgoodies-forms, commons-cli, XOM (US3)

- **Decision**: Straightforward bumps to current maintained releases:
  - **jgoodies Forms** `com.jgoodies:forms:1.2.0` → current `com.jgoodies:jgoodies-forms:1.9.x`
    **(verify coordinate change + version)**; used in 2 dialogs
    (`rvsnoop/ui/RvConnectionDialog.java`, `rvsnoop/ui/RvDetailsPanel.java`).
  - **commons-cli** `1.2` (001-mapped from snapshot 679881) → current `1.x` **(verify latest)**;
    single site `org.rvsnoop/ui/RvSnoopApplication.java` — watch for the deprecated
    `OptionBuilder` → `Option.builder()` API change.
  - **XOM** `1.2.6` → `1.3.x` **(verify latest)**; ~9 `nu.xom.*` files (project/config read-write).
- **Rationale**: these have clear current maintained releases with small or no API deltas; low risk.
- **Validation**: command-line options parse/apply as before (US3 acceptance #4); XML round-trip
  equivalent (US3 acceptance #5); forms dialogs render/bind as before (smoke launch). **License**:
  jgoodies Forms (BSD), commons-cli (Apache-2.0), XOM (LGPL-2.1 — already shipped; **verify**
  Apache-compatibility and record).
- **Alternatives considered**: none material; these are routine currency bumps.

## R7. Test framework: JUnit 4.4 → 4.13.2 (US4)

- **Decision (default)**: In-place bump **JUnit `4.4` → `4.13.2`** **(verify latest 4.x)** — CVE-fixed
  (the older 4.x `TemporaryFolder` issue), maintained, no test rewrites. JUnit 4 still exposes the
  legacy `junit.framework` API, so the two classes that extend `junit.framework.TestCase`
  (`InMemoryLedgerTest`, `FilteredLedgerViewTest` — **verify which**) keep compiling/running.
- **Decision (flagged alternative `[CLARIFY]`)**: **JUnit 5 (Jupiter)** with the **Vintage engine**
  to keep running the legacy `TestCase` classes, plus build wiring (`useJUnitPlatform()`). More
  modern but more change; deferred unless the maintainer selects it.
- **Rationale**: JUnit 4.4 (2007) is far behind; the in-place 4.13.2 bump is the lowest-risk way to
  keep the safety net healthy and CI-compatible while leaving the production-code upgrades to carry
  the risk.
- **Validation**: every existing test stays discovered and executed (no test silently dropped),
  same count as before (SC-005); CI reports results on the PR as in 001 (FR-012). **License**:
  JUnit 4 (EPL-1.0), JUnit 5 (EPL-2.0) — Apache-compatible.
- **Test inventory found**: `src/test/org/rvsnoop/` — `InMemoryLedgerTest`, `FilteredLedgerViewTest`,
  `NLSUtilsTest` (+ `NLSUtilsTestTarget` helper), and abstract `RecordLedgerTest` (excluded from the
  run per feature 001).
- **Alternatives considered**: stay on 4.4 (rejected — CVE + currency); jump straight to JUnit 5
  without Vintage (rejected — would silently drop the `TestCase` classes, violating SC-005).

## R8. Single-version resolution & transitive-conflict handling (FR-008/FR-009)

- **Decision**: Express every OSS dependency as **one pinned entry** in
  `gradle/libs.versions.toml`; add a `resolutionStrategy.force` (or catalog `constraints`) block in
  `build.gradle.kts` for the libraries most likely to clash transitively — **ASM/cglib** (Guice
  vs others), **Guava**, **SLF4J** (one major across the logging stack + any bridges). Enable a
  Gradle dependency-conflict report in CI so conflicts are surfaced, never silently picked.
- **Rationale**: FR-009 / Constitution Principle V require exactly one version per library and an
  explicit resolution. Modern Guice bundles/relocates its ASM, reducing the classic cglib clash, but
  the logging bridges + Guava are the realistic conflict points.
- **Validation**: dependency report shows one version per library, no unresolved conflict (SC-006).
- **Alternatives considered**: let Gradle's default "newest wins" decide (rejected — that is the
  "silently picked" outcome FR-009 forbids).

## R9. Offline-capable build after bumps & Dependabot continuity (FR-018/FR-013)

- **Decision**: After retargeting the catalog, confirm the build still completes **offline with a
  warm cache** (feature 001 / Principle IV), and that **Dependabot** (already configured by 001 for
  the `gradle` ecosystem) now tracks the new versions and proposes future updates.
- **Rationale**: the bumps must not regress 001's reproducibility/offline guarantee or its
  automated-update mechanism.
- **Validation**: warm-cache offline build succeeds (SC-006); Dependabot continues to open update
  PRs against the new pins (FR-013).

## R10. db4o exclusion & coordination with feature 002 (FR-015)

- **Decision**: Leave db4o's catalog entry **exactly as feature 001 pinned it** — neither upgraded
  nor removed here. Coordinate with feature 002, which owns db4o (removal / isolated read-only
  import).
- **Rationale**: FR-015/SC-008 require zero db4o change in this feature. The Java-17 launch (US1) is
  delivered by the Guice fix and must not be blocked by db4o; if db4o itself cannot run on 17, that
  is feature 002's concern, isolated to its import path (this feature only needs the *application* to
  launch and wire, which Guice 5.x provides).
- **Validation**: db4o version unchanged; app launches on 17 regardless of db4o (SC-008).
- **Alternatives considered**: none — exclusion is mandated by the task and spec.

---

## Resolved unknowns summary

No outstanding NEEDS CLARIFICATION. The five spec-level `[CLARIFY]` defaults (logging strategy,
Guice line/inject namespace, Guava/Glazed Lists targets, JUnit 4-vs-5, unmaintained-library
handling) each have a chosen default that lets work proceed. The items to de-risk **earliest** are
**R1** (Guice on Java 17 — the launch blocker, plus its internal-API compile break) and **R5** (BSAF
running on Java 17 — the most likely place a documented exception is needed). Every version,
coordinate, and availability claim is **(verify)** against a real build environment.
