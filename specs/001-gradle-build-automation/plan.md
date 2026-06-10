# Implementation Plan: Gradle Build Migration & Automation Foundation

**Branch**: `001-gradle-build-automation` | **Date**: 2026-06-09 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/001-gradle-build-automation/spec.md`

## Summary

Replace the Apache Ant build (`build.xml`) with a Gradle build that resolves open-source
dependencies from a pinned, declarative manifest instead of the jars vendored in `lib/`, while
keeping proprietary TIBCO libraries out of the repository and externally sourced. Add a GitHub
Actions workflow that compiles and tests every push and pull request (with the licensed TIBCO
jars supplied from secured storage so the full project builds), and add Dependabot for the
Gradle and GitHub Actions ecosystems. Released dependencies keep their current versions; the
three vendored *snapshot* jars (commons-cli, Guava, Guice) are pinned to their nearest public
release, and the minimum Java version is raised to **17** via Gradle toolchains.

## Technical Context

**Language/Version**: Java — current build targets bytecode 1.5; this feature raises the
minimum/target to **Java 17 (LTS)** built via Gradle Java toolchains.

**Primary Dependencies** (current vendored versions in `lib/`, to be expressed as a Gradle
manifest): log4j 1.2.15, beansbinding 1.2.1, bsaf 1.9, commons-cli (snapshot 679881),
db4o 8.0.160.14822, eventbus 1.4, glazedlists 1.7.0, guava (snapshot r144), guice (snapshot
r564), jgoodies-forms 1.2.0, xom 1.2.6, junit 4.4 (test). Proprietary (not committed,
externally sourced): TIBCO Rendezvous `tibrvj.jar`, TIBCO TRA SDK `TIBCOrt.jar`.

**Storage**: N/A for this feature (app uses db4o at runtime; unchanged here).

**Testing**: JUnit 4.4 (5 test classes under `src/test`, `RecordLedgerTest` is abstract and
excluded). Equivalent of the Ant `test` target, run by Gradle `test` and by CI.

**Target Platform**: Cross-platform desktop JVM application; entry point
`org.rvsnoop.ui.RvSnoopApplication`. CI runs on GitHub-hosted runners.

**Project Type**: Single desktop-app project (build/automation feature — no new runtime modules).

**Performance Goals**: N/A (no runtime performance target introduced).

**Constraints**: Offline-capable build (warm cache); proprietary jars never committed nor
exposed in logs/artifacts; build outputs equivalent to the current Ant targets (compile, test,
jar, dist, javadoc, static analysis).

**Scale/Scope**: ~one build definition, one CI workflow, one Dependabot config; ~12 OSS
dependencies to map; 15 source files reference `com.tibco.*`.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Evaluated against `.specify/memory/constitution.md` v1.0.0:

| Principle | Assessment | Status |
|-----------|------------|--------|
| I. Licensing & Provenance (Apache 2.0) | New build files (Gradle scripts, workflows) MUST carry the ASL 2.0 header; all OSS deps remain those already shipped; TIBCO jars stay out of the repo and out of logs/artifacts. | ✅ PASS |
| II. Transport-Agnostic Core | This feature does not touch the messaging/UI architecture; it MUST NOT change runtime behaviour (FR-012). No regression to transport separation. | ✅ PASS (neutral) |
| III. Tests for Domain & Transport Logic | Existing JUnit suite is preserved and run by Gradle and by CI; no tests removed. | ✅ PASS |
| IV. Reproducible, Automated Build & CI | This feature *is* the realization of this principle (declared manifest, offline-capable, CI on every push/PR blocking merge). | ✅ PASS (core intent) |
| V. Dependency Currency & Supply-Chain Hygiene | Single pinned version per library; Dependabot enabled for Gradle + Actions; adding deps justified. | ✅ PASS (core intent) |

**Gate result: PASS.** Two risks are carried in Complexity Tracking (Java 17 vs. no-upgrade
collision; pre-existing copyleft-adjacent dependency licenses) — neither blocks the gate but
both must be tracked.

## Project Structure

### Documentation (this feature)

```text
specs/001-gradle-build-automation/
├── plan.md              # This file (/speckit-plan)
├── research.md          # Phase 0 output — dependency coordinate mapping + Java 17 compat
├── data-model.md        # Phase 1 output — config "entities" (manifest, CI, Dependabot)
├── quickstart.md        # Phase 1 output — how to validate the migrated build + CI
├── contracts/           # Phase 1 output — build-task & CI-trigger contracts
│   └── build-and-ci-contract.md
├── checklists/
│   └── requirements.md  # Spec quality checklist (from /speckit-specify)
└── tasks.md             # Phase 2 output (/speckit-tasks — NOT created here)
```

### Source Code (repository root)

The migration is additive at the root and removes the Ant build once parity is confirmed.
Existing `src/` layout is unchanged.

```text
# Added
build.gradle(.kts)            # Root Gradle build (application + java + pmd + spotbugs plugins)
settings.gradle(.kts)         # Project/settings, project name "rvsnoop"
gradle/
├── libs.versions.toml        # Version catalog: pinned coordinates for all OSS deps
└── wrapper/                  # Gradle wrapper (gradlew, gradlew.bat, wrapper jar+props)
gradle.properties             # Toolchain / build properties (replaces build.properties defaults)
.github/
├── workflows/ci.yml          # CI: compile + test on push/PR (TIBCO jars from secured storage)
└── dependabot.yml            # Dependabot: gradle + github-actions ecosystems

