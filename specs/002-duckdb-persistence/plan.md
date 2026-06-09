# Implementation Plan: DuckDB Project Persistence (replace db4o)

**Branch**: `002-duckdb-persistence` | **Date**: 2026-06-09 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/002-duckdb-persistence/spec.md`

## Summary

Replace db4o object persistence with a **DuckDB**-backed store behind a new **`ProjectStore`**
abstraction. Connections, record types, and the message trace persist to a single DuckDB file;
records are served **lazily/query-backed** (filter/search/scroll pushed to SQL, the in-memory
ledger holding only the working set); each message is stored in a **TIBCO-library-independent**
form (neutral field tree / portable bytes + queryable columns) so reading a project needs no
proprietary jars. Opening a legacy db4o file performs a **one-time in-app import**, for which db4o
is retained solely as an isolated read-only dependency. Two structural realities of the codebase
make this more than a store swap and drive the risks below: `rvsnoop.Record` is tightly coupled to
`com.tibco.tibrv.TibrvMsg`, and the entire view/filter/search stack is built on an in-memory Glazed
Lists `EventList<Record>` + `Matcher<Record>`.

## Technical Context

**Language/Version**: Java (per feature 001: Java 17 toolchain). Adds DuckDB JDBC driver.

**Primary Dependencies**: **add** `org.duckdb:duckdb_jdbc` (MIT; bundles native libs). **Retain**
db4o **import-only**. Existing: Guice (DI for `ProjectService`), EventBus (`@EventSubscriber`),
Glazed Lists (ledger), TIBCO `tibrv` (only for live capture / republish, not for reading a saved
project).

**Storage**: DuckDB embedded single-file database = the new project file format.

**Testing**: JUnit 4.4. New `ProjectStore` tests must run without a live broker and without the
proprietary TIBCO libraries (FR-013) — enabled by the library-independent message form.

**Target Platform**: Cross-platform desktop JVM. DuckDB JDBC ships native libs for common
platforms; no manual user setup (FR-014/SC-006).

**Project Type**: Single desktop-app project; touches `org.rvsnoop` (ProjectService, ledger) and
`rvsnoop` (Record, RvConnection, RecordType) packages + the UI record table/filter layer.

**Performance Goals**: Persist a high-volume capture and reopen a ≥1,000,000-record project,
reopen in tens of seconds, without memory exhaustion (SC-004), via query-backed access.

**Constraints**: No new user workflow steps (FR-008/SC-007); single portable file (FR-015);
async persistence (FR-012); lossless message round-trip (FR-006/SC-002).

**Scale/Scope**: New `ProjectStore` + DuckDB impl + schema; a query-backed `RecordLedger`; a
neutral message representation; a db4o import adapter; touches ProjectService and the
record-table/filter UI.

**NEEDS CLARIFICATION**: none outstanding (resolved in spec Clarifications 2026-06-09). Remaining
unknowns are technical and resolved in Phase 0 research.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Evaluated against `.specify/memory/constitution.md` v1.0.0:

| Principle | Assessment | Status |
|-----------|------------|--------|
| I. Licensing & Provenance | DuckDB is **MIT** (Apache-compatible) — a net improvement, retiring db4o's GPL/commercial dual license from the persistence path. db4o lingers **import-only**; flagged for eventual removal. New files carry the ASL 2.0 header. | ✅ PASS (improves posture) |
| II. Transport-Agnostic Core | A **library-independent** message form + a `ProjectStore` port move the core *toward* decoupling from the proprietary TIBCO API — aligned with this principle. | ✅ PASS (advances it) |
| III. Tests for Domain & Transport Logic | `ProjectStore` save/restore tests run without broker or TIBCO libs (FR-013); the library-independent form is what makes that testable. | ✅ PASS |
| IV. Reproducible, Automated Build & CI | Inherits feature 001; DuckDB added to the version catalog with a pinned version. | ✅ PASS (depends on 001) |
| V. Dependency Currency & Supply-Chain | Adds a **maintained** dependency (DuckDB) and removes db4o from the hot path; one pinned version. db4o-as-import remains a tracked item. | ✅ PASS |

**Gate result: PASS** (and improves Principles I & II). Risks in Complexity Tracking.

## Project Structure

### Documentation (this feature)

```text
specs/002-duckdb-persistence/
├── plan.md, research.md, data-model.md, quickstart.md
├── contracts/project-store-contract.md
└── checklists/requirements.md
```

### Source Code (repository root)

```text
# New
src/main/org/rvsnoop/ProjectStore.java            # the persistence port (interface)
src/main/org/rvsnoop/store/DuckDbProjectStore.java # DuckDB-backed implementation + schema
src/main/org/rvsnoop/store/DuckDbRecordLedger.java # query-backed RecordLedger (lazy/paged)
src/main/org/rvsnoop/store/Db4oImporter.java       # isolated read-only legacy import
# NeutralMessage / NeutralField (org.rvsnoop.message) are OWNED BY feature 004 and consumed here;
# 002 does not define them (see "Neutral message model is owned by 004" in spec Assumptions)
src/test/org/rvsnoop/store/DuckDbProjectStoreTest.java
src/test/org/rvsnoop/store/Db4oImporterTest.java

