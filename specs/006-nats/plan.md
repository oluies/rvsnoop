# Implementation Plan: NATS Transport

**Branch**: `006-nats` | **Date**: 2026-06-09 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `specs/006-nats/spec.md`

## Summary

Add a **NATS transport adapter** behind the feature-004 transport abstraction so RvSnoop can trace
core (publish/subscribe) NATS traffic alongside Rendezvous and EMS, with **no NATS-specific
dependency** leaking into the record model, ledger, or UI (Constitution Principle II). The adapter
uses the official **NATS Java client (jnats, Apache-2.0)** — a clean licensing posture unlike the
proprietary TIBCO libraries. RvSnoop subscription "subjects" pass through to NATS verbatim with
NATS wildcard semantics (`*` one token, `>` trailing tokens) honoured as-is and an optional
per-subscription queue-group. Because a NATS message body is **opaque bytes** (no typed field tree
like `TibrvMsg`/JMS), each received message is converted to the shared `NeutralMessage` as **a
single raw-bytes payload field, NATS headers projected as named string/string-list fields, plus the
standard envelope fields** (subject, reply-to, timestamp, originating connection, sequence) — the
transport attempts **no structural parsing** of the body. The connection model supports four auth
modes (anonymous, username/password, token, credentials-file `.creds` = JWT+nkey) and configurable
TLS, and is persisted through the same project-store path (feature 002) as other connections. All
transport logic is testable **without a live NATS server** via a mockable client seam and, where a
real protocol is required, an in-process embeddable server. Three cross-feature dependencies shape
the plan: this feature **consumes** the 004 port + `NeutralMessage`, the 002 project store, and the
001 Gradle build/version-catalog/CI — none of which exist in the authoring environment, so all
wiring claims here are **unverified** (see research `(verify)` markers).

## Technical Context

**Language/Version**: Java (per feature 001: Java 17 toolchain). Adds the jnats client.

**Primary Dependencies**: **add** `io.nats:jnats` (Apache-2.0; pure-Java, no native libs). **Test
only**: a mockable client seam plus, where protocol fidelity is needed, an embeddable in-process
NATS server (candidate: `io.nats:jnats-server-runner` / a Java-spawned `nats-server` harness —
Apache-2.0; see research R5, `(verify)`). **Consumes** from feature 004: the transport port
(connect/subscribe/publish/close), the transport registry, the neutral connection model, and the
shared `NeutralMessage`. **Consumes** from feature 002: the `ProjectStore` persistence path.
Existing: Guice (DI for adapter/registry binding), EventBus, Glazed Lists (ledger), the record
table/filter UI.

**Storage**: None new. NATS connection configuration + subscriptions persist through the existing
project store (feature 002); captured messages persist as `NeutralMessage` records like every other
transport. No new file format.

**Testing**: JUnit 4.4. New adapter tests cover subject/wildcard mapping, message→neutral
conversion (binary, empty, multi-valued headers, reply-to), connection config/validation, auth-mode
selection, and lifecycle (connect/pause/resume/disconnect/reconnect/failed) — all runnable with **no
live NATS server** (mock seam; optional in-process server), satisfying Principle III (FR-019,
SC-005).

**Target Platform**: Cross-platform desktop JVM. jnats is pure-Java (no native libraries), so it
adds no platform-specific provisioning — a cross-platform advantage over native-bundling deps.

**Project Type**: Single desktop-app project; the new code is a self-contained transport adapter
package under `org.rvsnoop.transport.nats` plus a small UI configuration panel; it touches the core
only through the 004 port and registry (additive).

**Performance Goals**: Capture a high-volume burst on a subscribed subject without freezing the UI
(FR-020) or losing records beyond NATS's own delivery guarantees (FR-013). Message delivery runs on
the client's dispatcher threads and hands records to the existing async ledger path off the UI
thread.

**Constraints**: Additive only — no behaviour change to existing transports or the core
(FR-021/SC-007); offline-testable (FR-019/SC-005); lossless neutral round-trip including binary and
empty payloads (FR-009/FR-010/SC-002); Apache-2.0-only dependencies, no new copyleft, no proprietary
jars (FR-018/SC-006); credentials never logged in plaintext (FR-017).

**Scale/Scope**: One adapter package (transport + connection model + subscription model + message
converter + subject/wildcard handling + auth + reconnection wiring), one UI config panel, a registry
binding, the jnats version-catalog entry, and the test suite. No core/ledger/UI semantic changes.

**NEEDS CLARIFICATION**: none outstanding. The spec's two `[CLARIFY]` items (opaque-payload neutral
mapping; auth-mode scope) are resolved as documented defaults in the spec's Assumptions and carried
here as managed reconciliation items against feature 004 (see Complexity Tracking). Remaining
unknowns are technical and resolved in Phase 0 research.

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

