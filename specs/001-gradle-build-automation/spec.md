# Feature Specification: Gradle Build Migration & Automation Foundation

**Feature Branch**: `001-gradle-build-automation`

**Created**: 2026-06-09

**Status**: Draft

**Input**: User description: "Migrate the build from Apache Ant to Gradle and establish the project's automation foundation. Like-for-like migration (pin current dependency versions, no upgrades), preserve existing build capabilities and offline/proprietary-TIBCO handling, add CI that compiles and tests on every push/PR, and add automated dependency-update configuration covering build dependencies and CI workflows."

## Clarifications

### Session 2026-06-09

- Q: How should the manifest handle vendored snapshot/unreleased jars that have no matching public release coordinate? → A: Map each to the nearest released version on a public repository, accepting minor version drift for those specific libraries; each substitution is documented.
- Q: What should CI compile/validate, given the proprietary TIBCO jars are absent by default? → A: Supply the real (licensed) TIBCO jars to CI via secured storage so the full project compiles and tests; the jars stay out of the repository.
- Q: What is the minimum supported Java version going forward (the current build targets 1.5, which modern toolchains cannot)? → A: Java 17 (LTS) as the floor, built via Gradle toolchains.
- Q: What is the in-repo deliverable for the green-only merge gate, given branch protection is an admin repo setting? → A: Provide the CI workflow with clearly named required checks plus documentation of the branch-protection rule the maintainer enables.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - Reproducible build with a managed dependency manifest (Priority: P1)

A contributor clones the repository on a fresh machine and produces the same build
artifacts (compiled classes, runnable jar, distribution) as everyone else, with the project's
open-source dependencies resolved from a declared, version-pinned manifest instead of
hand-managed jar files checked into the tree. Proprietary middleware libraries that cannot be
redistributed are still sourced from an externally configured location, not the repository.

**Why this priority**: This is the foundation everything else depends on. Without a declared
dependency manifest, automated dependency updates are impossible and the build cannot be
validated consistently across machines or in CI. It must deliver value on its own even if no
other story ships.

**Independent Test**: On a clean checkout with the proprietary libraries available at the
configured location, a single build command compiles the code, runs the tests, and produces
the runnable jar — and the produced jar is functionally equivalent to the one the previous
Ant build produced from the same source and dependency versions.

**Acceptance Scenarios**:

1. **Given** a clean checkout on a machine that has never built the project, **When** a
   contributor runs the documented build command, **Then** all open-source dependencies are
   resolved automatically from the declared manifest and the build completes without manually
   placing jar files.
2. **Given** the proprietary middleware libraries are available at the externally configured
   location, **When** the contributor runs a full build, **Then** the build compiles, tests,
   packages the jar, and produces the distribution — covering the same outputs the previous
   Ant build produced.
3. **Given** the same source revision and the same pinned dependency versions, **When** the
   build runs, **Then** the resulting artifacts are equivalent to those produced by the prior
   Ant build (no behavioural change from the migration itself).
4. **Given** a contributor without network access but with a populated dependency cache,
   **When** they build, **Then** the build succeeds offline.

---

### User Story 2 - Every change is automatically validated (Priority: P2)

A maintainer receives a pull request. Before they review it, an automated pipeline has already
compiled the project and run the full test suite, and the result is visible on the pull
request. A change that fails to compile or breaks a test is clearly marked and cannot be merged
on a green-only policy.

**Why this priority**: Automated validation is the safety net that makes the later roadmap
(dependency upgrades, transport-agnostic refactor, new EMS/NATS transports) safe to attempt.
It depends on Story 1 (a build a pipeline can run) but delivers independent value the moment it
exists.

**Independent Test**: Open a pull request containing a deliberately failing test; confirm the
pipeline reports failure on the PR and the failure blocks merge. Open a passing PR; confirm the
pipeline reports success.

**Acceptance Scenarios**:

1. **Given** a pull request is opened or updated, **When** the pipeline runs, **Then** it
   compiles the project and runs the full test suite and reports pass/fail on the PR.
2. **Given** a push to a branch, **When** the pipeline runs, **Then** the same compile-and-test
   validation executes.
