# Data Model: NATS Transport

**Date**: 2026-06-09 · **Feature**: 006-nats

This feature introduces little new persisted data — it adds **configuration types** (the NATS
connection + subscription, persisted through the feature-002 store) and a **conversion mapping**
(NATS message → the shared `NeutralMessage`, feature 004/002). No new on-disk format. Entities below
are the adapter's key types and how they relate to the consumed abstractions.

---

## Entities

### NatsConnectionConfig

A transport-neutral connection (declaring transport kind `"nats"`) carrying the NATS-specific
parameters. Persisted/restored through the feature-002 project store (FR-016).

| Field | Type | Required | Validation | Notes |
|-------|------|----------|------------|-------|
| `transportKind` | string | yes | equals `"nats"` | resolves the adapter via the 004 registry |
| `name` | string | yes | non-empty, unique within project | display/identity, like other connections |
| `serverUrls` | list&lt;string&gt; | yes (≥1) | each a well-formed `nats://host:port` (or `tls://`) URL | FR-002; malformed URL → validation error (FR-014) |
| `authMode` | `NatsAuthMode` | yes | one of the enum values | FR-003 |
| `username` | string | when `authMode = USER_PASSWORD` | non-empty | FR-003 |
| `password` | secret string | when `authMode = USER_PASSWORD` | non-empty | never logged in plaintext (FR-017) |
| `token` | secret string | when `authMode = TOKEN` | non-empty | never logged in plaintext (FR-017) |
| `credentialsFilePath` | string (path) | when `authMode = CREDS_FILE` | readable file; parseable `.creds` | unreadable/malformed → auth-specific validation error (FR-014/FR-015) |
| `tlsEnabled` | boolean | yes (default false) | — | FR-004 |
| `reconnectionPolicy` | `ReconnectionPolicy` | no (sensible default) | maxReconnects ≥ -1; wait ≥ 0 | drives jnats reconnect options (FR-012) |
| `subscriptions` | list&lt;`NatsSubscriptionConfig`&gt; | no | each valid (see below) | composed; persisted with the connection (FR-016) |

**Relationships**: specializes the feature-004 **neutral connection** (one connection → many
subscriptions). Resolved to a `NatsTransport` adapter instance at connect time via the registry.

**Validation rules** (FR-014, surfaced as clear errors, leaving no zombie connection):
- at least one server URL, every URL well-formed;
- the credential required by the selected `authMode` is present and (for `CREDS_FILE`) readable and
  parseable;
- a malformed configuration is rejected **before** any connection attempt.

### NatsAuthMode (enumeration)

| Value | Credential carried | jnats binding (verify) |
|-------|--------------------|------------------------|
| `ANONYMOUS` | none | no auth options |
| `USER_PASSWORD` | username + password | `Options.userInfo(user, pass)` |
| `TOKEN` | token | `Options.token(token)` |
| `CREDS_FILE` | `.creds` path (JWT + nkey) | `Options.authHandler(Nats.credentials(path))` |

Bare-nkey-only and external/callback auth are **out of scope** (FR-003).

### NatsSubscriptionConfig

A subscription on a NATS connection. Maps onto the feature-004 subscription abstraction; started and
stopped independently (FR-005).

| Field | Type | Required | Validation | Notes |
|-------|------|----------|------------|-------|
| `subject` | string | yes | valid NATS subject; `*` single-token, `>` only as final token; no empty tokens | passed to NATS verbatim (FR-006, SC-003) |
| `queueGroup` | string | no | non-empty when set | optional NATS queue-group membership (FR-007) |
| `active` | boolean | runtime | — | start/stop state, not persisted as enabled-by-default semantics differ per project policy |

**Relationships**: many subscriptions belong to one `NatsConnectionConfig`. Two subscriptions whose
subjects both match a delivered message follow the documented dedup policy (one record per delivery
the client receives, FR-013).

### NatsIncomingMessage (transient, not persisted)

The received jnats message, input to conversion. Not stored directly; converted to `NeutralMessage`.

| Field | Type | Notes |
|-------|------|-------|
| `subject` | string | the delivery subject (the concrete subject, not the wildcard) |
| `payload` | byte[] | opaque body; may be empty (FR-010) |
| `headers` | multimap&lt;string, string&gt; | NATS headers; multi-valued preserved (FR-009) |
| `replyTo` | string (optional) | reply subject when present (FR-009) |

### NeutralMessage (shared; NOT defined here — consumed from feature 004/002)

The single transport-neutral message model. This feature **populates** it from a
`NatsIncomingMessage`; it does **not** define or duplicate it (one neutral model exists, per 004
SC-004). Mapping produced by `NatsMessageConverter`:

| NeutralMessage element | Source from NATS | Rule |
|------------------------|------------------|------|
| envelope: subject | `subject` | concrete delivery subject |
| envelope: timestamp | receive time | set on capture, like other transports |
| envelope: originating connection | the `NatsConnectionConfig`'s connection id | attribution (FR-008) |
| envelope: sequence | trace sequence | assigned by the ledger path, like other transports |
| envelope: reply/send subject | `replyTo` | present only when the message carries reply-to (FR-009) |
| field: raw payload | `payload` | a **single raw-bytes leaf**; binary/empty preserved exactly, no truncation, no text mangling (FR-009/FR-010, SC-002) |
| fields: headers | `headers` | each header → a named field with **string or string-list** value (multi-valued preserved) (FR-009) |

**Reconciliation note**: this mapping assumes the shared `NeutralMessage` permits a raw-bytes leaf
and string/string-list fields; confirmed in research R1 and gated against feature 004 `(verify)`. No
structural parsing of the body is performed (FR-009).

---

## State (connection lifecycle)

The adapter maps jnats connection events onto the feature-004 common connection-state model; this
feature adds no new state machine, only the mapping (FR-011):

| 004 common state | NATS trigger (verify exact jnats enums) |
|------------------|------------------------------------------|
| started / connected | `CONNECTED` |
| paused | user pause (delivery suspended; TCP may remain) |
| resumed | user resume (delivery re-enabled) |
| disconnected | `DISCONNECTED` |
| reconnected | `RECONNECTED` |
| failed | `CLOSED` after reconnect exhausted, or auth/connect error (auth distinct from network — FR-015) |

---

## Persistence

- `NatsConnectionConfig` and its `NatsSubscriptionConfig` list persist/restore through the
  **existing feature-002 project store** path used by all connections (FR-016) — no new file format,
  no new store table semantics beyond storing a `"nats"`-kind neutral connection's parameters.
- Captured messages persist as **`NeutralMessage` records**, identical to every other transport;
  they round-trip losslessly (subject, raw payload bytes, headers, reply-to) including binary and
  empty payloads (SC-002).
- Secrets (`password`, `token`, `.creds` contents) follow the project's existing credential-handling
  policy and are never written to logs in plaintext (FR-017).
