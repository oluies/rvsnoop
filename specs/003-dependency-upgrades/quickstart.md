# Quickstart: Validating the Dependency Upgrades

**Date**: 2026-06-09 · **Feature**: 003-dependency-upgrades

How to prove the upgrades work without changing user-facing behaviour. Scenarios map to the
[spec.md](./spec.md) user stories / FRs / SCs and the
[dependency-and-ci-contract.md](./contracts/dependency-and-ci-contract.md). This is a validation
guide — implementation steps live in `tasks.md`.

## Prerequisites

- The Gradle build (feature 001) with the **Java 17 toolchain** and the retargeted
  `gradle/libs.versions.toml`.
- For **launch / UI** scenarios: the proprietary **TIBCO libraries** available (per feature 001 — the
  app instantiates the messaging stack at startup). For **dependency-manifest / test** scenarios:
  no TIBCO libs or live broker required.
- A reachable warm dependency cache for the offline-build check.

> Run the two **go/no-go** scenarios (1 and 7) **first** — they gate everything else.

## Scenario 1 — App launches and wires on Java 17 (US1, P1) — GO/NO-GO

1. On a clean Java-17 checkout with TIBCO libs available, build and **launch** the application.
2. **Expected**: the DI container constructs the full object graph with no
   `IllegalAccessError` / `InaccessibleObjectException` / bytecode-generation failure; the main
   window opens, menus respond, and a connection dialog opens.
   (`CONTRACT-DI-1/2`; FR-002/003, SC-001.)
3. Run the test suite; **Expected**: DI-wired tests pass. (`CONTRACT-DI-4`; FR-011.)

## Scenario 2 — No EOL/vulnerable logging dependency (US2, P1)

1. Inspect the resolved dependency manifest / dependency report.
2. **Expected**: **no `log4j:log4j:1.2.x`**; the replacement is a maintained release with no known
   unresolved high/critical CVEs, licence recorded. (`CONTRACT-LOG-1`; FR-004, SC-002.)

## Scenario 3 — Logging behaviour preserved + legacy output captured (US2)

1. Run the application; trigger code paths that emit DEBUG/INFO/WARN/ERROR messages.
2. **Expected**: the same messages appear at the same levels at the same destinations as before;
   operator log config (levels/targets) still controls output. (`CONTRACT-LOG-2/4`; FR-005, SC-003.)
3. Exercise a third-party library that logs through the **old `org.apache.log4j` API**.
4. **Expected**: its output is still captured (bridge present) — no silent loss.
   (`CONTRACT-LOG-3`; FR-006, SC-003.)

## Scenario 4 — Other OSS libraries current, behaviour unchanged (US3, P2)

1. Confirm the build **compiles** on Java 17 with Guava, Glazed Lists, beansbinding, BSAF,
   jgoodies-forms, commons-cli, and XOM at current releases (call sites migrated where APIs changed).
   (`CONTRACT-MIG-1`; FR-007, SC-004.)
2. Smoke-launch and interact with the **record table**: sort, filter, select, and confirm data
   binding behaves as before. (`CONTRACT-MIG-2`; SC-010.)
3. Open **form dialogs** (connection dialog, details panel) and confirm layout/binding unchanged.
   (`CONTRACT-MIG-5`; SC-010.)
4. Start the app with each supported **command-line option**; confirm each is parsed/applied as
   before. (`CONTRACT-MIG-3`; SC-010.)
5. **Read then write** a project/configuration XML file; confirm the round-trip is equivalent.
   (`CONTRACT-MIG-4`; SC-010.)

## Scenario 5 — Test framework current and complete (US4, P3)

1. Run the full suite on Java 17 with the upgraded framework.
2. **Expected**: the **same number of tests** is discovered and executed as before — none silently
   dropped (incl. the two `junit.framework.TestCase` classes); all pass without a broker.
   (`CONTRACT-TEST-1/2`; FR-010/011, SC-005.)
3. Add an intentionally failing test; confirm it is reported and **blocks merge**.
   (`CONTRACT-TEST-3`.)

## Scenario 6 — CI no-regression (all stories)

1. Push a branch / open a PR.
2. **Expected**: CI compiles + tests on Java 17 and reports results on the PR, exactly as feature
   001 established; a red build (incl. an unresolved dependency conflict) blocks merge.
   (`CONTRACT-CI-1/2`; FR-012, SC-009.)

## Scenario 7 — Single version per library + offline build (FR-008/009/018) — GO/NO-GO

1. Run the Gradle dependency report.
2. **Expected**: exactly **one version per library**, **no unresolved conflict** (ASM/cglib/Guava/
   SLF4J forced/constrained). (`CONTRACT-DEP-2`; FR-008/009, SC-006.)
3. Build **offline with a warm cache**.
4. **Expected**: build succeeds offline. (`CONTRACT-DEP-4`; FR-018, SC-006.)

## Scenario 8 — Unmaintained-library decision (US3 edge case)

1. Attempt to run BSAF and beansbinding on Java 17 at their pinned-latest-viable versions.
2. **Expected**: either they run (default path), or there is a **documented decision**
   (pin / vendor-patch / replace) — never an unbuildable/unlaunchable state.
   (`CONTRACT-MIG-6`; FR-001/017.)

## Scenario 9 — db4o untouched, does not block launch (FR-015/SC-008)

1. Inspect the manifest and the change set.
2. **Expected**: db4o's pinned version is **identical** to feature 001's; no change in this feature
   touches db4o; the Java-17 launch (Scenario 1) succeeds regardless of db4o.
   (`CONTRACT-DEP-6`; FR-015, SC-008.)

---

## Done = all scenarios pass

Validate **Scenario 1 (DI on Java 17)** and **Scenario 7 (single-version + offline)** earliest — plus
**Scenario 8** for BSAF — since they are the highest-risk go/no-go gates. All version/coordinate
claims behind these scenarios are **(verify)** against a real build environment.
