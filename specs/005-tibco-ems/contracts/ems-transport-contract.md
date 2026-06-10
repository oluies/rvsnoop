# Contract: EMS Transport Adapter Behaviour

**Date**: 2026-06-09 · **Feature**: 005-tibco-ems

The interface this feature exposes is the **EMS transport adapter** behind feature 004's transport
port, plus the **JMS → neutral** conversion behaviour the trace relies on. Contracts are **verifiable
without a live EMS broker and without the proprietary TIBCO jar** (via the in-process JMS test double),
except where explicitly marked as integration-only. Each assertion is tied to FR-/SC- ids. These
DRAFT assertions are **unverified** (authored without a build environment / 004 not yet landed) and
are provisional against feature 004's delivered port surface.

---

## C1. Transport port conformance (behind feature 004)

The EMS adapter MUST implement feature 004's transport port and register under kind `"ems"`:

| Operation | Behaviour |
|-----------|-----------|
| connect (start) | Create a JMS `Connection`/`Session` to the EMS server, attach an `ExceptionListener`, then start delivery; report CONNECTED (FR-002). |
| subscribe | Attach a consumer/browser to a topic or queue destination (FR-003). |
| receive (inbound) | Convert each JMS message to `NeutralMessage` → `Record` and feed the existing ledger pipeline (FR-004). |
| close (stop/remove) | Close consumers/browsers, sessions, connection; release provider resources; cease delivery (FR-009). |

### Assertions
- `CONTRACT-EMS-1`: A connection configured with a server address (and optional credentials) starts,
  reports a CONNECTED state, and is selectable as a subscription source — using the **same lifecycle
  controls** as other transports (FR-002; SC-001). *(test double)*
- `CONTRACT-EMS-2`: Registering the EMS adapter under kind `"ems"` requires **no** change to the core
  record model, ledger, UI, or the Rendezvous adapter; an `"ems"` connection resolves to this adapter
  at connect time (FR-001/FR-015; SC-006 of 004). *(test double)*
- `CONTRACT-EMS-3`: Stopping/removing a connection or subscription **ceases delivery and releases**
  the underlying JMS sessions/consumers/connection (FR-009). *(test double; verify resource release)*
- `CONTRACT-EMS-4`: An EMS connection and a Rendezvous connection coexist in one project and both feed
  the **same** trace, each record attributed to its originating connection; existing Rendezvous
  behaviour is unchanged (FR-015; SC-006). *(test double + RV path)*

## C2. Subscription / destination contract (topic & queue)

- `CONTRACT-SUB-1`: A **topic** subscription receives messages published to that topic; they appear as
  records attributed to the connection and topic (FR-003/FR-004; US1, SC-001). *(test double)*
- `CONTRACT-SUB-2`: A **queue** subscription receives enqueued messages as records attributed to the
  connection and queue (FR-003/FR-004; US2, SC-002). *(test double)*
- `CONTRACT-SUB-3`: When choosing a destination, **topic is the default** kind; the user may select a
  queue (FR-003; US2 scenario 2). *(test double)*
- `CONTRACT-SUB-4` (non-destructive default): A queue subscription **observes without consuming** by
  default (browse/non-destructive), leaving queued messages **intact**; a consuming mode is used only
  on **explicit opt-in** (FR-013; SC-002). *(test double — assert the queue retains its messages after
  an OBSERVE subscription)*
- `CONTRACT-SUB-5`: Subscribing to the **same destination twice** on one connection is handled
  predictably (rejected with a clear message or de-duplicated), with no duplicate-delivery surprises
  beyond broker redelivery (edge case). *(test double)*

## C3. JMS → NeutralMessage conversion contract

- `CONTRACT-CONV-1`: Each of the five JMS body kinds (text, bytes, map, stream, object) converts to
  the neutral field tree per the data-model mapping, with the body **recoverable** from the tree
  (FR-005/FR-006; SC-003). *(test double / pure unit)*
- `CONTRACT-CONV-2`: Standard JMS **headers** and user **properties** are captured as named, typed
  fields and recoverable from the neutral tree (FR-005; SC-003). *(pure unit)*
- `CONTRACT-CONV-3`: An `ObjectMessage` body is captured as **opaque raw bytes with a marker** — the
  converter performs **no Java deserialization** of the payload (FR-006, research R4). *(pure unit)*
