---

description: "Task list for DuckDB Project Persistence (replace db4o)"
---

# Tasks: DuckDB Project Persistence (replace db4o)

**Input**: Design documents from `specs/002-duckdb-persistence/`

**Prerequisites**: plan.md, spec.md, research.md, data-model.md, contracts/, quickstart.md. Also
depends on feature 001 (Gradle build + Java 17) for adding the DuckDB dependency.

**Tests**: Included — FR-013 requires automated `ProjectStore` tests runnable without a live broker
or the proprietary TIBCO libraries (enabled by the library-independent `NeutralMessage`).

**Organization**: Grouped by user story. US2 and US3 both build on US1 but are independent of each
other (can proceed in parallel after US1). Natural order: P1 → then P2/P3.

## Format: `[ID] [P?] [Story] Description`

- **[P]**: Can run in parallel (different files, no dependencies)
- Paths are relative to the repository root; existing source is under `src/main` / `src/test`.

---

## Phase 1: Setup

**Purpose**: Add the dependency and the new package skeleton.

- [ ] T001 Add `org.duckdb:duckdb_jdbc` to gradle/libs.versions.toml and wire it into build.gradle.kts (feature 001 files); confirm it resolves and loads its native lib on JDK 17
- [ ] T002 [P] Create the packages src/main/org/rvsnoop/store/ and src/main/org/rvsnoop/message/ (Apache 2.0 headers) for the new persistence and message-representation classes

---

## Phase 2: Foundational (Blocking Prerequisites)

**Purpose**: The port, the library-independent message form, the store core, and the Record
decoupling — everything the stories build on. Plus the db4o-on-17 go/no-go.

**⚠️ CRITICAL**: No user story can complete until T003–T006 exist; T007 gates US3's approach.

- [ ] T003 Define the `ProjectStore` port in src/main/org/rvsnoop/ProjectStore.java (open/create/close; saveConnection/deleteConnection; saveRecordType/deleteRecordType; appendRecord; connections(); recordTypes(); records(window/filter)) per contracts/project-store-contract.md C1 (FR-001)
- [ ] T004 Depend on feature 004's `NeutralMessage`/`NeutralField` (org.rvsnoop.message) and `TibrvMessageCodec` — do NOT define them here; if 004 has not landed, coordinate so the model is authored once in 004 (FR-006, CONTRACT-MSG-1; spec Assumptions "owned by 004")
- [ ] T005 Rely on feature 004's `Record`↔`TibrvMsg` decoupling (Record derives subject/tracking/detail/filter from `NeutralMessage`); 002 consumes it rather than performing its own decoupling (research R2; owned by 004)
- [ ] T006 Implement DuckDbProjectStore open/create + schema initialisation (project_meta, connections, record_types, records + indexes) and close() in src/main/org/rvsnoop/store/DuckDbProjectStore.java, per data-model.md
- [ ] T007 db4o-on-Java-17 go/no-go spike: open an old db4o project read-only on JDK 17 (with --add-opens if needed) and record the outcome in research.md — decides in-app import (US3) vs the standalone-converter fallback (research R6, CONTRACT-IMPORT-4)

**Checkpoint**: Port, NeutralMessage, store core, and Record decoupling exist; import approach decided.

---

## Phase 3: User Story 1 - Save and reopen a project (Priority: P1) 🎯 MVP

**Goal**: Connections, record types, and records round-trip through the DuckDB store; same
open/save/recent workflow; saved projects readable without the TIBCO libraries.

**Independent Test**: quickstart Scenarios 1–2.

### Tests for User Story 1

- [ ] T008 [P] [US1] ProjectStore save/restore test for connections and record types, with no broker/TIBCO libs, in src/test/org/rvsnoop/store/DuckDbProjectStoreTest.java (CONTRACT-STORE-1/3; SC-001)
- [ ] T009 [P] [US1] NeutralMessage lossless round-trip test (readable without TIBCO libs) in src/test/org/rvsnoop/message/NeutralMessageTest.java (CONTRACT-MSG-1/2; SC-002)

### Implementation for User Story 1

- [ ] T010 [US1] Implement saveConnection/deleteConnection + connections() in DuckDbProjectStore (FR-002)
- [ ] T011 [US1] Implement saveRecordType/deleteRecordType + recordTypes() in DuckDbProjectStore (FR-003)
- [ ] T012 [US1] Implement appendRecord (record row + neutral_message blob) and a straightforward records() load in DuckDbProjectStore (FR-004/005/006)
- [ ] T013 [US1] Rewrite src/main/org/rvsnoop/ProjectService.java to depend on ProjectStore instead of Db4oEmbedded.openFile; route @EventSubscriber handlers (onConnectionCreated/Destroyed, onMessageReceived) to store operations on the existing executor; preserve recent-projects via Preferences (FR-007/008/012)
- [ ] T014 [US1] Add the Guice binding ProjectStore → DuckDbProjectStore in the application's module
- [ ] T015 [US1] Verify quickstart Scenario 1 (save/reopen) and Scenario 2 (reopen + read with no TIBCO libs) (SC-001/002/007)

**Checkpoint**: Project persistence works on DuckDB for small/medium projects — shippable MVP.

---

## Phase 4: User Story 2 - Capture and reopen a large trace (Priority: P2)

**Goal**: Records served lazily/query-backed; ≥1M-record projects save/reopen with bounded memory.

**Independent Test**: quickstart Scenarios 3–4.

**Depends on**: US1 (store + records()).