# Modified
src/main/org/rvsnoop/ProjectService.java   # depend on ProjectStore (not Db4oEmbedded); wire import
src/main/rvsnoop/Record.java               # Record/TibrvMsg decoupling is DONE IN 004; 002 relies on it
src/main/org/rvsnoop/RecordLedger.java     # accommodate a query-backed implementation
src/main/org/rvsnoop/FilteredLedgerView.java + matchers/  # push filter/search toward the store
gradle/libs.versions.toml + build.gradle.kts (feature 001)  # add duckdb_jdbc; db4o import-only
```

**Structure Decision**: Introduce a `ProjectStore` port (Principle II style) with a
`DuckDbProjectStore` implementation owning the schema; `ProjectService` depends on the port (Guice
binding) instead of `Db4oEmbedded`. Records are exposed through a query-backed `RecordLedger` so the
existing Glazed Lists table can scroll/filter without holding the whole trace. Message content is
carried by the `NeutralMessage` model **defined by feature 004** (the transport-agnostic core);
002 **consumes** it for storage, display, and tests rather than defining its own — so **004 lands
before 002**. The proprietary library is needed only for live capture and for the isolated
`Db4oImporter`.

## Complexity Tracking

> Risks/justifications; none blocks the gate but all need active management.

| Item | Why it arises | Handling / alternative rejected |
|------|---------------|---------------------------------|
| **`Record` ↔ `TibrvMsg` coupling (owned by 004)** | `Record` holds a live `TibrvMsg`; subject/tracking/detail come from it. "Library-independent reading" (FR-006) means a saved record must render/filter without the TIBCO lib. | The `NeutralMessage` model and the `Record` decoupling are **defined once in feature 004** (the transport-agnostic core); 002 **consumes** them. So 004 sequences before 002. If 002 must go first, it defines a minimal provisional `NeutralMessage` that 004 later adopts — but that risks two divergent implementations and is the rejected fallback. |
| **Lazy ledger vs in-memory Glazed Lists + `Matcher<Record>`** | The whole view/filter/search stack assumes an in-memory `EventList<Record>`; SC-004 (1M) forbids loading it all. | Phase 0 chooses the query-backed `RecordLedger` strategy (DuckDB-backed paging list vs translating matchers to SQL). Biggest effort; the MVP (US1) may load-all for small projects, with the lazy path delivering US2. |
| **db4o import must run on Java 17** | In-app import (clarification) needs db4o to read old files **on JDK 17** — the incompatibility that motivated this feature. | Phase 0 / early implementation validates db4o read-only under 17 (with `--add-opens` if needed). If it cannot run, fall back to a separate converter on an older runtime (spec Out-of-Scope fallback). Validate before building UI around import. |
| **DuckDB high-volume insert + native libs** | Per-message `INSERT` at trace volume is slow; native lib bundling/cross-platform. | Phase 0 picks the bulk-ingest approach (DuckDB Appender / batched inserts) and confirms the driver's bundled-native coverage for target platforms. |
| **db4o remains (import-only)** | Clarification kept db4o for import; Principle I/V prefer it gone. | Isolated, read-only, off the hot path; documented as a tracked item for eventual removal once few legacy files remain. |
