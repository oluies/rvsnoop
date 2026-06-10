# Contract: NATS Transport Adapter

**Date**: 2026-06-09 · **Feature**: 006-nats

The surface this feature exposes is the **NATS transport adapter** plugged into the feature-004
transport port and registry, plus the conversion and configuration behaviour the application relies
on. Assertions are verifiable; all are designed to be checkable **without a live NATS server** (mock
client seam), except those explicitly marked as opt-in integration. Each assertion is tied to spec
FR-/SC- ids.

---

## C1. Transport port & registration (consumes feature 004)

The adapter MUST implement the feature-004 `Transport` port (connect / subscribe / publish / close)
and register under transport kind `"nats"`.

| Operation | Behaviour |
|-----------|-----------|
| register (`NatsTransportModule`) | Registers the adapter under kind `"nats"` in the 004 registry — additive, no core/UI/other-adapter edits |
| `connect(config)` | Opens a jnats connection using `NatsConnectionConfig` (URLs, auth, TLS, reconnect); reports state via the 004 connection-state model |
| `subscribe(subject, queueGroup?)` | Subscribes to a NATS subject (wildcards verbatim); delivers messages into the ledger as `NeutralMessage` records |
| `publish(...)` | **No-op / unsupported** — RvSnoop is a passive tracer; publish/request-reply is out of scope |
| `close()` | Drains/unsubscribes, releases the connection; no further records produced |

### Assertions
- `CONTRACT-NATS-PORT-1`: Registering `NatsTransportModule` makes a connection declaring kind
  `"nats"` resolve to the NATS adapter at connect time, with **zero** changes to the core, ledger,
  UI, or other adapters (FR-001, FR-021; SC-001, SC-007).
- `CONTRACT-NATS-PORT-2`: The record model, ledger, and UI reference **no** NATS/jnats types; all
  NATS code is confined to `org.rvsnoop.transport.nats` (+ its UI panel) (FR-001, FR-021; SC-007).
- `CONTRACT-NATS-PORT-3`: A NATS connection and another transport's connection coexist in one
  project and both feed the same trace, each record attributed to its originating connection
  (FR-021; SC-007).

## C2. Subject mapping & wildcards

- `CONTRACT-NATS-SUBJ-1`: A subscription subject is passed to NATS **verbatim**; no TIBCO-style
  translation is applied (FR-006).
- `CONTRACT-NATS-SUBJ-2`: `*` matches **exactly one** token — `foo.*` matches `foo.a` and `foo.b`
  and does **not** match `foo.a.b` (FR-006; SC-003).
- `CONTRACT-NATS-SUBJ-3`: `>` matches **one or more trailing** tokens — `foo.>` matches `foo.a.b`
  (FR-006; SC-003).
- `CONTRACT-NATS-SUBJ-4`: An illegal subject (`>` not in tail position, empty token) is rejected
  with a clear validation error (FR-014).
- `CONTRACT-NATS-SUBJ-5`: A subscription MAY carry a queue-group; when set the subscription joins
  that group (FR-007). (Routing behaviour itself is a server concern; the config round-trips.)
- `CONTRACT-NATS-SUBJ-6`: Across the tested subject set, the local wildcard matcher yields **zero**
  false matches or misses vs. NATS semantics (SC-003).

## C3. Message → NeutralMessage conversion

- `CONTRACT-NATS-MSG-1`: A received NATS message converts to the **shared** `NeutralMessage` (not a
  new type) preserving, without loss: subject, raw payload bytes, all headers (incl. multi-valued),
  reply-to when present, and envelope fields (timestamp, connection, sequence) (FR-008, FR-009;
  SC-002).
- `CONTRACT-NATS-MSG-2`: The payload is represented as a **single raw-bytes leaf**; the transport
  performs **no** structural parsing of the body (FR-009).
- `CONTRACT-NATS-MSG-3`: A **binary** (arbitrary-bytes) payload round-trips byte-for-byte with no
  truncation and no text mangling (FR-010; SC-002).
- `CONTRACT-NATS-MSG-4`: An **empty** (zero-length) payload yields a record with an empty payload —
  it is **not** dropped (FR-010; edge case).
- `CONTRACT-NATS-MSG-5`: A message with **no headers** and one with **multi-valued headers** both
  convert correctly (multi-valued preserved as a string-list field) (FR-009; edge case).
