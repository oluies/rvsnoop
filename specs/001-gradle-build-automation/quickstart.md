# Quickstart: Validating the Gradle Build & Automation Foundation

**Date**: 2026-06-09 · **Feature**: 001-gradle-build-automation

How to prove this feature works end-to-end. Each scenario maps to acceptance criteria in
[spec.md](./spec.md) and assertions in [contracts/build-and-ci-contract.md](./contracts/build-and-ci-contract.md).
This is a validation/run guide — implementation details live in `tasks.md`.

## Prerequisites

- A JDK 17 available (or let the Gradle toolchain provision it).
- The proprietary TIBCO jars (`tibrvj.jar`, `TIBCOrt.jar`) available at the configured local
  location (set via the documented build property / env var, e.g. `TIBRV_HOME` / `lib.tibrv`).
- Use the committed wrapper: `./gradlew` (Unix) or `gradlew.bat` (Windows). Do **not** rely on a
  system-installed Gradle.

## Scenario 1 — Full build from a clean checkout (User Story 1, P1)

```bash
git clean -xdf            # fresh tree (skip if you want to keep caches)
./gradlew build           # compile + test + analysis
```

**Expected**: build succeeds; `build/libs/rvsnoop-1.6.2.jar` exists; test results and PMD/
SpotBugs reports are generated under `build/`. No jar from `lib/` is needed.
(Verifies CONTRACT-BUILD-1/2, FR-001/FR-003.)

## Scenario 2 — Offline build (User Story 1)

```bash
./gradlew build           # once, online, to warm the cache
./gradlew build --offline # must still succeed
```

**Expected**: the `--offline` build succeeds. (Verifies FR-006, CONTRACT-BUILD-1.)

## Scenario 3 — Missing proprietary libraries fail clearly (Edge case)

```bash
# Temporarily point the TIBCO location at an empty/instagram-wrong path, then:
./gradlew compileJava
```

**Expected**: build fails with a message naming the missing TIBCO jar(s) and the expected
location — not an obscure "cannot find symbol com.tibco...". (Verifies FR-005, CONTRACT-BUILD-3.)

## Scenario 4 — Dependency-version fidelity (User Story 1)

```bash
./gradlew dependencies --configuration runtimeClasspath
```

**Expected**: every released library matches its prior vendored version; only commons-cli,
Guava, and Guice show the documented snapshot→release versions; exactly one version per library.
(Verifies SC-002, SC-005-adjacent, CONTRACT-BUILD-5.)

## Scenario 5 — Runtime parity smoke test (no behaviour change)

```bash
./gradlew run             # launches org.rvsnoop.ui.RvSnoopApplication
```

**Expected**: the application launches and behaves as the Ant-built version did. ⚠ This is the
key check for the **Java 17 compatibility risk** (Guice/db4o per research R3) — watch for proxy
generation or reflective-access errors at startup. (Verifies FR-012, SC-006.)

## Scenario 6 — CI validates a pull request (User Story 2, P2)

1. Open a PR. **Expected**: the `ci.yml` workflow runs (checkout → JDK 17 → provision TIBCO jars
   from secured storage → `./gradlew build`) and reports a named status on the PR.
   (Verifies FR-007/FR-009, CONTRACT-CI-1..4.)
2. Push a commit with a deliberately failing test. **Expected**: the check goes red and, with the
   documented branch-protection rule enabled, merge is blocked. (Verifies FR-008, CONTRACT-CI-3.)
3. Confirm no TIBCO jar contents or secrets appear in the workflow logs. (Verifies FR-015,
   CONTRACT-CI-6.)

## Scenario 7 — Automated dependency updates (User Story 3, P3)

- Confirm `.github/dependabot.yml` declares the `gradle` and `github-actions` ecosystems.
- When Dependabot opens an update PR, confirm `ci.yml` runs against it.
  (Verifies FR-010/FR-011, CONTRACT-DEP-1..3.)

## Scenario 8 — Cut-over complete (FR-013, SC-007)

```bash
ls build.xml 2>/dev/null && echo "STILL PRESENT" || echo "ant build removed"
ls lib/*.jar 2>/dev/null && echo "JARS STILL PRESENT" || echo "vendored jars removed"
```

**Expected** (after parity is confirmed): both report removed; `README.md` documents the Gradle
build and Java 17 requirement. (Verifies FR-013, SC-007, CONTRACT-DOC-1/2.)

---

## Done = all scenarios pass

When Scenarios 1–8 pass, the feature meets its spec. Scenario 5 is the highest-risk check;
if it fails on Java 17 due to Guice/db4o, escalate per research R3 (minimal documented upgrade)
rather than silently changing scope.
