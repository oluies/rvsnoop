# Phase 0 Research: Gradle Build Migration & Automation Foundation

**Date**: 2026-06-09 · **Feature**: 001-gradle-build-automation

This resolves the technical unknowns needed before design. Coordinate/version claims marked
**(verify)** must be confirmed against the public repository during implementation — they are
best-known values, not live-verified here.

---

## R1. Build tool & DSL

- **Decision**: Gradle with the **Kotlin DSL** (`build.gradle.kts`, `settings.gradle.kts`),
  driven through the **Gradle wrapper** committed to the repo (pin a current stable Gradle, e.g.
  8.x **(verify latest stable)**).
- **Rationale**: Maintainer chose Gradle (clarification). Kotlin DSL gives typed, IDE-assisted
  build scripts; the wrapper guarantees the reproducible/offline build (Principle IV) — every
  contributor and CI uses the same Gradle version without a separate install.
- **Alternatives considered**: Groovy DSL (less type safety); Maven (rejected by maintainer);
  keeping Ant + Ivy (rejected by maintainer — weak Dependabot support).

## R2. Dependency manifest & coordinate mapping

- **Decision**: Declare all OSS dependencies in a **version catalog**
  (`gradle/libs.versions.toml`), one pinned version each. Released libraries keep their current
  version; the three snapshot jars map to the nearest public release.

| Vendored jar | Maven coordinate | Action |
|---|---|---|
| apache-log4j-1.2.15 | `log4j:log4j:1.2.15` | exact (verify) |
| beansbinding-1.2.1 | `org.jdesktop:beansbinding:1.2.1` | exact (verify) |
| bsaf-1.9 | `org.bsaf:bsaf:1.9` | exact (verify availability) |
| commons-cli (snapshot 679881, ~2008) | `commons-cli:commons-cli:1.2` | **snapshot→release** (nearest release after that SVN rev) (verify) |
| db4o-8.0.160.14822 | `com.db4o:db4o-full-java5:8.0.160.14822` | exact (verify availability — db4o repo may be gone) |
| eventbus-1.4 | `org.bushe:eventbus:1.4` | exact (verify) |
| glazed-lists-1.7.0 | `net.java.dev.glazedlists:glazedlists_java15:1.7.0` | exact (verify) |
| google-guava (snapshot r144) | `com.google.guava:guava:r08` (early release era of r144) | **snapshot→release** (verify nearest) |
| google-guice (snapshot r564, ≈2.0) | `com.google.inject:guice:2.0` | **snapshot→release** (verify) |
| jgoodies-forms-1.2.0 | `com.jgoodies:forms:1.2.0` | exact (verify) |
| xom-1.2.6 | `xom:xom:1.2.6` | exact (verify) |
| junit-4.4 (test) | `junit:junit:4.4` | exact (verify) |

- **Rationale**: Single pinned version per library (Principle V); released-version fidelity
  with documented snapshot substitutions (FR-002, SC-002).
- **Fallback if a coordinate is unavailable** (notably **db4o** and possibly **bsaf**): if no
  public release exists, retain *that specific jar* as a local-file dependency under a small
  `libs/` flatDir and document it; this is the narrowly-scoped exception, not a return to whole
  vendoring. Record any such case here during implementation.
- **Alternatives considered**: dependency declarations inline in `build.gradle.kts` (catalog is
  cleaner and Dependabot-friendly); internal Maven repo (rejected — infra overhead).

## R3. Java version & toolchain

- **Decision**: Set Java **17** as the language/target and **require a JDK 17 toolchain** via
  Gradle Java toolchains (`languageVersion = 17`). Build runs on any host JDK; the toolchain
  resolves/uses 17.
- **Rationale**: Maintainer chose Java 17 (clarification). Current `source/target 1.5` is not
  accepted by modern javac; toolchains decouple the build JDK from the contributor's JDK.
- **⚠ Compatibility risk (must validate in implementation)**: a Java-17 *target* does not
  guarantee these old libraries *run* on a Java-17 *runtime*:
  - **Guice 2.0 / cglib**: old cglib/ASM cannot generate proxies for Java 17 bytecode — high
    likelihood of runtime failure. Likely needs a minimal Guice upgrade (e.g. a Guice 5.x that
    supports 17) — a **documented exception** to "no upgrades", to be confirmed with the
    maintainer if it materialises.
  - **db4o 8.0**: heavy reflection/instrumentation; may hit strong-encapsulation
    (`--add-opens`) issues on 17. Validate; mitigate with JVM flags before considering an
    upgrade.
  - **beansbinding / bsaf / glazedlists 1.7 / log4j 1.2**: load as old bytecode, but exercise
    via the app/tests on 17 to confirm no reflective-access breakage.
- **Resolution approach**: Phase of implementation runs `test` and a smoke launch on JDK 17;
  for any library that genuinely cannot run, record the minimal compatible version here and
  surface it to the maintainer rather than silently upgrading. This is the explicit seam where
  this feature may touch feature #2 (upgrades).

