# Feature Specification: DuckDB Project Persistence (replace db4o)

**Feature Branch**: `002-duckdb-persistence`

**Created**: 2026-06-09

**Status**: Draft

**Input**: User description: "Replace the db4o embedded object database with DuckDB as RvSnoop's project persistence layer, behind a swappable ProjectStore abstraction. Persist connections, record types, and the received-message trace; preserve open/save/recent-projects behaviour; address legacy db4o project files; remain cross-platform. DuckDB is the selected store. This supersedes keeping db4o (abandoned, GPL-dual-licensed, Java-17-incompatible)."

## Clarifications

### Session 2026-06-09

- Q: How should existing db4o-format project files be handled when opened in the new version? → A: One-time in-app import — opening an old file converts it to the new format; db4o is retained solely as an isolated, read-only legacy-import path (not on the normal save/load path).
- Q: On reopening a project, how are its records made available to the UI? → A: Lazy / query-backed — records stay in the store and are queried on demand (filter/search/scroll pushed down to the store); the in-memory ledger holds only the working/visible set, not the whole trace.
- Q: What is stored as the lossless message content, and does reopening require the proprietary TIBCO libraries? → A: A TIBCO-library-independent serialization (raw wire bytes / self-describing form) plus extracted columns; reading a saved project does NOT require the proprietary TIBCO libraries.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Save and reopen a project (Priority: P1) 🎯 MVP

A user configures connections, captures messages, and saves their work to a project file. Later
they reopen that file and find their connections, record-type definitions, and captured message
records exactly as they left them — with the same open/save/recent-projects workflow as before.

**Why this priority**: This is the core of the feature. Project persistence is an existing,
relied-upon capability; if the new store can't round-trip a project, nothing else matters. It is
the minimum shippable replacement for db4o.

**Independent Test**: Create a project, add connections and record types, capture a set of
messages, save, close, and reopen — confirm every connection, record type, and record is restored
and the captured message content is intact.

**Acceptance Scenarios**:

1. **Given** a new project, **When** the user adds connections and record types and saves,
   **Then** reopening the file restores those connections and record types.
2. **Given** an open project that is capturing messages, **When** messages are received and the
   project is later reopened, **Then** the captured records are present and their original content
   is intact.
3. **Given** a connection is removed while a project is open, **When** the project is reopened,
   **Then** that connection is no longer present.
4. **Given** several projects have been opened over time, **When** the user looks at the recent
   projects list, **Then** it reflects the most recently opened files as before.
5. **Given** a saved project, **When** it is reopened, **Then** the open/save user steps are
   unchanged from the previous version (no new manual steps).

---

### User Story 2 - Capture and reopen a large message trace (Priority: P2)

A user runs a long, high-volume capture into an open project, then reopens it later. The full
trace is persisted and restored without the application running out of memory or becoming
unusable, and the user can filter/search the records as they do today.

**Why this priority**: Tracing high-volume middleware traffic is RvSnoop's core purpose; the new
store should handle large traces at least as well as before and ideally better. Depends on US1
(the store must round-trip) but adds the scale dimension.

**Independent Test**: Capture a large number of messages into a project, save and reopen, and
confirm the records are restored and remain filterable/searchable without failure or unacceptable
slowdown.

**Acceptance Scenarios**:

1. **Given** a project capturing a high-volume trace, **When** capture continues over time,
   **Then** the application persists records without exhausting memory or freezing the UI.
2. **Given** a project file holding a large trace, **When** it is reopened, **Then** the records
   are restored and the existing filter/search behaviour works over them.

---

### User Story 3 - Import a project created by the previous (db4o) version (Priority: P3)

A user who has project files from a previous RvSnoop version opens one with the new version; the
application imports it into the new format in-app, so their connections, record types, and records
are preserved without manual steps.

**Why this priority**: Protects existing users' data across the format change. Lower priority than
getting the new format working, but required before release.

**Independent Test**: Open a project file in the old (db4o) format with the new version and confirm
it is imported to the new format with connections, record types, and records preserved; confirm an
unimportable file fails with a clear message and no data loss.

**Acceptance Scenarios**:

1. **Given** an old-format (db4o) project file, **When** the user opens it, **Then** it is imported
   to the new format and its connections, record types, and records are preserved.
