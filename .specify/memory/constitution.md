<!--
Sync Impact Report
==================
Version change: (none) → 1.0.0  (initial ratification)
Bump rationale: First concrete constitution replacing the unfilled template. MAJOR
  baseline established at 1.0.0.

Principles defined:
  I.   Licensing & Provenance (Apache 2.0)
  II.  Transport-Agnostic Core (Pluggable Messaging Backends)
  III. Tests for Domain & Transport Logic
  IV.  Reproducible, Automated Build & CI
  V.   Dependency Currency & Supply-Chain Hygiene

Added sections:
  - Technology & Dependency Constraints (Section 2)
  - Development Workflow & Quality Gates (Section 3)
  - Governance

Removed sections: none (template placeholders fully replaced)

Templates requiring updates:
  - .specify/templates/plan-template.md      ✅ compatible (Constitution Check gate
       already references the constitution dynamically; no edit needed)
  - .specify/templates/spec-template.md      ✅ compatible (no constitution coupling)
  - .specify/templates/tasks-template.md     ✅ compatible (no constitution coupling)
  - .specify/templates/checklist-template.md ✅ compatible (generic)

Follow-up TODOs: none. Ratification date set to initial adoption date (2026-06-09).
-->

# RvSnoop Constitution

RvSnoop is a cross-platform Java desktop application that gives developers and operations
staff a feature-rich interface for tracing messaging-middleware traffic. This constitution
defines the non-negotiable principles that govern its evolution, including the roadmap to
support multiple transports (TIBCO Rendezvous, TIBCO EMS, NATS) and a modernized,
automated build and dependency pipeline.

## Core Principles

### I. Licensing & Provenance (Apache 2.0)

Every source file MUST carry the Apache Software License 2.0 header and the project
copyright line. RvSnoop is distributed under Apache 2.0 and MUST remain so. Third-party
dependencies MUST be license-compatible with Apache 2.0; a dependency under a copyleft or
otherwise incompatible license MUST NOT be introduced. Proprietary dependencies (e.g.
TIBCO Rendezvous/EMS client libraries) MUST NOT be redistributed in the repository and MUST
be obtained by the user from the vendor.

Rationale: The project's licensing posture is part of its identity and redistribution
rights; provenance gaps create legal risk for every downstream user.

### II. Transport-Agnostic Core (Pluggable Messaging Backends)

The record model, ledger, matchers, and UI MUST NOT depend on any specific messaging
system. Each transport (Rendezvous, EMS, NATS, and any future backend) MUST be implemented
as an adapter behind a common connection/subscription abstraction, so backends are added or
removed without changing the domain model or UI. New transports MUST be additive: adding one
MUST NOT break or behaviourally change existing transports.

Rationale: The roadmap explicitly adds EMS and NATS alongside Rendezvous. Coupling the core
to one middleware would make every new transport a rewrite; a clean abstraction makes them
plug-ins.

### III. Tests for Domain & Transport Logic

Non-UI domain logic — ledger, record model, matchers, filtered views, I/O — MUST have JUnit
tests. Every transport adapter MUST have tests that exercise its parsing and
connection-lifecycle logic without requiring a live broker (use fakes/recorded data). All
tests MUST pass (`ant test`) before a change is merged. Bug fixes SHOULD add a regression
test reproducing the defect.

Rationale: This is a long-lived tool undergoing modernization and transport expansion;
tests on the transport-independent core and each adapter are what make refactors and new
backends safe. Full TDD is not mandated, but untested core/transport logic is not
acceptable.

### IV. Reproducible, Automated Build & CI

The build MUST be reproducible and run offline: open-source dependencies are vendored (or
resolved from a pinned manifest) and proprietary paths are externalized via
`build.properties`, never hard-coded. Every push and pull request MUST be validated by CI
that, at minimum, compiles the project and runs the full test suite; a red build MUST block
merge. Build logic MUST live in version-controlled build files, not in undocumented local
or CI-only steps.

Rationale: The roadmap adds CI validation. A build that only works on one machine, or checks
that exist only in someone's head, cannot guard a project that multiple transports and
automated dependency updates will churn.

### V. Dependency Currency & Supply-Chain Hygiene

Dependencies MUST be kept current and free of known vulnerabilities. Automated dependency
updates (e.g. Dependabot) MUST be enabled, and update PRs MUST pass CI before merge. Each
dependency MUST be pinned to an explicit version; there MUST be exactly one version of a
given library on the build path. Adding a dependency MUST be justified against existing
capabilities (avoid redundant libraries) and MUST satisfy Principle I.

Rationale: The roadmap calls for upgrading components to their latest versions and adding
Dependabot. Stale, duplicated, or vulnerable dependencies are the most common source of
security and build-rot problems in a long-lived JVM application.

## Technology & Dependency Constraints

- Language/runtime: Java targeting the JVM. RvSnoop MUST remain cross-platform — no
  OS-specific behaviour or paths beyond what is isolated behind a documented abstraction.
  The minimum supported Java version MUST be stated in the build configuration and the
  README, and MUST be raised only as a deliberate, documented amendment.
- Build system: Apache Ant via `build.xml` is the system of record. Migrating to another
  build tool (e.g. Gradle/Maven) is permitted only as a documented amendment that preserves
  Principle IV (reproducible, offline-capable, CI-validated).
- Dependency management: Open-source dependencies are vendored under `lib/` (or resolved via
  a pinned manifest if migrated). Proprietary TIBCO libraries are expected at an externally
  configured location and MUST NOT be committed.
- Transports: Rendezvous is the established backend; TIBCO EMS and NATS are roadmap
  backends. All MUST sit behind the Principle II abstraction.
- Architecture: Domain logic is decoupled from the Swing UI via dependency injection and an
  event bus; user-triggered behaviour is expressed as actions. New code MUST follow this
  separation rather than wiring UI directly to messaging or persistence.

## Development Workflow & Quality Gates

- Continuous integration MUST run on every pull request and MUST, at minimum: compile, run
  `ant test`, and run the static-analysis target (`ant analyze`). Failures block merge.
- Dependabot (or equivalent) MUST be configured; its PRs go through the same CI gates.
- Code review is required before merge to the default branch. Reviewers MUST verify license
  headers (Principle I), test presence for new domain/transport logic (Principle III), and
  that new transports preserve existing ones (Principle II).
- New external-facing references (URLs, issue links, project metadata) MUST point to the
  current canonical locations, not retired hosts (e.g. SourceForge).
- Complexity that violates a principle MUST be documented and justified in the relevant
  plan's Complexity Tracking section, or the change MUST be simplified.

## Governance

This constitution supersedes other process conventions where they conflict. Amendments MUST
be made by editing this file, MUST state the rationale, and MUST update the version and
dates below according to semantic versioning:

- MAJOR: backward-incompatible governance change — removing or redefining a principle.
- MINOR: adding a principle/section or materially expanding required guidance.
- PATCH: clarifications, wording, and non-semantic refinements.

All pull requests MUST be checkable against these principles; the Constitution Check gate in
the planning workflow exists to enforce this. When a principle is intentionally not met, the
deviation MUST be explicit and justified, never silent. Runtime development guidance for
coding agents lives in `CLAUDE.md`, which MUST stay consistent with this constitution.

**Version**: 1.0.0 | **Ratified**: 2026-06-09 | **Last Amended**: 2026-06-09
