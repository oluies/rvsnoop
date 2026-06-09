# Phase 0 Research: NATS Transport

**Date**: 2026-06-09 · **Feature**: 006-nats

Resolves the technical unknowns for the NATS transport adapter. Items marked **(verify)** are
best-known and MUST be confirmed in a real build environment — no network, Gradle, JDK 17, jnats
jar, or NATS server was available when authoring these DRAFT artifacts. Cross-feature dependencies
(004 abstraction, 002 store, 001 build) are unverifiable until those features land.

---

## R1. Neutral representation of an opaque NATS payload (FR-009, FR-010; the `[CLARIFY]` item)

- **Decision**: Map a received NATS message to the **shared** `NeutralMessage` (feature 004/002 —
  not a new type) as: (a) a **single top-level raw-bytes payload field** holding the body verbatim;
  (b) the NATS **headers** projected as named fields with **string or string-list** values
  (multi-valued headers preserved); (c) the **reply-to** subject as a field when present; and (d)
  the standard **envelope** fields — subject, timestamp, originating connection, sequence — populated
  the same way other transports populate them. The transport performs **no structural parsing** of
  the body.
- **Rationale**: A NATS body is opaque bytes with no typed field tree (unlike `TibrvMsg`/JMS), so a
  single raw-bytes leaf is the lossless, honest representation (SC-002). Headers and reply-to are the
  only structured metadata NATS carries, so they map cleanly to named fields. This keeps the core
  transport-agnostic (Principle II) and defers content-type decoding (JSON/Protobuf) to a later,
  additive feature.
- **Reconciliation gate (verify against feature 004)**: confirm the shared `NeutralMessage` permits
  a **raw-bytes leaf field** and that the record detail view renders bytes (hex/text toggle) without
  mangling — feature 004 already requires preserving "binary values" in the field tree, and 002/005
  already introduce raw-bytes leaves (002's portable bytes; 005's bytes/object bodies), so a
  raw-bytes leaf should already exist. If it does not, a small **additive** extension to the neutral
  model is coordinated once with 004/002 (not duplicated here). **(verify)**
- **Alternatives considered**: transport-side JSON/Protobuf decoding into a field tree (rejected —
  out of scope, content-type-aware, and would couple the adapter to payload schemas); storing the
  body as a base64 text field (rejected — lossy/awkward for binary, and the neutral model already
  supports raw bytes); a NATS-specific message type (rejected — violates the single-neutral-model
  rule of 004/002).

## R2. NATS subject ↔ RvSnoop subscription mapping & wildcards (FR-005, FR-006, SC-003)

- **Decision**: RvSnoop subscription "subjects" are passed to NATS **verbatim**; NATS wildcard
  tokens are honoured as-is — `*` matches **exactly one** token, `>` matches **one or more trailing**
  tokens (only valid as the final token). RvSnoop imposes **no** TIBCO-style subject translation.
  Subject validation rejects illegal patterns (e.g. `>` not in tail position, empty tokens) at
  config time.
- **Rationale**: NATS users expect native NATS subject semantics; a translation layer would surprise
  them and risk false matches/misses (SC-003 demands zero). Passing through is the simplest correct
  behaviour and matches the spec's documented default.
- **Wildcard semantics reference** `(verify)`: NATS subjects are dot-delimited tokens; `*` is a
  single-token wildcard, `>` is a full-tail wildcard valid only as the last token. `foo.*` matches
  `foo.a`/`foo.b` but **not** `foo.a.b`; `foo.>` matches `foo.a.b` and `foo.a`. A local matcher
  (`NatsSubjects`) implements these rules for unit tests so wildcard correctness is provable without
  a server.
- **Alternatives considered**: reuse RvSnoop/TIBCO subject matching (rejected — different wildcard
  semantics, would mis-subscribe); rely solely on the server to match (rejected — can't unit-test
  offline, and SC-003 needs a tested matcher).

## R3. Connection lifecycle & reconnection mapping (FR-011, FR-012, SC-008)

- **Decision**: Map the jnats `Connection` status and `ConnectionListener` callbacks
  (`CONNECTED`, `DISCONNECTED`, `RECONNECTED`, `CLOSED`, `LAME_DUCK`) onto feature 004's common
  connection-state model (start, stop/pause, resume, disconnect, reconnect, failed) and surface them
  through the same UI path other transports use. Reconnection is enabled via jnats `Options`
  (`maxReconnects`, `reconnectWait`) driven by a per-connection reconnection policy. When reconnect
  is exhausted, surface a **failed** state with a clear reason; the app stays usable. **(verify
  exact listener/status enum names against the pinned jnats version.)**
- **Rationale**: Reusing 004's state model keeps NATS connections behaving like every other
  transport (FR-011) and satisfies the transient-disconnect resume scenario (SC-008) using jnats's
  built-in reconnection rather than re-implementing it.
- **Pause/resume**: an explicit user pause stops dispatching records (drain/unsubscribe or suspend
  the dispatcher) without tearing down the TCP connection where practical; resume re-enables
  delivery. **(verify** jnats dispatcher drain/suspend semantics.**)**
- **Alternatives considered**: custom reconnection loop on top of a bare connection (rejected —
  duplicates well-tested client behaviour); closing/reopening on every pause (rejected — heavier,
  changes observable reconnect counts).

## R4. Authentication modes (FR-003, FR-014, FR-015, FR-017; second `[CLARIFY]` item)

- **Decision**: Support exactly four modes via jnats `Options`/`AuthHandler`:
  - **Anonymous** — no credentials.
  - **Username/password** — `Options.userInfo(user, pass)`.
  - **Token** — `Options.token(token)`.
  - **Credentials file** (`.creds` = NATS JWT + nkey) — jnats credentials authenticator pointed at
    the file path (e.g. `Options.authHandler(Nats.credentials(path))`). **(verify exact API.)**
  TLS is an independent boolean toggle (`Options.secure()` / `sslContext`). Bare-nkey-only and
  external/custom callback auth are **out of scope** (FR-003).