## R4. Static analysis (replacing Ant PMD + FindBugs)

- **Decision**: Use the Gradle **`pmd`** and **`spotbugs`** plugins (SpotBugs is the maintained
  successor to FindBugs 1.3.4). Parity criterion = "reports are generated", not "zero findings".
- **Rationale**: Preserves the Ant `analyze` capability (FR-003) with maintained tooling
  consistent with Principle V.
- **Open sub-decision**: `etc/rvsnoop.pmd` uses PMD 4.2-era ruleset syntax. Either (a) pin the
  PMD plugin `toolVersion` to an old line that still parses it, or (b) migrate the ruleset to
  modern PMD syntax. Recommend (b) long-term, but (a) is acceptable to keep this feature scoped;
  decide during implementation. Analysis runs as a non-blocking report unless the maintainer
  wants it gating.
- **Alternatives considered**: drop static analysis (rejected — regresses an existing
  capability and Principle IV's `ant analyze` equivalent).

## R5. Proprietary TIBCO libraries (build + CI)

- **Decision**: Reference `tibrvj.jar` (TIBCO Rendezvous) and `TIBCOrt.jar` (TIBCO TRA SDK) as
  `compileOnly` + `testRuntimeOnly` dependencies sourced from an **externally configured
  location** — a local directory property for contributors (mirroring the Ant
  `lib.tibrv`/`lib.tibsdk` / `TIBRV_HOME` conventions) and a **secured CI-provided directory**
  for GitHub Actions (clarification: supply the real licensed jars to CI).
- **Rationale**: Keeps proprietary jars out of the repo (Principle I, FR-004/FR-015) while
  letting both local and CI builds compile the full project (15 files use `com.tibco.*`).
- **CI delivery mechanism**: store the jars in a secured location the workflow can fetch (e.g.
  encrypted GitHub Actions secret holding the jars or a credentialed download), materialise them
  to a runner directory, point the build's external-libs property at it, and ensure they are
  **not** printed in logs or included in artifacts (FR-015). Exact secret mechanism chosen in
  implementation; fail the run with a clear message if absent.
- **Alternatives considered**: stub/interface jars (rejected by maintainer); compile only
  TIBCO-independent code in CI (rejected by maintainer — wanted full compile).

## R6. CI workflow

- **Decision**: A single GitHub Actions workflow `ci.yml` triggered on `push` and
  `pull_request`. Steps: checkout → set up JDK 17 → provision TIBCO jars from secured storage →
  `./gradlew build` (compile + test + analysis) → publish test results. Named job/check usable
  as a required status (FR-007–FR-009).
- **Rationale**: Minimal, matches the spec; wrapper ensures reproducibility.
- **Merge gate**: branch protection requiring the CI check is a **repo admin setting**; the
  in-repo deliverable is the workflow with a clearly named check plus documentation of the
  required-status rule for the maintainer to enable (FR-008, clarification).

## R7. Dependency automation

- **Decision**: `.github/dependabot.yml` with two ecosystems: **`gradle`** (the version catalog)
  and **`github-actions`** (the workflow action versions), on a weekly schedule; update PRs run
  the same `ci.yml` (FR-010, FR-011).
- **Rationale**: Operationalises Principle V; Dependabot natively supports both ecosystems.
- **Alternatives considered**: Renovate (more powerful, more config); rejected for scope —
  Dependabot was the maintainer's choice.

## R8. Build-output parity (Ant → Gradle target mapping)

| Ant target | Gradle equivalent | Notes |
|---|---|---|
| `compile` | `compileJava` | toolchain 17; same `src/main` |
| `test` | `test` | JUnit 4.4; exclude abstract `RecordLedgerTest`; copy `src/test` data resources |
| `jar` | `jar` | manifest `Implementation-*` attrs; package `resources/**/*.png` + `**/*.properties` (exclude `commons-logging.properties`) |
| `javadoc` | `javadoc` | protected access; external links |
| `analyze` | `pmd` + `spotbugs` | see R4 |
| `dist` | `distZip`/`distTar` (application plugin) or custom | bundles `bin/` scripts, docs, libs, `-src.zip`; keep `rvsnoop-<version>` layout & version `1.6.2` |

- **Decision**: Use the **`application`** plugin with `mainClass =
  org.rvsnoop.ui.RvSnoopApplication` to get run/dist for free, plus a `jar` manifest matching the
  current attributes. Keep project version `1.6.2`.
- **Rationale**: Equivalent outputs (FR-003, FR-012) with less custom build code.

---

## Resolved unknowns summary

All Technical-Context unknowns are resolved or assigned an in-implementation validation step.
No remaining NEEDS CLARIFICATION. The single material risk carried into implementation is the
**Java 17 runtime compatibility of Guice/db4o** (R3), with a documented escalation path.
