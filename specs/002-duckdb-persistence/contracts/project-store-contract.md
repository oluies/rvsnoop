# Contract: ProjectStore & Persistence Behaviour

**Date**: 2026-06-09 · **Feature**: 002-duckdb-persistence

The interface this feature exposes internally is the **`ProjectStore`** port and the persistence
behaviour the app relies on. Contracts are verifiable (most without a live broker or TIBCO libs).

---

## C1. ProjectStore port (conceptual surface)

A store opened over a project file MUST support:

| Operation | Behaviour |
|-----------|-----------|
| `open(path)` / `create(path)` | Open existing or create a new DuckDB project; initialise schema + `project_meta` |
| `close()` | Flush and release the file (no data loss for acknowledged writes) |
| `saveConnection` / `deleteConnection` | Persist/remove a connection (FR-002) |
| `saveRecordType` / `deleteRecordType` | Persist/remove a record type (FR-003) |
| `appendRecord(record)` | Persist a received message as a row + NeutralMessage (FR-004), non-blocking (FR-012) |
| `connections()` / `recordTypes()` | Load configuration eagerly on open (FR-005) |
| `records(window/filter)` | Serve records lazily/query-backed; push filter/search to SQL where possible (FR-005/FR-009) |

### Assertions
- `CONTRACT-STORE-1`: After `saveConnection`/`saveRecordType`/`appendRecord` and reopen, the same
  connections, record types, and records are present (FR-002/003/004/005; SC-001).
- `CONTRACT-STORE-2`: Every appended message round-trips with content recoverable losslessly
  (FR-006; SC-002), and is readable **without** the proprietary TIBCO libraries on the classpath.
- `CONTRACT-STORE-3`: Removing a connection/record type while open is reflected after reopen
  (FR-002/003).
- `CONTRACT-STORE-4`: `records(...)` does not load the full trace into memory; memory stays bounded
  while scrolling/filtering a ≥1,000,000-record project (FR-009; SC-004).
- `CONTRACT-STORE-5`: `appendRecord` does not block the UI thread (FR-012).
- `CONTRACT-STORE-6`: A project remains one portable file (FR-015).

## C2. Message representation contract (NeutralMessage)

- `CONTRACT-MSG-1`: A captured `TibrvMsg` converts to a `NeutralMessage` preserving the field tree
  (names, types, values, nested submessages) without loss.
- `CONTRACT-MSG-2`: Display and filter/search of a persisted record use `NeutralMessage` only — no
  `Tibrv.open()` / proprietary lib required to read a saved project (FR-006).
- `CONTRACT-MSG-3`: Byte-exact RV republish is out of scope for this feature; no raw TIBCO wire
  bytes are stored. (If added later, an optional raw-bytes blob would reproduce the original message
  when the TIBCO lib *is* present — an additive change.)

## C3. Legacy import contract (Db4oImporter)

- `CONTRACT-IMPORT-1`: Opening an old db4o-format file imports connections, record types, and
  records into a new DuckDB store (FR-010; SC-005).
- `CONTRACT-IMPORT-2`: An unimportable old file fails with a clear message; no crash, no silent
  partial load (FR-010; SC-005).
- `CONTRACT-IMPORT-3`: db4o is referenced **only** by the importer, never on the open/save path
  (FR-011; SC-003).
- `CONTRACT-IMPORT-4` (risk gate): the importer functions on the Java 17 runtime; if not, it is
  replaced by a standalone converter (research R6) — this assertion is the early go/no-go.

## C4. Compatibility & error contract

- `CONTRACT-ERR-1`: Corrupt/unreadable file → clear error; any currently open project unaffected.
- `CONTRACT-ERR-2`: File written by a newer app version (higher `schema_version`) → clear message,
  not a misread.
- `CONTRACT-ERR-3`: Write failure mid-capture (e.g., disk full) → reported clearly; existing data
  not corrupted.

## C5. User-workflow contract

- `CONTRACT-UX-1`: Open/save/recent-projects steps are unchanged from the previous version
  (FR-007/FR-008; SC-007).
- `CONTRACT-UX-2`: No manual native-library installation by the user on supported platforms
  (FR-014; SC-006).
