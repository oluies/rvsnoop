# Implementation Plan: Upgrade Dependencies to Current Versions

**Branch**: `003-dependency-upgrades` | **Date**: 2026-06-09 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/003-dependency-upgrades/spec.md`

## Summary

Upgrade the remaining open-source dependencies from their 2007–2011-era versions (as pinned by
feature 001) to current maintained releases, and resolve the Java-17 *runtime* incompatibilities
that feature 001 raised the floor to but could not fix. The hard blocker is the dependency
injection container: vendored **Guice 2.0** (old cglib/ASM) is the component most likely to fail
outright on a Java-17 runtime, so upgrading it to a Java-17-capable line is the MVP (US1). In
parallel, the **end-of-life, CVE-affected log4j 1.2.x** is replaced with a maintained logging stack
behind the project's existing single-class logging facade (`org.rvsnoop.Logger`), with a legacy-API
bridge so third-party libraries that log through the old API are still captured (US2). The remaining
OSS libraries (**Guava, Glazed Lists, beansbinding, BSAF, jgoodies-forms, commons-cli, XOM**) are
moved to current releases with call-site migrations where APIs changed (US3), and the **test
framework** is brought current (US4). All upgrades are expressed as edits to feature 001's pinned
manifest (`gradle/libs.versions.toml`); db4o is explicitly excluded and untouched, coordinated with
feature 002. Correctness is judged by the feature 001 CI (compile + existing tests on Java 17) plus
a manual smoke launch — there is no automated UI/E2E harness, so the smoke launch is the acceptance
gate for UI-library behaviour. Two concrete code chokepoints found in the source drive the risk
profile: `org.rvsnoop.Logger` (the single log4j seam) and two **internal/deprecated** library APIs
already in use — `com.google.inject.internal.ToStringBuilder` (removed in modern Guice) and
`com.google.common.base.Objects` (Guava `equals/hashCode` helper superseded by `MoreObjects`).

## Technical Context

**Language/Version**: Java — **Java 17 (LTS)** toolchain established by feature 001. This feature
fixes the *runtime* gap that the 001 toolchain bump exposed; it does not change the language level.

**Primary Dependencies** (in-scope OSS, baseline → target; targets **UNVERIFIED**, confirmed in
research / implementation):
- Logging: **log4j `1.2.15` → SLF4J API + a maintained backend** (default Logback) with the Log4j 1.x
  bridge for legacy call sites; **reload4j `1.2.x`** drop-in is the lighter-touch alternative.
- DI: **Guice `2.0` → current Java-17-capable line** (default Guice 5.x on `javax.inject`; 7.x on
  `jakarta.inject` is the flagged alternative) — **REQUIRED** for Java 17.
- **Guava** (mapped `r08`) **→ current `33.x`-era**.
- **Glazed Lists `1.7.0`** (`net.java.dev.glazedlists:glazedlists_java15`) **→ current**
  (`com.glazedlists:glazedlists`, a coordinate change).
- **beansbinding `1.2.1`** and **BSAF `1.9`** — unmaintained; default *pin-latest-viable-on-17*,
  else vendor-patched/replace (documented decision).
- **jgoodies-forms `1.2.0` → current**, **commons-cli `1.2` → current `1.x`**, **XOM `1.2.6` →
  `1.3.x`**.
- Test: **JUnit `4.4` → `4.13.2`** (default; JUnit 5 + Vintage flagged as the alternative).
- **Retain unchanged**: db4o (feature 002 owns it); EventBus (`org.bushe`); proprietary TIBCO
  `tibrvj.jar` / `TIBCOrt.jar` (externally sourced per 001, never committed).

**Storage**: N/A for this feature. (Project persistence is db4o today and DuckDB under feature 002;
neither is changed here — see Complexity Tracking for the 002 coordination.)

**Testing**: JUnit (4.4 today; bumped to 4.13.2). The current suite is 4 active test classes under
`src/test` plus the abstract `RecordLedgerTest` (excluded). Two classes still extend
`junit.framework.TestCase` (JUnit 3 style) — relevant to the JUnit 4 vs 5 decision. All tests MUST
run without a live broker (Constitution III) and are validated by the feature 001 CI on Java 17.

**Target Platform**: Cross-platform desktop JVM application; entry point
`org.rvsnoop.ui.RvSnoopApplication`. CI runs on GitHub-hosted runners (feature 001).

**Project Type**: Single desktop-app project. This feature is a build-manifest + targeted
source-migration change; it adds **no new runtime modules** and changes no user-facing feature.

**Performance Goals**: N/A (no runtime performance target introduced; "no behaviour drift" is the
bar — SC-010).

**Constraints**: No user-facing behaviour change beyond the intended effects (FR-014/SC-010); one
pinned version per library with no unresolved conflicts (FR-008/FR-009/SC-006); offline-capable
build with a warm cache after the bumps (FR-018/SC-006); every target Apache-2.0-compatible with no
new copyleft (FR-016/SC-007); db4o untouched (FR-015/SC-008).

**Scale/Scope**: ~10 OSS libraries retargeted in `gradle/libs.versions.toml`; call-site migrations
concentrated in a small set of files — the log4j seam (`org.rvsnoop.Logger` + `log4j.properties`),
the Guice internal-API site (`matchers/RvSnoopMatcherEditor.java`), Guava `Objects→MoreObjects`
sites, ~21 Glazed Lists files, 2 jgoodies-forms dialogs, 1 commons-cli site
(`ui/RvSnoopApplication.java`), ~9 XOM files, and ~17 BSAF (`org.jdesktop.application`) files.

**NEEDS CLARIFICATION**: none outstanding. The spec records five maintainer decisions as
`[CLARIFY]` informed defaults (logging strategy, Guice line/inject-namespace, Guava/Glazed Lists
targets, JUnit 4-vs-5, unmaintained-library handling); each has a chosen default that lets work
proceed, and each is resolved technically in Phase 0 research.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Evaluated against `.specify/memory/constitution.md` v1.0.0:

| Principle | Assessment | Status |
|-----------|------------|--------|
| I. Licensing & Provenance (Apache 2.0) | Every target must be **Apache-2.0-compatible with no NEW copyleft** (FR-016/SC-007); each licence recorded (FR-017). Net improvement: replacing EOL log4j and moving off ancient releases. Pre-existing copyleft-adjacent licences (Glazed Lists LGPL/MPL — already shipped) are not *introduced* here; the Glazed Lists coordinate move stays on a compatible licence (verify). Source files touched keep the ASL 2.0 header. | ✅ PASS (improves posture) |
| II. Transport-Agnostic Core | Pure dependency/version work; no change to the record model, ledger, matchers, or UI architecture, and no coupling to a messaging system added (FR-014/SC-010). The TIBCO transport code is recompiled against unchanged APIs. | ✅ PASS (neutral) |
| III. Tests for Domain & Transport Logic | The existing JUnit suite is preserved and every test stays discovered/executed (FR-010/SC-005); the upgraded suite runs without a live broker (FR-011) and validates the production-code upgrades. | ✅ PASS |
| IV. Reproducible, Automated Build & CI | Inherits feature 001: every push/PR compiles + tests on Java 17 (FR-012/SC-009) and the build stays offline-capable with a warm cache after the bumps (FR-018/SC-006). | ✅ PASS (depends on 001) |
| V. Dependency Currency & Supply-Chain Hygiene | This feature **is** the realization of Principle V: stale/EOL/vulnerable libraries moved current; one pinned version each (FR-008); transitive conflicts surfaced and resolved (FR-009); Dependabot keeps tracking at the new versions (FR-013). | ✅ PASS (core intent) |

**Gate result: PASS** (and directly advances Principles I & V). No principle is violated; the
material risks are upgrade-mechanics, captured in Complexity Tracking and Phase 0 research.

## Project Structure

### Documentation (this feature)

```text
specs/003-dependency-upgrades/
├── plan.md              # This file (/speckit-plan)
├── research.md          # Phase 0 output — per-library target/migration decisions + Java-17 compat
├── data-model.md        # Phase 1 output — the upgrade-decision "entities" (manifest, decision records)
├── quickstart.md        # Phase 1 output — how to validate each upgrade (smoke launch + tests + CI)
├── contracts/           # Phase 1 output — the dependency / CI / logging-behaviour contract
│   └── dependency-and-ci-contract.md
└── tasks.md             # Phase 2 output (/speckit-tasks — NOT created here)
```

### Source Code (repository root)

This feature edits the feature-001 manifest and migrates a bounded set of call sites. No files are
added to the runtime tree except possibly a logging-config file; `src/` layout is unchanged. Paths
below are the **actual** files found in the source tree.

```text
# Modified — build manifest (feature 001 artifacts)
gradle/libs.versions.toml     # retarget logging, guice, guava, glazedlists, beansbinding, bsaf,
                              #   jgoodies-forms, commons-cli, xom, junit; resolution rules for
                              #   transitive conflicts (ASM/cglib/SLF4J); db4o pin UNCHANGED