3. **Given** a pull request whose tests fail, **When** a maintainer attempts to merge, **Then**
   the failing required check prevents the merge.
4. **Given** a pull request that passes all checks, **When** a maintainer reviews it, **Then**
   the successful validation result is visible without re-running anything locally.

---

### User Story 3 - Dependency and pipeline updates arrive automatically (Priority: P3)

A maintainer is notified, via automatically opened pull requests, when a newer version of a
build dependency or a pipeline component is available. Each such update PR is validated by the
same automated pipeline, so the maintainer can see whether the update is safe before merging.

**Why this priority**: This operationalises the project's dependency-currency and supply-chain
principles and directly enables the next roadmap item (upgrade components to latest). It depends
on Stories 1 and 2 (a manifest to update and a pipeline to validate the update).

**Independent Test**: Confirm that the automated updater is configured for both the build
dependencies and the pipeline components, and that a generated update pull request triggers the
validation pipeline.

**Acceptance Scenarios**:

1. **Given** a build dependency has a newer released version, **When** the updater runs on its
   schedule, **Then** it opens a pull request proposing the version bump.
2. **Given** a pipeline component has a newer version, **When** the updater runs, **Then** it
   opens a pull request proposing that update too.
3. **Given** an update pull request is opened, **When** the validation pipeline runs, **Then**
   the update is compiled and tested like any other change.

---

### Edge Cases

- **Proprietary libraries absent**: When the proprietary middleware libraries are not available
  at the configured location, the build must fail with a clear, actionable message naming what is
  missing and where it is expected — never with an obscure compilation error.
- **Code path that requires proprietary libraries in CI**: The pipeline obtains the licensed
  proprietary middleware libraries from secured storage so the full project compiles and tests.
  If those secured libraries cannot be retrieved, the run must fail with a clear message naming
  the missing component — never a misleading pass or an obscure compilation error — and the
  libraries must never appear in logs or published artifacts.
- **Duplicate or conflicting dependency versions**: If the manifest would place two versions of
  the same library on the build path, the build must surface the conflict rather than silently
  choosing one.
- **Offline build with a cold cache**: A build with no network and no prior cache cannot succeed;
  the failure message must make the cause obvious rather than appearing as a missing-class error.
- **Existing contributor workflow**: The previous Ant entry point is removed or clearly
  redirected so contributors are not left running a stale build that no longer reflects reality.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: The project MUST be buildable through a single declared build definition that
  resolves all open-source dependencies from a version-pinned manifest, replacing the practice of
  committing dependency jar files into the repository.
- **FR-002**: Every open-source dependency MUST be pinned to an explicit version. Dependencies
  that exist as published releases MUST be pinned to the exact version currently in use.
  Dependencies currently vendored as snapshots or unreleased builds with no matching public
  release MUST instead be pinned to the nearest released version available on a public
  repository, and each such substitution MUST be documented. General version upgrades remain out
  of scope.
- **FR-003**: The build MUST provide capabilities equivalent to the existing build's outputs:
  compile sources, run the test suite, produce the runnable jar, produce the distribution
  package, and generate API documentation and static-analysis output.
- **FR-004**: Proprietary middleware libraries that cannot be redistributed MUST NOT be committed
  to the repository and MUST be sourced from an externally configured location, with that
  location overridable without editing tracked build files.
- **FR-005**: When required proprietary libraries are missing, the build MUST fail with a clear
  message identifying the missing component and its expected location.
- **FR-006**: The build MUST be capable of completing without network access when its dependency
  cache is populated.
- **FR-007**: An automated validation pipeline MUST run on every push and every pull request,
  compiling the project and running the full test suite.
- **FR-008**: A failing validation pipeline MUST be able to act as a required status that blocks
  merging the pull request. The in-repo deliverable is the pipeline exposing clearly named
  required checks plus documentation of the branch-protection rule a maintainer enables in
  repository settings to enforce the green-only policy (the repository setting itself is applied
  by a maintainer with admin rights).
- **FR-009**: The validation result MUST be visible on the pull request so reviewers do not need
  to reproduce it locally.
- **FR-010**: An automated dependency-update mechanism MUST be configured to propose updates for
  both the project's build dependencies and the validation pipeline's own components.