2. **Given** an old file that cannot be imported (corrupt/unreadable), **When** the user opens it,
   **Then** they get a clear error and no silent partial load or data loss.
3. **Given** a successful import, **When** the user saves, **Then** the project is written in the
   new format and subsequent opens use the new path (no further db4o involvement).

---

### Edge Cases

- **Corrupt or unreadable project file**: opening fails with a clear message; the application does
  not crash and any currently open project is unaffected.
- **File locked / already open**: opening a project that is locked by another process surfaces a
  clear, actionable error.
- **Concurrent capture during save/close**: messages arriving while a project is being saved or
  closed must not corrupt the file or lose acknowledged records.
- **Very large individual message**: an unusually large message is persisted and restored without
  truncation.
- **Disk full / write failure mid-capture**: a write failure is reported clearly and does not
  corrupt the existing project data.
- **File from a newer app version**: opening a project written by a newer version yields a clear
  message rather than misreading the data.
- **Empty project**: a project with no connections, types, or records saves and reopens cleanly.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Project persistence MUST sit behind a single, swappable persistence abstraction so
  the on-disk format is decoupled from the rest of the application.
- **FR-002**: A project's connections MUST be persisted and restored, reflecting additions and
  removals made while the project was open.
- **FR-003**: A project's record-type definitions MUST be persisted and restored.
- **FR-004**: Records (messages) received while a project is open MUST be persisted.
- **FR-005**: Reopening a project MUST make its connections, record types, and records available
  equivalently to their state when last saved. Records MUST be served lazily from the store on
  demand (filter/search/scroll queried against the store); the in-memory view MUST hold only the
  working/visible set, not the entire trace.