build.gradle.kts              # dependency wiring: SLF4J/bridge, glazedlists coordinate change,
                              #   guice inject-namespace, resolutionStrategy.force where needed

# Modified — logging migration (US2): single seam in the codebase
src/main/org/rvsnoop/Logger.java     # facade over org.apache.log4j.Logger/Level → SLF4J API
src/main/log4j.properties            # → logback/log4j2 config (or kept verbatim if reload4j chosen)

# Modified — Guice migration (US1)
src/main/org/rvsnoop/matchers/RvSnoopMatcherEditor.java  # drop com.google.inject.internal.ToStringBuilder
src/main/org/rvsnoop/Application.java                     # com.google.inject.* (Guice/Injector/Module)
src/main/org/rvsnoop/ui/RvSnoopApplication.java           # Guice bootstrap + commons-cli parsing
src/main/org/rvsnoop/ProjectService.java                  # @Inject sites
src/main/org/rvsnoop/Connections.java                     # @Inject sites
src/main/org/rvsnoop/ui/RecordLedgerFormat.java           # @Inject sites
src/main/rvsnoop/RecordTypes.java                         # @Inject sites
#   (+ inject-namespace switch javax→jakarta ONLY if Guice 7.x is selected — flagged decision)

# Modified — Guava migration (US3): Objects→MoreObjects for equals/hashCode helper sites
src/main/rvsnoop/RvConnection.java, RecordType.java, RecordMatcher.java, RecordSelection.java,
src/main/rvsnoop/SubjectElement.java, RecordTypes.java
src/main/org/rvsnoop/RvMessageTreeNode.java, RvFieldTreeNode.java, XMLTreeNode.java, NLSUtils.java,
src/main/org/rvsnoop/UserPreferences.java, ProjectService.java
src/main/org/rvsnoop/ui/FooterPanel.java, RecordLedgerFormat.java
src/main/org/rvsnoop/actions/ExportToFile.java
src/main/org/rvsnoop/matchers/{DataAccessorFactory,PredicateFactory,DataAccessor,Predicate}.java
#   (Preconditions.checkArgument/checkNotNull sites are stable across the bump — no change expected)