- **Rationale**: These four cover the common NATS deployments (open dev servers, simple
  user/password or token gateways, and modern JWT/nkey `.creds` from NATS accounts/operators). They
  are all first-class in jnats. Anonymous + token + user/pass + `.creds` is the documented default
  scope.
- **Error distinction (FR-015)**: a jnats authorization-violation / authentication error is mapped
  to an **auth-specific** failure, distinct from a connect/network failure, by inspecting the error
  callback / exception type. **(verify** jnats auth-error signalling.**)**
- **Secret handling (FR-017)**: credentials (password, token, `.creds` path/contents) are handled
  per the project's existing credential policy and **never** written to logs in plaintext.
- **Alternatives considered**: nkey-only/seed auth and pluggable callback auth (rejected —
  out-of-scope, niche for a tracing tool); deferring `.creds` to a later feature (rejected —
  `.creds` is the dominant modern NATS auth and is explicitly in FR-003).

## R5. Broker-free testing strategy (FR-019, SC-005; Principle III gate)

- **Decision**: Two layers. (1) **Default suite** — unit tests against a **mockable client seam**
  (`NatsClientFactory` returning a fake `Connection`/dispatcher), covering subject/wildcard mapping,
  message→neutral conversion (binary/empty/multi-header/reply-to), config validation, auth-mode
  selection, and lifecycle-state mapping. No server, no network. (2) **Opt-in integration profile** —
  an **in-process embeddable NATS server** started for the test run to prove real subscribe/wildcard
  delivery and reconnection; **skipped by default** and gated by an environment/profile flag.
- **Embeddable server candidate** `(verify)`: a Java test harness that downloads/spawns the
  Apache-2.0 `nats-server` binary (e.g. `io.nats:jnats-server-runner`) — **Apache-2.0** and
  Java-17-compatible. ⚠ **Principle I/III gate**: confirm the chosen harness and any server binary it
  pulls are Apache-2.0-compatible and do not require committing a binary to the repo. If no
  qualifying embeddable server exists, **fall back to mock-only** for the default and integration
  suites — still satisfies FR-019 (logic is covered) at the cost of real-protocol coverage.
- **Rationale**: The mock seam guarantees the offline/CI requirement (SC-005) unconditionally; the
  opt-in server raises confidence on the parts only a real protocol exercises (wildcard routing,
  reconnection) without making CI depend on a broker.
- **Alternatives considered**: requiring a live external NATS server (rejected — violates Principle
  III / SC-005); a pure-Java reimplementation of the NATS protocol for tests (rejected — high effort,
  fidelity risk); Testcontainers + Docker (rejected — adds a Docker dependency to CI, heavier than an
  in-process server and not offline-friendly).

## R6. Dependency declaration & licensing (FR-018, SC-006; Principles I & V)

- **Decision**: Add `io.nats:jnats` (Apache-2.0, pure-Java, no native libs) to the feature-001
  version catalog as a **single pinned version** `(verify latest)`; the test-only embeddable server
  (if adopted, R5) is pinned and dev/test-scoped. Dependabot (001) tracks both.
- **Rationale**: jnats is the official client, Apache-2.0 (no new copyleft, no proprietary jar, no
  externalized provisioning — a clear improvement over the TIBCO RV/EMS path), and pure-Java (helps
  cross-platform, no JNI bundling). One pinned version satisfies Principle V's single-version rule.
- **Alternatives considered**: third-party NATS clients (rejected — official jnats is maintained and
  Apache-2.0); shading/vendoring jnats (rejected — unnecessary; standard catalog dependency suffices
  once 001 is authoritative).

## R7. Wiring & UI integration (FR-001, FR-016, FR-020, FR-021, SC-001, SC-007)

- **Decision**: A `NatsTransportModule` (Guice) registers the adapter under transport kind `"nats"`
  in the feature-004 registry — **additive**, no edits to the core, ledger, UI, or other adapters
  (mirrors how the Rendezvous/test adapters register in 004 and how EMS registers in 005). A
  `NatsConnectionPanel` plugs into the shared new-connection dialog so the user gets the standard
  connection/subscription workflow (SC-001). NATS connection config + subscriptions persist through
  the existing project store (002) via the 004 neutral connection model (FR-016). Message delivery
  runs on jnats dispatcher threads and hands `NeutralMessage` records to the existing async ledger
  path so the UI never blocks (FR-020).
- **Rationale**: Additive registration is the Principle-II contract proven by 004; reusing the shared
  dialog and store keeps the NATS experience identical to other transports and changes none of their
  behaviour (FR-021/SC-007).
- **Alternatives considered**: a bespoke NATS connection dialog/flow (rejected — duplicates UI and
  breaks SC-001's "no NATS-specific detours"); a separate persistence path for NATS config (rejected
  — inconsistent with FR-016).

---

## Resolved unknowns summary

No outstanding NEEDS CLARIFICATION. The two spec `[CLARIFY]` items are resolved as documented
defaults: **R1** (opaque body → single raw-bytes leaf + headers + envelope, reconciled with the
shared neutral model) and **R4** (four auth modes; nkey-only/callback out of scope). The managed
risks to de-risk earliest are: **R1** reconciliation against feature 004's `NeutralMessage` leaf
shape, **R5** the Apache-2.0/Java-17 embeddable-server gate (else mock-only), and the cross-feature
prerequisites **004 → 006**, **002** (store), and **001** (build/CI) — all unverifiable in this
authoring environment and marked accordingly.