- **FR-006**: Each persisted message MUST retain its original content losslessly in a form
  independent of the proprietary TIBCO libraries — reading a saved project MUST NOT require those
  libraries — and MUST expose core fields (subject, timestamp, type, originating connection,
  sequence) for filtering/searching. "Losslessly" means the **complete message field tree** (every
  field's name, type, value, and nesting) is preserved. Byte-exact reproduction of the original
  TIBCO wire format (for re-publishing a stored message back onto a bus) is **out of scope** for
  this feature; if it is later required, an optional original-bytes blob can be added.
- **FR-007**: Recent-projects tracking MUST be preserved (most-recently-opened files remembered).
- **FR-008**: The user-facing open/save/recent-projects workflow MUST be preserved — no new manual
  steps introduced by the format change.
- **FR-009**: The store MUST persist and restore large message traces without application failure
  or unacceptable degradation (see SC-004 for the target), by keeping records in the store and
  querying them on demand rather than loading the entire trace into memory.
- **FR-010**: Opening a project file created by the previous (db4o) version MUST perform a one-time
  in-app import that converts it to the new format, preserving connections, record types, and
  records. An old file that cannot be imported MUST fail with a clear message and never cause a
  crash or silent data loss.
- **FR-011**: db4o MUST no longer be used as the persistence engine for normal save/load. It MAY be
  retained ONLY as an isolated, read-only dependency used solely by the legacy-import path
  (FR-010); it MUST NOT be on the normal open/save path.
- **FR-012**: Persistence operations MUST NOT block the user interface (asynchronous, as today).
- **FR-013**: The new persistence layer MUST have automated tests covering save/restore of
  connections, record types, and records, runnable without a live messaging broker.
- **FR-014**: The application MUST remain cross-platform, requiring no manual native-library setup
  by the user.
- **FR-015**: A project MUST remain a single portable file that a user can move/copy/share.

### Key Entities *(include if feature involves data)*

- **Project**: A single file holding all persisted project data; the unit a user opens/saves.
- **Persistence store (ProjectStore)**: The abstraction that reads/writes a project; the on-disk
  format lives behind it and is swappable.
- **Connection**: A configured messaging connection belonging to a project.
- **Record type**: A user-defined message/record type definition belonging to a project.
- **Message record**: A captured message — original content (lossless) plus core fields (subject,
  timestamp, type, originating connection, sequence) used for filtering/searching.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A user can create, populate (connections + record types + captured messages), save,
  close, and reopen a project and find all three categories restored identically.
- **SC-002**: 100% of persisted messages round-trip with their complete field tree (names, types,
  values, nesting) recoverable without loss or truncation. (Lossless is defined at the field-tree
  level; byte-exact wire-format reproduction is out of scope — see FR-006.)
- **SC-003**: db4o is no longer used for normal project persistence; it appears only as an
  isolated read-only legacy-import dependency, never on the open/save path.
- **SC-004**: A project containing at least 1,000,000 captured messages saves and reopens
  successfully without exhausting memory, with reopen completing in a time acceptable for an
  interactive desktop app (target: tens of seconds, not minutes).
- **SC-005**: Opening a legacy (db4o) project imports it to the new format across tested files with
  connections, record types, and records preserved, with zero crashes and zero silent data loss;
  an unimportable file produces a clear error.
- **SC-006**: The application starts and persists/loads projects on each supported platform with no
  manual native-library installation by the user.
- **SC-007**: The existing open/save/recent-projects user workflow is unchanged (same steps as the
  previous version).

## Assumptions

- **DuckDB** is the selected persistence engine (decided with the maintainer); its driver bundles
  native libraries, which is acceptable for the cross-platform desktop app.
- **Message serialization** (confirmed in clarification): each message is stored with extracted
  core columns (subject, timestamp, type, connection, sequence) **plus** its complete field tree as
  a TIBCO-library-independent binary blob, so queries are efficient, the content is recoverable
  losslessly (field-tree level, per FR-006), and reading a project needs no proprietary libraries.
  The original TIBCO wire bytes are **not** stored in this feature (republish is out of scope), so
  the per-record footprint stays single-copy — important for the SC-004 large-trace target.
- **Legacy project handling** (confirmed in clarification): **one-time in-app import** — opening an
  old db4o-format file converts it to the new format. db4o is therefore retained as an isolated,
  read-only import-only dependency (FR-011). ⚠ Risk to assess in planning: this import path needs
  db4o to actually run under Java 17 (the incompatibility that motivated this feature); if db4o
  cannot run on 17, the import must fall back to a separate converter on an older runtime.
- **Record loading** (confirmed in clarification): records are served lazily/query-backed from the
  store; the in-memory ledger holds only the working/visible set. The view/filter layer changes to
  query the store rather than assume the full trace is in memory.
- This change is **behaviour-affecting** (new project file format) and is a **separate feature**
  from the Gradle build migration (001). It **depends on 001 landing first**: declaring the DuckDB
  dependency, building on the Java 17 toolchain, and the db4o-on-Java-17 import question all assume
  001's Gradle build is real and authoritative. Until then, 002's dependency wiring cannot be
  verified.
- **Neutral message model is owned by feature 004 (Transport-Agnostic Core), not by 002.** There is
  exactly ONE transport-neutral, library-independent message model (`NeutralMessage`) in the
  codebase; it is a core-domain type, and feature 004 defines it (along with the `Record`
  decoupling from `TibrvMsg`). **002 consumes** that model — it serialises/restores it to/from
  DuckDB — rather than defining its own. Consequently **004 should land before 002**, and 002
  depends on 004 in addition to 001. If, for scheduling reasons, 002 must proceed first, it would
  define a minimal provisional `NeutralMessage` that 004 later adopts as the canonical one — but the
  preferred order is 004 → 002 to avoid two divergent implementations.
- It **supersedes keeping db4o** on the dependency roadmap: removing db4o eliminates the abandoned,
  GPL/commercial-licensed, Java-17-incompatible dependency in one move.
- The record table's **display semantics are preserved** — the same columns, filtering, and search
  behaviour the user sees today. What changes is the **sourcing mechanism**: records move from an
  all-in-memory list to **lazy/query-backed** access (fetched on demand, filter/search pushed down
  to the store). User-visible behaviour is unchanged; the view-layer plumbing changes (a larger
  blast radius than "persistence only" — see FR-005/FR-009 and the plan's Complexity Tracking).

## Out of Scope

- New analytical/query UI features beyond preserving the current filter/search behaviour.
- A standalone/offline converter utility (in-app import is in scope per FR-010; a separate tool is
  only a fallback if the Java-17 import-path risk forces it).
- The Gradle build migration and any other dependency upgrades (separate features).
- Adding TIBCO EMS or NATS transports (separate features).