# Modified — other UI/XML/CLI libraries (US3): ~21 Glazed Lists files (ca.odell.glazedlists.*),
#   2 jgoodies-forms dialogs, ~9 XOM (nu.xom.*) files, ~17 BSAF (org.jdesktop.application) files
src/main/.../<glazedlists, jgoodies, xom, bsaf, beansbinding call sites>  # migrate iff API changed

# Modified — test framework (US4)
src/test/org/rvsnoop/InMemoryLedgerTest.java, FilteredLedgerViewTest.java,
src/test/org/rvsnoop/NLSUtilsTest.java, RecordLedgerTest.java (+ NLSUtilsTestTarget.java)
#   junit 4.4→4.13.2; the two junit.framework.TestCase classes stay compilable (JUnit 4 keeps the
#   legacy API) — only rewritten if JUnit 5 is selected

# UNCHANGED (explicitly out of scope)
gradle/libs.versions.toml :: db4o pin   # FR-015 — neither upgraded nor removed (feature 002 owns it)
src/.../com.tibco.* (15 files)          # proprietary transport; recompiled, APIs unchanged
```

**Structure Decision**: Keep feature 001's single-project Gradle build and version catalog; this
feature changes pinned versions/coordinates in `gradle/libs.versions.toml`, adds a
`resolutionStrategy`/`force` block in `build.gradle.kts` to satisfy FR-009 (single ASM/cglib/SLF4J
on the path), and migrates the bounded call sites above. The logging change is funnelled through the
**single existing facade** `org.rvsnoop.Logger`, minimizing blast radius — the rest of the codebase
logs through that facade, so swapping its backend (and adding a legacy-API bridge for third-party
output) satisfies FR-004/005/006 without touching every caller. db4o's catalog entry is left exactly
as feature 001 pinned it.

## Complexity Tracking

> Real risks carried into implementation. None blocks the Constitution gate, but all need active
> management; the cross-feature ones (001, 002) are the entanglements called out in the task.

| Item | Why it arises | Handling / simpler alternative rejected |
|------|---------------|-----------------------------------------|
| **Guice 2.0 → Java-17 line (US1, the MVP blocker)** | Guice 2.0's cglib/ASM cannot proxy Java-17 bytecode → likely hard runtime failure; this is the single un-launchable risk. The code also uses **`com.google.inject.internal.ToStringBuilder`** (an *internal* API removed in modern Guice — a guaranteed compile break). | Phase 0 picks a Java-17-capable Guice line; default **5.x (javax.inject)** to avoid a project-wide annotation churn, with **7.x (jakarta.inject)** as a flagged decision. The internal-API site is rewritten to a public equivalent. Validate the object graph wires on 17 (no `IllegalAccessError`/`InaccessibleObjectException`) before anything else. Simpler alternative (keep Guice 2.0, add `--add-opens`) rejected — old cglib cannot emit JDK-17 proxies regardless of opens. |
| **log4j 1.2.x EOL/CVE replacement + legacy-API bridge (US2)** | `org.apache.log4j` is EOL with known CVEs; the app uses `Level`/`Logger` directly in `org.rvsnoop.Logger`, and third-party libs may log through the old API. | Single-seam migration: rewrite `org.rvsnoop.Logger` to SLF4J, migrate `log4j.properties` to the chosen backend's config, add the **Log4j-1.2 bridge** so legacy-API output is still captured (FR-006). Alternative, lower-effort path **reload4j** (CVE-patched 1.2 drop-in) keeps config/code verbatim — flagged `[CLARIFY]`; the spec accepts either. |
| **Guava / Glazed Lists large major jumps (US3)** | Guava `r08`→`33.x` removes/renames APIs (the in-use **`com.google.common.base.Objects`** `equals/hashCode` helper is superseded by `MoreObjects`); Glazed Lists `1.7`→current is a **coordinate change** (`net.java.dev.glazedlists:glazedlists_java15` → `com.glazedlists:glazedlists`) with package/API churn affecting ~21 files and the whole record table/filter stack. | Phase 0 pins exact targets; migrate `Objects→MoreObjects` at the enumerated sites (`Preconditions` is stable); for Glazed Lists, the smoke launch + table/filter scenarios are the behaviour gate (no automated UI test). Biggest *breadth* of change; isolate from US1 (P2, after the app launches). |
| **Unmaintained BSAF + beansbinding may have no Java-17 release (edge case)** | BSAF (`org.jdesktop.application`, ~17 files — it underpins the application lifecycle and resource injection) and JSR-295 beansbinding are abandoned; a clean current release may not exist. | Default **pin-latest-viable-on-17**; if none runs, escalate to **vendor-patched build or replacement**, recorded as an upgrade-decision (FR-001/FR-017). Availability is itself **VERIFY-AVAIL** (mirrors 001's BSAF note). This is the most likely place the feature needs a documented exception rather than a clean bump. |
| **Transitive version conflict (ASM/cglib/Guava/SLF4J)** | Upgrading one library can pull a conflicting transitive (e.g. competing ASM from Guice vs another lib, or two SLF4J majors). FR-009 forbids a silent pick. | Build uses `resolutionStrategy.force` / catalog constraints to pin exactly one version each; CI dependency report surfaces conflicts. Validated by SC-006 (one version per library, no unresolved conflict). |
| **Cross-feature: entanglement with feature 001** | These upgrades *are* edits to 001's manifest/toolchain and reuse 001's CI; 001's snapshot→release mappings (commons-cli, Guava, Guice) are the **baselines** the deltas are measured from. If 001 has not fully landed, this feature has no manifest to edit. | Treat 001 as a hard predecessor (spec Assumptions). 001 deliberately left the Java-17 *runtime* compat of Guice/db4o as a documented seam to this feature; this feature closes the Guice half of that seam. Measure every delta from the 001-mapped baseline, not the literal vendored snapshot. |
| **Cross-feature: coordination with feature 002 (db4o)** | db4o is excluded here but co-resident: 002 removes db4o from the hot path / keeps it import-only. A change here must not touch db4o nor be blocked by it. | db4o's catalog pin is left **exactly as 001 set it** (FR-015/SC-008); the Java-17 launch (US1) must not be blocked by db4o (if db4o cannot run on 17, that is 002's problem, isolated to its import path — this feature only requires the *app* to launch, which the Guice fix delivers). No ordering dependency on 002 landing first for US1–US4. |
| **JUnit 4-vs-5 + JUnit-3-style tests (US4)** | Two test classes extend `junit.framework.TestCase` (JUnit 3 API). A JUnit-5 move would need the Vintage engine and/or rewrites; the in-place 4.13.2 bump keeps them compiling. | Default **JUnit 4.13.2** (CVE-fixed, no rewrites — JUnit 4 still exposes the legacy `junit.framework` API). JUnit 5 is the flagged alternative (Vintage engine + build wiring), deferred unless the maintainer selects it. Either way every existing test must stay discovered/executed (FR-010/SC-005). |
| **No automated UI/E2E harness for behaviour drift** | Major bumps (Guava, Glazed Lists, Guice, beansbinding) can compile yet change a default/behaviour; the project has no E2E UI tests. | The **manual smoke launch** is the explicit acceptance gate for UI-library behaviour (spec Assumptions); quickstart.md enumerates the smoke scenarios per library. Building an E2E harness is out of scope. |
| **DRAFT authored without a build environment** | No Gradle/JDK17/network/TIBCO jars were available; all target versions/coordinates/availability and migration scopes are **UNVERIFIED**. | Every version/coordinate in research.md is marked **(verify)**; confirmation against the public repository and a real Java-17 build is an implementation-phase step, not done here. |