- **FR-011**: Automatically generated dependency-update pull requests MUST be validated by the
  same pipeline as any other change.
- **FR-012**: The migration MUST NOT alter the application's runtime behaviour; artifacts built
  from a given source revision and dependency set MUST be functionally equivalent to those the
  previous build produced.
- **FR-013**: Project documentation describing how to build MUST be updated to reflect the new
  build definition, and the obsolete build entry point MUST be removed or clearly redirected.
- **FR-014**: The minimum supported Java version MUST be raised to Java 17 (LTS), stated in both
  the build definition and documentation, with the build compiling against it via managed Java
  toolchains.
- **FR-015**: The validation pipeline MUST obtain the proprietary TIBCO libraries from secured
  storage at build time so that the full project compiles and its tests run; these libraries MUST
  NOT be committed to the repository and MUST NOT be exposed in build logs or published artifacts.
  When the secured libraries are unavailable to the pipeline, the run MUST fail with a clear
  message rather than silently skipping coverage.

### Key Entities *(include if feature involves data)*

- **Dependency manifest**: The declarative record of every open-source dependency and its pinned
  version, plus the distinction between redistributable and externally sourced (proprietary)
  libraries.
- **Build definition**: The set of build tasks that compile, test, package, document, and analyse
  the project, replacing the previous task definitions.
- **Validation pipeline**: The automated process that runs on pushes and pull requests, reporting
  a required pass/fail status.
- **Dependency-update configuration**: The declarative settings that govern which ecosystems are
  watched for updates and how update proposals are raised.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: A contributor on a clean machine (with proprietary libraries available and a warm
  dependency cache) can produce a full build with a single command and no manual jar placement.
- **SC-002**: Every released dependency in the new manifest matches the version used by the prior
  build; the only permitted version differences are the documented snapshot/unreleased →
  nearest-release substitutions, and each such substitution is explicitly recorded.
- **SC-003**: 100% of pushes and pull requests trigger the validation pipeline, and a pull
  request with a failing test cannot be merged under the green-only policy.
- **SC-004**: The validation result for a pull request is available without any reviewer running
  the build locally.
- **SC-005**: Automated dependency-update proposals are raised for both build dependencies and
  pipeline components, and each proposal is automatically validated.
- **SC-006**: The runnable artifact produced by the new build launches and behaves the same as
  the artifact produced by the prior build for the same source revision (no observable regression
  attributable to the migration).
- **SC-007**: No dependency jar files remain tracked in the repository as the primary means of
  dependency resolution.

## Assumptions

- The project will adopt **Gradle** as the build system, **GitHub Actions** as the validation
  pipeline, and **Dependabot** as the automated dependency-update mechanism. These tool choices
  were decided with the maintainer and are treated as fixed constraints for this feature.
- This is a **like-for-like** migration: released dependency versions are held at their current
  values, with the single exception of snapshot/unreleased vendored jars, which are mapped to the
  nearest released version (see Clarifications). General version upgrading is a separate, later
  feature.
- Resolved (see Clarifications): the pipeline is provided the licensed proprietary TIBCO libraries
  from secured storage, so it compiles and tests the **full** project rather than only the
  transport-independent subset.
- The minimum supported Java version is raised to **Java 17 (LTS)**, built via managed Java
  toolchains. Confirming that the legacy dependencies behave correctly under Java 17 is a
  migration risk to be assessed during planning and implementation (it intersects with the
  no-behaviour-change goal).
- The repository is hosted on GitHub (implied by the choice of GitHub Actions and Dependabot) and
  branch protection / required-status-check configuration is available to enforce the green-only
  merge policy.
- Snapshot/unreleased dependencies currently vendored (where no released coordinate exists) are
  mapped to the nearest released version (see Clarifications); enumerating exactly which jars are
  affected and selecting each nearest release is a planning task.

## Out of Scope

- Upgrading any dependency to a newer version (separate feature), except the documented
  snapshot/unreleased → nearest-release substitutions needed to resolve jars that have no public
  release coordinate.
- Refactoring the code toward a transport-agnostic core (separate feature).
- Adding TIBCO EMS or NATS transports (separate features).
- Any change to application runtime behaviour or user-facing functionality.