- `CONTRACT-NATS-MSG-6`: A message carrying a **reply-to** subject records the reply-to; RvSnoop
  does **not** answer the request (FR-009; passive-tracer assumption).
- `CONTRACT-NATS-MSG-7`: A converted record persists through and restores from the feature-002 store
  with subject, raw payload, headers, and reply-to recoverable losslessly (FR-016; SC-002).

## C4. Connection configuration, auth & validation

- `CONTRACT-NATS-CFG-1`: A NATS connection accepts **one or more** server URLs (FR-002).
- `CONTRACT-NATS-CFG-2`: All four auth modes — anonymous, username/password, token, credentials-file
  (`.creds`) — can be configured, persisted, and restored (FR-003; SC-004).
- `CONTRACT-NATS-CFG-3`: TLS can be enabled/disabled per connection (FR-004).
- `CONTRACT-NATS-CFG-4`: Invalid config (malformed URL, missing required credential, unreadable
  `.creds`) is rejected with a clear validation error and leaves **no** partial/zombie connection
  (FR-014).
- `CONTRACT-NATS-CFG-5`: An **authentication** failure is reported **distinctly** from a
  network/connectivity failure (FR-015; SC-004).
- `CONTRACT-NATS-CFG-6`: Credentials (password, token, `.creds`) are **never** written to logs in
  plaintext and follow the project's existing credential policy (FR-017).
- `CONTRACT-NATS-CFG-7`: A NATS connection and its subscriptions persist with and restore from the
  project, like other transports' connections (FR-016).

## C5. Lifecycle & resilience

- `CONTRACT-NATS-LIFE-1`: Start, stop/pause, resume, disconnect, reconnect, and failed states are
  represented through the 004 common connection-state model and surfaced like other transports
  (FR-011).
- `CONTRACT-NATS-LIFE-2`: After a simulated **transient disconnect**, an active capture resumes
  automatically and the state transitions through disconnected → reconnected (FR-012; SC-008).
- `CONTRACT-NATS-LIFE-3`: When reconnection is exhausted, the connection is shown as **failed** with
  a clear reason and the application remains usable (FR-012).
- `CONTRACT-NATS-LIFE-4`: A user **pause** stops new records until **resume**, after which capture
  continues (FR-011; US3).
- `CONTRACT-NATS-LIFE-5`: Stopping/removing a subscription produces **no** further records for that
  subject (FR-005).
- `CONTRACT-NATS-LIFE-6`: When two active subscriptions match the same delivered message, the
  adapter applies the documented policy (one record per delivery the client receives) and does
  **not** crash or corrupt the trace (FR-013).
- `CONTRACT-NATS-LIFE-7`: Message capture and connection operations do **not** block the UI thread
  (FR-020).

## C6. Dependency, licensing & testability

- `CONTRACT-NATS-DEP-1`: Every dependency added by this feature is **Apache-2.0-compatible**; no new
  copyleft and no proprietary jar is introduced (jnats is Apache-2.0) (FR-018; SC-006).
- `CONTRACT-NATS-DEP-2`: The jnats dependency is pinned to a **single** version in the build's
  version catalog (Principle V; depends on feature 001).
- `CONTRACT-NATS-TEST-1`: The full NATS test suite (subject/wildcard, conversion, config/validation,
  lifecycle) runs and passes with **no live external NATS server** — mock client seam by default,
  with real-protocol coverage behind an opt-in, skipped-by-default in-process server (FR-019;
  SC-005).
- `CONTRACT-NATS-TEST-2` (gate): if no Apache-2.0 + Java-17 embeddable server qualifies (research
  R5), the suite falls back to **mock-only** and still satisfies FR-019/SC-005.

---

## Cross-feature prerequisites (unverifiable until those features land)

- **Feature 004** must define the `Transport` port, the registry, the neutral connection model, and
  the shared `NeutralMessage` (incl. a raw-bytes leaf — research R1) before C1/C3 can be wired.
- **Feature 002** must provide the project store for C3-MSG-7 and C4-CFG-7 persistence.
- **Feature 001** must provide the Gradle build + version catalog + offline CI for C6.

These DRAFT contracts are authored without a build environment; all build/runtime assertions are
**unverified** until the above land.
