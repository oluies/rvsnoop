# Phase 0 Research: DuckDB Project Persistence

**Date**: 2026-06-09 · **Feature**: 002-duckdb-persistence

Resolves the technical unknowns. Items marked **(verify)** are best-known and must be confirmed in
a real build environment (no network/Gradle/DuckDB/TIBCO jars were available when authoring).

---

## R1. DuckDB Java integration

- **Decision**: Use the official JDBC driver `org.duckdb:duckdb_jdbc` (MIT) **(verify latest)**.
  Open the project file as an embedded DuckDB database (`jdbc:duckdb:<path>`).
- **Rationale**: Maintained, single-file, MIT-licensed, Java 17+ compatible; replaces db4o's
  abandoned/GPL position. JDBC keeps the dependency surface standard.
- **Native libs**: the driver bundles JNI natives for common platforms (win/mac/linux, x64+arm64)
  **(verify platform coverage)**; no manual user setup (SC-006). Confirm the desktop targets are
  covered before relying on it.
- **Alternatives considered**: H2 / SQLite (pure-Java or simpler, but the maintainer chose DuckDB
  for trace analysis); MapDB (object store, no SQL push-down for lazy filtering).

## R2. Message storage format — TIBCO-library-independent (FR-006)

- **Problem**: `rvsnoop.Record` wraps a live `com.tibco.tibrv.TibrvMsg`; subject, tracking id, and
  the detail view derive from it. Reconstructing a `TibrvMsg` from bytes needs `Tibrv.open()` (the
  proprietary lib). The clarification requires reading a saved project **without** that lib.
- **Decision**: Use the `NeutralMessage` — a portable, self-describing representation of the
  message field tree (name/type/value, nested submessages) — that is **defined by feature 004**
  (the transport-agnostic core), produced **once at capture time** by walking the `TibrvMsg`. 002
  does not define it; it **consumes and persists** it (so 004 sequences before 002). Persist: (a)
  extracted columns (subject, timestamp, type, connection id,
  sequence, size) for querying; and (b) the serialized `NeutralMessage` as the single authoritative
  lossless content. The original `TibrvMsg.getAsBytes()` blob is **not** stored in this feature —
  byte-exact republish is out of scope (FR-006), keeping per-record storage single-copy for SC-004.
- **Rationale**: Reading/displaying/filtering a saved project uses only `NeutralMessage` (no TIBCO
  lib); the raw bytes (kept only if needed) enable exact re-injection to RV when the lib *is*
  present. This also advances constitution Principle II (transport-agnostic core).
- **Round-trip (SC-002)**: lossless is defined at the **field-tree level** — `NeutralMessage` is
  the source of truth. Byte-exact RV-wire republish is out of scope; if it later becomes a
  requirement, add an optional raw-bytes blob (a separate, additive change).
- **Alternatives considered**: store only TIBCO bytes (rejected — re-couples reading to the lib);
  store only columns (rejected — lossy).

## R3. Lazy / query-backed record access (FR-005, FR-009, SC-004)

- **Problem**: `RecordLedger` wraps an in-memory Glazed Lists `EventList<Record>`; filtering uses
  `Matcher<Record>` (`FilteredLedgerView`), search iterates the list. Loading 1M records into
  memory breaks SC-004.
- **Decision**: Add a `DuckDbRecordLedger` (a `RecordLedger` whose backing list is **paged from
  DuckDB**). Records are fetched on demand by row range; the table model requests windows as the
  user scrolls. Filter/search criteria that map to columns (subject, type, time, connection) are
  **translated to SQL `WHERE`**; criteria that don't map cleanly fall back to scanning fetched
  pages.
- **Rationale**: Keeps memory bounded and meets SC-004; reuses the existing table UI via a
  windowed list model.
- **Phased delivery**: US1 (MVP) may use a simpler "load-all" ledger for correctness on
  small/medium projects; the query-backed `DuckDbRecordLedger` lands with US2 (large traces). This
  isolates the largest risk from the MVP.
- **Open sub-decision (implementation)**: windowed `EventList` adapter vs. a custom Swing
  `TableModel` backed by DuckDB. Decide during US2 implementation; both keep `Matcher` semantics
  for the in-window set.
- **Alternatives considered**: load-all-into-memory (rejected — fails SC-004 at 1M); fully replace
  Glazed Lists (rejected — far larger blast radius).

## R4. Relational schema

- **Decision** (see data-model.md for detail): tables `connections`, `record_types`, `records`
  with `records` carrying the queryable columns + `neutral_message BLOB` (no raw-bytes blob this
  feature), indexed on `(sequence)` and `(subject)`/`(timestamp)` for filter/scroll.
- **Rationale**: Mirrors the three persisted entity kinds; columns chosen to push the existing
  filter/search predicates down to SQL (R3).

## R5. High-volume ingest (FR-012, SC-004)

- **Decision**: Persist captured records via the **DuckDB Appender API** (or batched prepared
  inserts) on the existing single-thread executor in `ProjectService`, so capture stays
  non-blocking and ingest keeps up with trace volume. **(verify Appender availability in the JDBC
  driver version chosen.)**
- **Rationale**: Row-at-a-time `INSERT` won't sustain high message rates; bulk ingest is DuckDB's
  intended high-throughput path.
- **Alternatives considered**: per-message autocommit INSERT (rejected — too slow); buffer-and-flush
  only on save (rejected — loses data on crash, weakens FR-004).

## R6. Legacy db4o import (FR-010, clarification)

- **Decision**: An isolated `Db4oImporter` opens an old project read-only with db4o, reads
  `RvConnection` / `RecordType` / `Record` objects, converts each message to `NeutralMessage`, and
  writes them through `ProjectStore` into a new DuckDB file. db4o stays on the classpath **only**
  for this path.
- **⚠ Risk (validate early)**: this requires **db4o to run under Java 17** — the very
  incompatibility that motivated the feature. If db4o's reflection/instrumentation fails on 17
  (even with `--add-opens`), in-app import is not viable and we fall back to a **standalone
  converter** run on an older JVM (spec Out-of-Scope fallback). Validate before building import UI.
- **Rationale**: Honors the maintainer's in-app-import choice while keeping db4o off the hot path.

## R7. Wiring & lifecycle

- **Decision**: `ProjectService` depends on `ProjectStore` via Guice; `openProject` opens/creates a
  DuckDB store (or routes old files to `Db4oImporter` → new store). `@EventSubscriber` handlers
  (`onConnectionCreated/Destroyed`, `onMessageReceived`) call store methods on the executor.
  Recent-projects (Java `Preferences`) is unchanged (FR-007).
- **Rationale**: Smallest change to existing event-driven flow; preserves async behaviour (FR-012)
  and the user workflow (FR-008/SC-007).

---

## Resolved unknowns summary

No outstanding NEEDS CLARIFICATION. The three managed risks are: **R2** (Record/TibrvMsg
decoupling via NeutralMessage), **R3** (query-backed ledger vs in-memory Glazed Lists), and **R6**
(db4o import under Java 17). R3 and R6 are the items to de-risk first in implementation.
