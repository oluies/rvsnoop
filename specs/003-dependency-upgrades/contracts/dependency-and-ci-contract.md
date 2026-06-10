# Contract: Dependency Manifest, Logging Behaviour & CI

**Date**: 2026-06-09 · **Feature**: 003-dependency-upgrades

This feature exposes no new application API. Its "interface" is the **resolved dependency manifest**,
the **preserved logging behaviour**, and the **CI gate** inherited from feature 001. Each assertion
below is verifiable — most without a live broker or TIBCO libs; the launch/UI ones need a Java-17
build with the proprietary jars (per feature 001) plus a manual smoke launch. Assertions are tied to
spec FR-/SC- ids.

---

## C1. Dependency-currency & resolution contract

| Assertion | Statement | Traces |
|-----------|-----------|--------|
| `CONTRACT-DEP-1` | Every in-scope OSS library resolves to a **current maintained release**, OR carries a documented decision record (pin-latest-viable / vendor-patched / replace). None remains on its original 2007–2011 version without such a record. | FR-001, SC-004 |
| `CONTRACT-DEP-2` | The build resolves **exactly one version per library**; the Gradle dependency report shows **no unresolved conflict** (ASM/cglib/Guava/SLF4J pinned via force/constraints). | FR-008, FR-009, SC-006 |
| `CONTRACT-DEP-3` | Every in-scope target is **Apache-2.0-compatible** with **no NEW copyleft**, and its licence is recorded in the decision record. | FR-016, SC-007 |
| `CONTRACT-DEP-4` | The build **completes offline with a warm cache** after the bumps. | FR-018, SC-006 |
| `CONTRACT-DEP-5` | **Dependabot** continues to track every upgraded library at its new version and proposes future updates. | FR-013 |
| `CONTRACT-DEP-6` | **db4o is unchanged** — same pinned version as feature 001, neither upgraded nor removed — and is not referenced by any change in this feature. | FR-015, SC-008 |

## C2. Java-17 runtime / DI contract (US1, MVP)

| Assertion | Statement | Traces |
|-----------|-----------|--------|
| `CONTRACT-DI-1` (risk gate) | On Java 17, the dependency-injection container constructs the **full object graph** with **no** `IllegalAccessError` / `InaccessibleObjectException` / bytecode-generation failure. This is the earliest go/no-go. | FR-002, SC-001 |
| `CONTRACT-DI-2` | The application **launches** and completes the basic startup workflow (main window opens; menus and a connection dialog respond) on Java 17 with no runtime error attributable to an outdated library. | FR-003, SC-001 |
| `CONTRACT-DI-3` | The removed **internal** Guice API (`com.google.inject.internal.ToStringBuilder` in `matchers/RvSnoopMatcherEditor`) is replaced with a public equivalent; the project **compiles** on the upgraded Guice. | FR-007 |
| `CONTRACT-DI-4` | All tests that exercise DI-wired components **pass** on Java 17. | FR-011, SC-001 |

## C3. Logging-behaviour contract (US2)

| Assertion | Statement | Traces |
|-----------|-----------|--------|
| `CONTRACT-LOG-1` | The resolved manifest contains **no `log4j:log4j:1.2.x`**; the replacement logging library is a maintained release with **no known unresolved high/critical CVEs** at selection time. | FR-004, SC-002 |
| `CONTRACT-LOG-2` | Application log output is **equivalent to before** — the same messages at the same levels reach the same destinations; operator control over levels/targets is retained (config preserved or cleanly migrated). | FR-005, SC-003 |
| `CONTRACT-LOG-3` | Output from any third-party library that logs through the **legacy `org.apache.log4j` API** is still captured via a bridge/adapter — **no silent loss**. | FR-006, SC-003 |
| `CONTRACT-LOG-4` | The single logging seam `org/rvsnoop/Logger.java` compiles and behaves identically against the new backend (levels DEBUG/INFO/WARN/ERROR map unchanged). | FR-005, FR-007 |

## C4. Library-migration / behaviour-preservation contract (US3)

| Assertion | Statement | Traces |
|-----------|-----------|--------|
| `CONTRACT-MIG-1` | Each upgraded library **compiles** on Java 17 with its call sites migrated where the API changed (Guava `Objects→MoreObjects`; commons-cli `OptionBuilder→Option.builder`; Glazed Lists coordinate/API; jgoodies-forms; XOM; beansbinding/BSAF). | FR-007, SC-004 (acceptance US3#1) |
| `CONTRACT-MIG-2` | The **record table** behaviour (sort, filter, selection, data binding) is unchanged after the Glazed Lists + beansbinding upgrades — verified by the **smoke launch**. | FR-014, SC-010 |
| `CONTRACT-MIG-3` | All supported **command-line options** parse and apply as before after the commons-cli upgrade. | FR-014, SC-010 (US3#4) |
| `CONTRACT-MIG-4` | A project/configuration **XML round-trip** (read then write) is equivalent to before after the XOM upgrade. | FR-014, SC-010 (US3#5) |
| `CONTRACT-MIG-5` | Form-based **dialogs** (jgoodies-forms / beansbinding) render and bind as before — smoke launch. | FR-014, SC-010 (US3#3) |
| `CONTRACT-MIG-6` (edge) | If an unmaintained library (BSAF / beansbinding) has **no Java-17 release**, the feature reaches a **documented decision** (pin / vendor-patch / replace) — never an unbuildable/unlaunchable state. | FR-001, FR-017 |

## C5. Test-framework contract (US4)

| Assertion | Statement | Traces |
|-----------|-----------|--------|
| `CONTRACT-TEST-1` | After the framework upgrade, **every existing test is discovered and executed** — the same count as before, none silently dropped (incl. the two `junit.framework.TestCase` classes under the default 4.13.2 path). | FR-010, SC-005 |
| `CONTRACT-TEST-2` | The **full suite passes** on Java 17 **without a live broker**. | FR-011, SC-005 |
| `CONTRACT-TEST-3` | An intentionally failing test is **reported and blocks merge** under feature 001's green-only policy. | FR-012 (US4#3) |

## C6. CI / no-regression contract (inherits feature 001)

| Assertion | Statement | Traces |
|-----------|-----------|--------|
| `CONTRACT-CI-1` | CI **compiles and tests** the upgraded project on **every push/PR** on Java 17 and **reports results on the PR**, with no regression to feature 001's behaviour. | FR-012, SC-009 |
| `CONTRACT-CI-2` | A red build (compile error, test failure, or unresolved dependency conflict) **blocks merge**. | FR-012, FR-009 |

---

## Verification notes

- `CONTRACT-DI-1` and `CONTRACT-MIG-6` (BSAF on Java 17) are the **earliest go/no-go** checks —
  validate before broad migration work.
- All version/coordinate/availability claims behind these assertions are **(verify)** until confirmed
  against a real Java-17 build with the public repository (DRAFT authored without a build env).
- UI-behaviour assertions (`CONTRACT-MIG-2/5`) are gated by the **manual smoke launch**; there is no
  automated UI/E2E harness in scope.