- [ ] T016 [US2] Implement DuckDbRecordLedger (query-backed/windowed RecordLedger) in src/main/org/rvsnoop/store/DuckDbRecordLedger.java so the table fetches record windows on demand (research R3; FR-005/009)
- [ ] T017 [US2] Push filter/search predicates (subject, timestamp, type, connection) down to SQL in src/main/org/rvsnoop/FilteredLedgerView.java and the matchers, with a page-scan fallback for non-mappable Matcher<Record> (research R3)
- [ ] T018 [US2] Switch high-volume ingest to the DuckDB Appender / batched prepared inserts in DuckDbProjectStore (research R5; FR-012)
- [ ] T019 [P] [US2] Performance test: ≥1,000,000 records save + reopen, bounded memory, reopen within tens of seconds, in src/test/org/rvsnoop/store/DuckDbLargeTraceTest.java (CONTRACT-STORE-4; SC-004)
- [ ] T020 [US2] Verify quickstart Scenario 3 (large trace) and Scenario 4 (async capture, responsive UI)

**Checkpoint**: Large traces persist and reopen without memory exhaustion.

---

## Phase 5: User Story 3 - Import a legacy db4o project (Priority: P3)

**Goal**: Opening an old db4o file imports it to the new format; db4o stays import-only.

**Independent Test**: quickstart Scenarios 5 and 7.

**Depends on**: US1 (store + NeutralMessage); the T007 spike outcome (in-app import vs converter).

- [ ] T021 [US3] Implement Db4oImporter (read old project read-only with db4o; convert RvConnection/RecordType/Record, messages → NeutralMessage; write via ProjectStore into a new DuckDB file) in src/main/org/rvsnoop/store/Db4oImporter.java (FR-010; CONTRACT-IMPORT-1)
- [ ] T022 [US3] Route ProjectService.openProject to detect format and send old files through Db4oImporter → new store, keeping db4o references confined to the importer (FR-010/011; CONTRACT-IMPORT-3)
- [ ] T023 [P] [US3] Db4oImporter test: import preserves connections/record types/records; an unimportable file yields a clear error and no data loss, in src/test/org/rvsnoop/store/Db4oImporterTest.java (CONTRACT-IMPORT-1/2; SC-005)
- [ ] T024 [US3] Declare db4o as an isolated, import-only dependency in gradle/libs.versions.toml + build.gradle.kts (not on the open/save path) (FR-011; SC-003)
- [ ] T025 [US3] Verify quickstart Scenario 5 (import) and Scenario 7 (db4o off the hot path)

**Checkpoint**: Existing users' projects are imported; db4o is contained to the import path.

---

## Phase 6: Polish & Cross-Cutting Concerns

- [ ] T026 Implement error/compatibility handling: corrupt/unreadable file, newer schema_version, write failure mid-capture, in DuckDbProjectStore + ProjectService (CONTRACT-ERR-1/2/3; quickstart S6)
- [ ] T027 [P] Update README/developer docs: new DuckDB project format, legacy import, cross-platform / no manual native setup (FR-014)
- [ ] T028 Run the full quickstart.md validation (Scenarios 1–8), including cross-platform launch (SC-006)
- [ ] T029 [P] Update dependency/governance notes: db4o is now import-only (tracked for eventual removal); DuckDB (MIT) added — reaffirms Principles I and V

---

## Dependencies & Execution Order

- **Setup (Phase 1)** → **Foundational (Phase 2)** → **US1 (Phase 3)** → **US2 (Phase 4)** and **US3 (Phase 5)** (both depend on US1, independent of each other) → **Polish (Phase 6)**.
- T007 (db4o-on-17 spike) gates US3's approach; run it during Foundational.
- Within US1: tests (T008–T009) alongside store methods (T010–T012) → ProjectService rewrite (T013–T014) → verify (T015).

### Parallel Opportunities

- Setup: T002 after T001.
- US1 tests T008 and T009 are independent ([P]); store-method tasks T010–T012 touch the same DuckDbProjectStore file → serialize those.
- After US1, **US2 and US3 can be worked in parallel** by different people.
- Polish: T027 and T029 in parallel.

---

## Parallel Example: after US1 completes

```bash
# US2 and US3 build on US1 but not on each other:
Task: "US2 — DuckDbRecordLedger + SQL-pushdown filtering (T016–T017)"
Task: "US3 — Db4oImporter + open-path routing (T021–T022)"
```

---

## Implementation Strategy

### MVP First (User Story 1)

1. Setup + Foundational (port, NeutralMessage, Record decoupling, store core, db4o-17 spike).
2. US1 — DuckDB save/reopen for small/medium projects.
3. **STOP and VALIDATE**: quickstart S1–S2. Shippable: db4o off the normal save/load path.

### Incremental Delivery

1. Foundational → US1 (MVP) → validate.
2. US2 (lazy/large traces) → validate S3–S4.
3. US3 (legacy import) → validate S5, S7.
4. Polish → errors, docs, full quickstart, governance notes.

### Highest-risk items (do early)

- **T007** — db4o under Java 17 (go/no-go for in-app import vs converter).
- **T016/T017** — query-backed ledger vs the in-memory Glazed Lists + Matcher<Record> stack (largest blast radius); pairs with the **T005** Record/TibrvMsg decoupling.

---

## Notes

- [P] = different files, no dependencies on incomplete tasks.
- Tasks editing DuckDbProjectStore (T006, T010–T012, T018, T026) are NOT [P] among themselves.
- Keep the app launchable throughout; the db4o→DuckDB switch lands at T013–T014.
- This feature depends on feature 001 (Gradle + Java 17) for adding the DuckDB dependency.
