# Quickstart: Validating DuckDB Project Persistence

**Date**: 2026-06-09 · **Feature**: 002-duckdb-persistence

How to prove the feature works end-to-end. Scenarios map to [spec.md](./spec.md) acceptance
criteria and [contracts/project-store-contract.md](./contracts/project-store-contract.md). This is
a validation guide — implementation lives in `tasks.md`.

## Prerequisites

- The Gradle build (feature 001) with `org.duckdb:duckdb_jdbc` on the classpath.
- For **capture** scenarios: the proprietary TIBCO libraries (live messaging). For **read/reopen**
  scenarios: deliberately run **without** the TIBCO libs to prove library-independent reading.
- A legacy db4o-format project file for the import scenarios.

## Scenario 1 — Save and reopen a project (US1, P1)

1. Start RvSnoop, create a project, add a connection and a record type, save, close, reopen.
2. **Expected**: the connection and record type are restored; open/save steps are unchanged.
   (CONTRACT-STORE-1/3, CONTRACT-UX-1; FR-002/003/008, SC-001/007.)

## Scenario 2 — Message round-trip, no TIBCO libs to read (US1)

1. With a project open and live capture, receive a set of messages; save and close.
2. Reopen the project on a classpath **without** the TIBCO libraries.
3. **Expected**: records are present; each message's content is intact and viewable; filtering by
   subject/type works — all without `Tibrv.open()`. (CONTRACT-STORE-2, CONTRACT-MSG-2; FR-006,
   SC-002.)

## Scenario 3 — Large trace, bounded memory (US2, P2)

1. Capture a very large trace (target ≥1,000,000 records) into a project; save and reopen.
2. Scroll and filter the records.
3. **Expected**: reopen succeeds in tens of seconds; memory stays bounded (records served
   lazily/query-backed, not all loaded); filter/search work. (CONTRACT-STORE-4; FR-009, SC-004.)

## Scenario 4 — Asynchronous capture (US1/US2)

1. During a high-rate capture, interact with the UI.
2. **Expected**: the UI stays responsive; persistence happens off the UI thread.
   (CONTRACT-STORE-5; FR-012.)

## Scenario 5 — Import a legacy db4o project (US3, P3)

1. Open an old db4o-format project file with the new version.
2. **Expected**: it is imported to the new format; connections, record types, and records are
   preserved; saving writes the new format and further opens use the new path.
   (CONTRACT-IMPORT-1/3; FR-010, SC-005.)
3. ⚠ Go/no-go: confirm the importer actually runs on **Java 17** (CONTRACT-IMPORT-4, research R6).
   If it cannot, the import falls back to a standalone converter.

## Scenario 6 — Error handling (Edge cases)

- Open a corrupt/unreadable file → clear error, current project unaffected (CONTRACT-ERR-1).
- Open a file with a newer `schema_version` → clear message, not a misread (CONTRACT-ERR-2).
- Simulate a write failure mid-capture → reported clearly, no corruption (CONTRACT-ERR-3).
- Open an unimportable old file → clear message, no silent loss (CONTRACT-IMPORT-2; SC-005).

## Scenario 7 — db4o off the hot path (SC-003)

1. Inspect the runtime classpath usage / dependency graph.
2. **Expected**: db4o is referenced only by the importer, never on the normal open/save path.
   (CONTRACT-IMPORT-3; FR-011, SC-003.)

## Scenario 8 — Cross-platform, no manual native setup (SC-006)

1. Launch and open/save a project on each supported platform.
2. **Expected**: works with no manual native-library installation. (CONTRACT-UX-2; FR-014.)

---

## Done = all scenarios pass

Scenario 3 (large-trace lazy access) and Scenario 5 (Java-17 import go/no-go) are the
highest-risk; validate them earliest.
