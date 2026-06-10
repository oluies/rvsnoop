# Contract: Build Tasks & CI/Automation Interfaces

**Date**: 2026-06-09 · **Feature**: 001-gradle-build-automation

The "interfaces" this feature exposes are the **Gradle task surface** (what contributors and CI
invoke) and the **automation triggers** (CI + Dependabot). Each contract below is verifiable.

---

## C1. Gradle task contract

Invoked via the committed wrapper (`./gradlew <task>` / `gradlew.bat <task>`).

| Task | Inputs | Output (must exist / hold) | Replaces Ant |
|------|--------|----------------------------|--------------|
| `compileJava` | `src/main`, catalog deps, TIBCO jars (compileOnly) | compiled classes under `build/classes` | `compile` |
| `test` | compiled main+test, JUnit 4.4, test data (`**/*.properties,*.rbz,*.txt`) | test executed; abstract `RecordLedgerTest` excluded; JUnit results under `build/` | `test` |
| `jar` | compiled classes, `resources/**/*.png`, `**/*.properties` (excl. `commons-logging.properties`) | `build/libs/rvsnoop-1.6.2.jar` with `Implementation-Title/Version/Vendor/URL` manifest attrs | `jar` |
| `javadoc` | `src/main`, classpath | API docs under `build/docs/javadoc` (protected access) | `javadoc` |
| `pmd` / `spotbugs` | compiled classes, `etc/rvsnoop.pmd` (PMD) | analysis reports generated under `build/reports` | `analyze` |
| `distZip` / `distTar` | jar + `bin/` + docs + runtime libs | distributable archive laid out under `rvsnoop-1.6.2/` | `dist` |
| `build` | all of the above (aggregate) | compile + test + analysis succeed | `dist` (default) |
| `run` | mainClass + runtime classpath incl. external TIBCO | launches `org.rvsnoop.ui.RvSnoopApplication` | (new convenience) |

**Contract assertions**

- `CONTRACT-BUILD-1`: `./gradlew build` succeeds on a clean checkout with JDK 17 available and
  TIBCO jars present at the configured location, with a warm dependency cache and **no network**.
- `CONTRACT-BUILD-2`: No `lib/*.jar` is required on the classpath; all OSS deps resolve from the
  version catalog (SC-007).
- `CONTRACT-BUILD-3`: When TIBCO jars are absent, the build fails with a message naming the
  missing jar(s) and their expected location (FR-005).
- `CONTRACT-BUILD-4`: `build/libs/rvsnoop-1.6.2.jar` is functionally equivalent to the Ant-built
  jar for the same source (same classes + packaged resources + manifest attributes) (FR-012,
  SC-006).
- `CONTRACT-BUILD-5`: Released-dependency versions equal the prior vendored versions; only the
  documented snapshot→release substitutions differ (SC-002).

## C2. External proprietary-library contract

- `CONTRACT-LIB-1`: TIBCO jars are referenced from an externally configured location via a build
  property (local) and a secured directory (CI); they are never read from a tracked repo path.
- `CONTRACT-LIB-2`: TIBCO jars never appear in the produced jar/distribution nor in build/CI
  logs (FR-015).

## C3. CI workflow contract (`.github/workflows/ci.yml`)

- `CONTRACT-CI-1`: Triggers on `push` and `pull_request` (FR-007).
- `CONTRACT-CI-2`: Sets up JDK 17, provisions TIBCO jars from secured storage, runs
  `./gradlew build` (compile + test + analysis).
- `CONTRACT-CI-3`: Exposes a stably named status check suitable for a required-status
  branch-protection rule (FR-008).
- `CONTRACT-CI-4`: Reports pass/fail and test results visibly on the PR (FR-009).
- `CONTRACT-CI-5`: If secured TIBCO jars cannot be obtained, the run fails clearly rather than
  passing with reduced coverage (FR-015).
- `CONTRACT-CI-6`: Secrets/jars are not echoed to logs or uploaded as artifacts (FR-015).

## C4. Dependabot contract (`.github/dependabot.yml`)

- `CONTRACT-DEP-1`: Declares `package-ecosystem: gradle` (root) — watches the version catalog
  (FR-010).
- `CONTRACT-DEP-2`: Declares `package-ecosystem: github-actions` — watches workflow action
  versions (FR-010).
- `CONTRACT-DEP-3`: Dependabot-opened PRs trigger the `ci.yml` workflow and are validated like
  any other PR (FR-011).

## C5. Documentation / cut-over contract

- `CONTRACT-DOC-1`: `README.md` build instructions describe the Gradle build (and the Java 17
  requirement); the obsolete Ant instructions are removed or redirected (FR-013, FR-014).
- `CONTRACT-DOC-2`: `build.xml` and `lib/*.jar` are removed once parity (C1) is demonstrated
  (SC-007); the snapshot→release substitutions are documented (in `research.md` and/or README).
- `CONTRACT-DOC-3`: The branch-protection rule a maintainer must enable to enforce the green-only
  policy is documented (FR-008).