Evaluated against `.specify/memory/constitution.md` v1.0.0:

| Principle | Assessment | Status |
|-----------|------------|--------|
| I. Licensing & Provenance | jnats is **Apache-2.0** — fully compatible, **no** new copyleft, and a notable improvement over the proprietary TIBCO RV/EMS libraries (no externalization, no vendor provisioning, no uncommitted jar). The embeddable test server must also be Apache-2.0-compatible — a Phase 0 gate (R5); if none qualifies, fall back to mocking only. New files carry the ASL 2.0 header. (FR-018/SC-006.) | ✅ PASS (improves posture) |
| II. Transport-Agnostic Core | The adapter plugs into the 004 port + registry; the record model, ledger, and UI gain **no** NATS dependency. Purely additive — existing transports unchanged (FR-001/FR-021/SC-007). The opaque-payload mapping must be expressed using the **existing** `NeutralMessage` leaf shape (no new neutral type). | ✅ PASS (exercises the seam) |
| III. Tests for Domain & Transport Logic | Subject/wildcard mapping, conversion, validation, and lifecycle tested with **no live NATS server** via a mock client seam + optional in-process server (FR-019/SC-005). | ✅ PASS |
| IV. Reproducible, Automated Build & CI | Inherits feature 001; jnats added to the version catalog with one pinned version, built on the Java 17 toolchain, tests run offline in CI. Unverified until 001 is authoritative. | ✅ PASS (depends on 001) |
| V. Dependency Currency & Supply-Chain | Adds a **maintained, official** client, one pinned version, no duplicate libraries, Apache-2.0; Dependabot (001) tracks it. Any test-only embeddable server is pinned and dev/test-scoped. | ✅ PASS |

**Gate result: PASS** (and improves Principle I vs. the proprietary transports). The real risks are
cross-feature ordering (004/002/001) and the opaque-payload/`NeutralMessage` reconciliation —
tracked in Complexity Tracking, none blocks the gate.

## Project Structure

### Documentation (this feature)

```text
specs/006-nats/
├── plan.md              # This file
├── research.md          # Phase 0 output
├── data-model.md        # Phase 1 output
├── quickstart.md        # Phase 1 output
├── contracts/
│   └── nats-transport-contract.md   # the transport-adapter contract
└── checklists/          # (existing) requirements checklist
```

### Source Code (repository root)

```text
# New — self-contained NATS adapter package (consumes the 004 port; no core edits)
src/main/org/rvsnoop/transport/nats/NatsTransport.java          # implements the 004 Transport port (connect/subscribe/publish-noop/close)
src/main/org/rvsnoop/transport/nats/NatsConnectionConfig.java   # server URLs, auth mode + credential, TLS, reconnection policy
src/main/org/rvsnoop/transport/nats/NatsAuthMode.java           # ANONYMOUS | USER_PASSWORD | TOKEN | CREDS_FILE
src/main/org/rvsnoop/transport/nats/NatsSubscription.java       # subject (wildcarded) + optional queue-group; start/stop
src/main/org/rvsnoop/transport/nats/NatsMessageConverter.java   # NATS msg → NeutralMessage (raw payload + headers + envelope)
src/main/org/rvsnoop/transport/nats/NatsSubjects.java           # subject validation + NATS wildcard (*/>) matching helpers
src/main/org/rvsnoop/transport/nats/NatsTransportModule.java    # Guice module: registers the adapter under kind "nats"
src/main/org/rvsnoop/transport/nats/NatsClientFactory.java      # seam over the jnats Connection (mockable for offline tests)
src/main/org/rvsnoop/ui/NatsConnectionPanel.java                # UI config panel (reuses the shared new-connection dialog)
src/main/org/rvsnoop/ui/NatsConnectionPanel.properties          # i18n labels (mirrors existing *.properties convention)

src/test/org/rvsnoop/transport/nats/NatsSubjectsTest.java               # wildcard match correctness (SC-003)
src/test/org/rvsnoop/transport/nats/NatsMessageConverterTest.java       # binary/empty/multi-header/reply-to conversion (SC-002)
src/test/org/rvsnoop/transport/nats/NatsConnectionConfigTest.java       # config validation + auth-mode persistence (SC-004)
src/test/org/rvsnoop/transport/nats/NatsTransportLifecycleTest.java     # connect/pause/resume/disconnect/reconnect via mock seam (SC-008)
src/test/org/rvsnoop/transport/nats/NatsTransportIntegrationTest.java   # opt-in: end-to-end against an in-process server (skipped if unavailable)

# Modified — minimal, additive
gradle/libs.versions.toml + build.gradle.kts (feature 001)  # add io.nats:jnats (pinned); test-only embeddable server
src/main/org/rvsnoop/RvSnoopModule.java (or the app's Guice bootstrap)  # install NatsTransportModule (one binding line)
```