# Source tree (unchanged)
src/main/...                  # org.rvsnoop.* and rvsnoop.* (entry: org.rvsnoop.ui.RvSnoopApplication)
src/test/...                  # JUnit tests
src/resources/...             # icons/banners packaged into the jar
etc/rvsnoop.pmd               # PMD ruleset (referenced by the Gradle pmd task)
bin/                          # launch scripts (kept; may be regenerated by application plugin)

# Removed once Gradle reaches parity
build.xml                     # Ant build (FR-013: removed or clearly redirected)
lib/*.jar                     # vendored OSS jars (replaced by the version catalog; SC-007)
```

**Structure Decision**: Single-project Gradle build at the repository root mirroring the
existing single-module Ant project. Dependencies are declared in a Gradle **version catalog**
(`gradle/libs.versions.toml`) for one pinned version per library. Proprietary TIBCO jars are
referenced as `compileOnly`/`testRuntimeOnly` dependencies resolved from an externally
configured location (local path property and/or a secured CI-provided directory), never from
the repo. Static analysis uses the Gradle `pmd` and `spotbugs` plugins (SpotBugs is the
maintained successor to the FindBugs the Ant build used).

## Complexity Tracking

> Risks/justifications carried forward; neither blocks the Constitution gate.

| Item | Why it arises | How it is handled / simpler alternative rejected |
|------|---------------|--------------------------------------------------|
| **Java 17 vs. "no upgrades"** collision | Guice r564 (≈2.0, uses old cglib/ASM) and db4o 8.0 may fail to run on Java 17 even though their *bytecode* loads; the spec forbids general upgrades. | Phase 0 verifies each dependency on Java 17. If a dependency genuinely cannot run on 17, the **minimal** compatible upgrade is a documented exception (recorded in research.md), surfaced to the maintainer rather than decided silently. Simpler alternative (keep Java 8/11) rejected because the maintainer chose 17. |
| **Snapshot→release mapping introduces drift** | commons-cli/Guava/Guice were vendored as snapshots with no public coordinate. | Map each to the nearest release (Phase 0), document the substitution; covered by FR-002 and SC-002. Keeping the exact snapshot bytes (local-file dep) was the alternative the maintainer rejected in clarification. |
| **Pre-existing dependency licenses** (db4o GPL/commercial dual; glazedlists LGPL/MPL) | Principle I forbids *introducing* copyleft deps; these are pre-existing, not introduced here. | Documented as existing state in research.md; no change in this feature. Flagged for a future licensing review, not resolved here. |
| **PMD 4.2.2 ruleset vs modern PMD** | `etc/rvsnoop.pmd` targets the ancient PMD 4.2 rule syntax. | Phase 0 decides: run the modern Gradle `pmd` plugin (may require migrating the ruleset) vs. pin an old PMD toolversion. Static-analysis parity is "report generated", not "zero findings". |
