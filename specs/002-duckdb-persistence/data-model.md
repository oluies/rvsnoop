# Phase 1 Data Model: DuckDB Project Persistence

**Date**: 2026-06-09 · **Feature**: 002-duckdb-persistence

Domain entities and the DuckDB relational schema. Column types are DuckDB SQL; final names/types
are confirmed during implementation.

---

## Domain entities

### Project
- The unit a user opens/saves; **is** a single DuckDB file (FR-015). Holds connections, record
  types, and records. Carries a format/schema version (edge case: file from a newer app version).

### ProjectStore (persistence port)
- The abstraction (interface) decoupling the app from the on-disk format (FR-001). One
  implementation: `DuckDbProjectStore`. Read-only legacy reads go through `Db4oImporter` →
  `ProjectStore`.

### Connection (`RvConnection`)
- Configured messaging connection. Persisted/restored; additions and removals reflected
  (FR-002). Identity: a stable connection id (description/subjects today).

### RecordType (`RecordType`)
- User-defined record/message type definition. Persisted/restored (FR-003). Identity: name.

### MessageRecord (`Record`)
- A captured message. Persisted fields: sequence (identity), originating connection, send/reply
  subjects, timestamp, type, size, tracking id, and the message content. Content stored as a
  **NeutralMessage** (library-independent) — see below (FR-004, FR-006).

### NeutralMessage (defined by feature 004; consumed here)
- A portable, self-describing serialization of a message's field tree (name/type/value, nested
  submessages), produced from `TibrvMsg` at capture time. **Owned by feature 004** (the
  transport-agnostic core); 002 consumes/persists it, it does not define it. Enables
  reading/display/filter without the proprietary TIBCO libraries and underpins broker-free tests
  (FR-006, FR-013). It is the
  **single, authoritative** lossless content (field-tree level). Storing the original TIBCO wire
  bytes for byte-exact republish is **out of scope** for this feature (FR-006) — see the `records`
  table note on the reserved `raw_message` column.

---

## Relational schema (DuckDB)

```sql
-- one row describing the project/format version
CREATE TABLE project_meta (
    schema_version INTEGER NOT NULL,
    app_version    VARCHAR,
    created_utc    TIMESTAMP
);

CREATE TABLE connections (
    id          VARCHAR PRIMARY KEY,   -- stable connection identity
    description VARCHAR,
    subjects    VARCHAR,               -- serialized subject list
    config      BLOB                   -- remaining connection attributes (neutral form)
);

CREATE TABLE record_types (
    name     VARCHAR PRIMARY KEY,
    matcher  VARCHAR,                  -- type's matcher definition
    colour   INTEGER,                  -- highlight colour (ARGB)
    selected BOOLEAN
);

CREATE TABLE records (
    sequence       BIGINT PRIMARY KEY,        -- Record.sequenceNumber (identity)
    connection_id  VARCHAR REFERENCES connections(id),
    send_subject   VARCHAR,
    reply_subject  VARCHAR,
    timestamp_utc  TIMESTAMP,                 -- Record.timestamp
    type_name      VARCHAR REFERENCES record_types(name),
    size_bytes     INTEGER,                   -- Record.sizeInBytes
    tracking_id    VARCHAR,
    neutral_message BLOB NOT NULL             -- lossless (field-tree), library-independent content
    -- raw_message BLOB                        -- RESERVED, not populated this feature: original
    --                                            TIBCO wire bytes for byte-exact republish (FR-006,
    --                                            out of scope). Add only if republish is required.
);

CREATE INDEX idx_records_subject   ON records(send_subject);
CREATE INDEX idx_records_timestamp ON records(timestamp_utc);
CREATE INDEX idx_records_type      ON records(type_name);
```

### Validation / rules
- Exactly one `project_meta` row; `schema_version` gates compatibility (newer-version files →
  clear message, not misread).
- `records.sequence` is the stable identity (matches `Record.equals/hashCode`, which use
  `sequenceNumber`).
- Filter/search predicates on subject, timestamp, type, and connection MUST be expressible as SQL
  `WHERE` over the indexed columns (enables R3 lazy/query-backed access).
- `neutral_message` is mandatory and is the single authoritative lossless content (field-tree,
  FR-006/SC-002). `raw_message` is reserved/unused in this feature (byte-exact republish out of
  scope).
- Connection add/remove and record-type changes are reflected by insert/delete in the respective
  tables (FR-002/FR-003).

## State / lifecycle

```
open(path):
  if file is DuckDB (new format)      -> DuckDbProjectStore over it
  else if file is db4o (old format)   -> Db4oImporter reads -> write new DuckDB store -> open it
  else                                -> clear error (corrupt/unknown/newer-version)

while open:
  connection created/destroyed -> insert/delete connections row (async)
  record type changed          -> upsert/delete record_types row (async)
  message received             -> append records row via DuckDB Appender (async, non-blocking)

reopen:
  connections + record_types loaded eagerly (small)
  records served lazily/windowed from `records` (R3), filtered/searched via SQL where possible
```