- `CONTRACT-CONV-4`: An **uninterpretable / unknown** body is captured as **raw bytes with a marker**,
  **never dropped**, and **never throws** into the receiving pipeline (FR-006, edge case; SC-003).
  *(pure unit)*
- `CONTRACT-CONV-5`: A message with **no body** (headers/properties only) converts to a record with an
  empty body and populated header/property fields (edge case). *(pure unit)*
- `CONTRACT-CONV-6`: A **very large** message is captured **without truncation or failure** (edge
  case). *(pure unit)*
- `CONTRACT-CONV-7`: Conversion uses **only** the JMS API and the neutral model — reading a converted
  record requires **neither** a live broker **nor** the proprietary TIBCO jar (FR-005/FR-012). *(run
  the conversion tests with the proprietary jar absent from the classpath)*
- `CONTRACT-CONV-8`: Core fields (subject/destination, timestamp, type, originating connection,
  sequence) are populated **consistently** with how other transports expose them (FR-007). *(test
  double)*

## C4. Error & stability contract (SC-007)

- `CONTRACT-ERR-1`: Starting a connection to an **unreachable / wrong address** surfaces a clear,
  actionable error and leaves the connection in a stopped/error state — **no crash** (FR-008, edge
  case). *(test double injects connect failure; bounded timeout — no indefinite hang)*
- `CONTRACT-ERR-2`: **Authentication failure** produces a clear error, not a silent failure or an
  indefinite hang (FR-008, edge case). *(test double injects auth failure)*
- `CONTRACT-ERR-3`: A **mid-trace disconnect** (broker drop) is reported via the `ExceptionListener`,
  the connection reflects the lost state, and the trace is **not corrupted** and the app does not
  crash (FR-008, edge case; SC-007). *(test double fires the exception listener)*
- `CONTRACT-ERR-4`: With the EMS provider jar **absent at runtime**, attempting to use an EMS
  connection yields a **clear "must be provisioned" message**, and **other transports remain usable** —
  no uncaught `NoClassDefFoundError` reaches the UI (FR-016, edge case). *(test with the jar absent)*

## C5. Licensing / build / testability contract (Principles I, III, IV, V)

- `CONTRACT-LIB-1`: The proprietary EMS client jar (`tibjms.jar` + companions) appears **nowhere** in
  the repository (FR-010/FR-014; SC-005). *(repository inspection — verifiable now)*
- `CONTRACT-LIB-2`: With the EMS jar **absent**, the project **compiles** and the **default
  (broker-free) test suite passes** (FR-011; SC-005). *(default build/test)*
- `CONTRACT-LIB-3`: Supplying the EMS jar via the documented external mechanism makes the EMS
  transport **available at runtime** (FR-010; SC-005). *(integration-only — opt-in profile)*
- `CONTRACT-LIB-4`: CI obtains the EMS jar through a **secured** mechanism (not version control) for
  the integration stage only; absence of the secured source does **not** break the default build/test
  stages (FR-010/FR-011; SC-005). *(CI config inspection + default-stage run)*
- `CONTRACT-LIB-5`: Committed/redistributed additions (JMS API, test broker) are
  **Apache-2.0-compatible / no new copyleft**, each pinned to a **single declared version**
  (FR-014; Principles I/V). *(dependency/catalog inspection)*
- `CONTRACT-LIB-6`: The **complete** EMS transport test suite (lifecycle, subscription, conversion,
  error handling) runs and passes with **no live EMS broker** present (FR-012; SC-004). *(default
  test run)*

---

## Verification matrix (contract → FR / SC)

| Contract group | FRs | SCs |
|----------------|-----|-----|
| C1 Port conformance | FR-001, FR-002, FR-004, FR-009, FR-015 | SC-001, SC-006 |
| C2 Subscription / destination | FR-003, FR-004, FR-013 | SC-001, SC-002 |
| C3 Conversion | FR-005, FR-006, FR-007, FR-012 | SC-003 |
| C4 Error & stability | FR-008, FR-016 | SC-007 |
| C5 Licensing / build / testability | FR-010, FR-011, FR-012, FR-014 | SC-004, SC-005 |
</content>