**Structure Decision**: Keep the NATS code in a self-contained `org.rvsnoop.transport.nats` package
that depends **only** on the feature-004 port, registry, neutral connection model, and the shared
`NeutralMessage` — never the reverse. The adapter implements the 004 `Transport` port; a
`NatsTransportModule` registers it under transport kind `"nats"` so connections declaring that kind
resolve to it at connect time (FR-001, mirroring 004's registry design). A `NatsClientFactory` seam
wraps the jnats `Connection` so lifecycle and conversion tests run against a mock without a live
server (FR-019). The `NatsConnectionPanel` plugs into the shared new-connection dialog the same way
other transports' panels do — no new top-level UI flow (SC-001). The package layout intentionally
parallels feature 005 (`org.rvsnoop.transport.ems`) for consistency across the two new transports.

## Complexity Tracking

> Real risks and cross-feature dependencies; none blocks the gate but all need active management.

| Item | Why it arises | Handling / alternative rejected |
|------|---------------|---------------------------------|
| **Depends on feature 004 (port + NeutralMessage + registry)** | This adapter is meaningless without the 004 abstraction; the exact port signature, registry mechanism, neutral connection model, and `NeutralMessage` leaf shape are defined by 004, not here. **004 MUST land before 006.** | Plan to the 004 surface as specified in `specs/004-transport-abstraction/spec.md`; verify the wiring once 004 is merged. If the 004 port differs, only the thin adapter classes change. Alternative (define an independent NATS-only abstraction) rejected — it would violate Principle II and duplicate the neutral model. |
| **Opaque-payload ↔ `NeutralMessage` reconciliation** (`[CLARIFY]`) | NATS bodies are raw bytes with no typed field tree, but `NeutralMessage` was shaped (002/004) around a TIBCO/JMS field tree. The documented default maps the body to **one raw-bytes leaf** + headers as named string/string-list fields + envelope fields. This depends on the neutral model permitting a raw-bytes leaf and the UI rendering bytes (hex/text). | Phase 0 (R1) confirms the neutral model's leaf types and that the detail view renders bytes; if it lacks a raw-bytes leaf, coordinate a small **additive** extension with 004/002 (shared, done once). Alternative (transport-side structural parsing of JSON/Protobuf) rejected — explicitly out of scope; content decoding is a later additive concern. |
| **Offline test server must be Apache-2.0 + Java-17** (Principle I/III) | FR-019/SC-005 require broker-free tests; some protocol paths (real subscribe/wildcard delivery, reconnection) are best proven against an actual server. The embeddable/in-process server must itself be Apache-2.0-compatible and run under Java 17. | Phase 0 (R5) evaluates an Apache-2.0 in-process server harness `(verify)`; gate it behind an opt-in integration profile (skipped by default), with the **default** suite using the mock client seam only. If no qualifying server exists, tests fall back to mock-only (still satisfies FR-019). |
| **Depends on feature 001 (build + version catalog + CI)** | Declaring/pinning jnats, building on Java 17, and running offline tests in CI all assume 001's Gradle build is authoritative. **001 is entangled with 002/003** (the build that also wires DuckDB and dependency upgrades). | Treat 001 as a hard prerequisite; the version-catalog entry and CI test stage are unverifiable until 001 lands. Add jnats to the catalog as a single pinned version; Dependabot (001) then tracks it (Principle V). |
| **Depends on feature 002 (project store)** | NATS connection config + subscriptions must persist/restore through the same store path as other connections (FR-016). The store's connection serialization must accommodate a transport-neutral connection that declares kind `"nats"` and carries NATS-specific parameters. | Persist via the 004 neutral connection model through the 002 store; confirm the store round-trips a `"nats"`-kind connection and its subscriptions. Credentials handled per the project's existing credential policy and never logged in plaintext (FR-017). Alternative (a separate NATS config file) rejected — inconsistent with other transports (FR-016). |
| **Reconnection / lifecycle mapping** | jnats has its own reconnection/state callbacks; these must map onto 004's common connection-state model (start/stop/pause/resume/disconnect/reconnect/failed) and surface like other transports (FR-011/FR-012). | R3 maps jnats `ConnectionListener` events to the 004 state model; reconnection policy is a connection setting. Auth failures reported distinctly from network failures (FR-015) by inspecting the jnats exception/auth-violation callbacks. |
| **Credential handling for `.creds`** | The `.creds` (JWT+nkey) file is a secret on disk; an unreadable/expired/malformed file must yield a clear, auth-specific (not network) error and never be logged (FR-014/FR-015/FR-017). | Validate readability at config time; surface a validation error and leave no zombie connection. Pass the file to jnats's credentials authenticator; never echo its contents to logs. |
