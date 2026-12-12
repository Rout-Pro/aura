# Aura v9 — Testing Report

Date: 2026-12-12.

## Honest status

- Local Gradle does NOT run in the build environment (Java loopback TCP is
  blocked), so no local compile or test run was performed for this work.
- Compilation and unit-test execution happen on GitHub Actions, run by the
  coordinator. **Until that CI run is green, nothing here is "passed".**
- On-device testing by Gyan is PENDING for v9.

## Unit tests added for AURA 9.0 (`adaptive/`)

File: `app/src/test/java/com/aura/aura_ui/adaptive/Adaptive9Test.kt`
(pure logic, JUnit, no Android dependencies). Coverage:

- Pattern detection: repeated errors → verified-fact pattern; unverified
  success never counts as complete or as a successful workflow; better
  tool/agent selection from verified rates.
- **Proposal approval gate**: pending and rejected proposals change
  nothing; approved proposal applies; rollback restores earlier config;
  pipeline stages cannot be skipped (no Pattern → Updated Config jump).
- Operations manager: completion only after verification passes;
  dependencies block; restart recovery pauses running tasks instead of
  assuming them done.
- Memory: credentials refused; duplicates detected; correction keeps
  version history; export/import round-trips.
- Multi-agent scope check: 14 specialists; handoff outside user-granted
  scope refused; in-scope handoff accepted; coding request routes to
  Software Development.
- Predictive project: progress math, estimate labelled AI conclusion with
  assumptions + uncertainty + "not a guarantee", missing-info and next
  actions surfaced.
- Quality redaction: secrets, emails, phone-like numbers and key shapes
  removed from diagnostic text; crash issue severity/fix/test advice.
- Model intelligence: unknown pricing = NOT CONFIGURED, no invented cost,
  no routing to unconfigured models.
- Dev helpers: build-log diagnosis matches known patterns and admits
  unknown causes; patch proposal is text-only with the
  no-silent-rewrite limit; version comparison ordering.

## What still needs testing

1. Full CI: compile (R8 OFF) + all unit tests across every package,
   including parallel workers' packages (ambient/sync/core6/workspace6/
   marketplace/universe) — integration conflicts can only surface there.
2. On-device: install over previous version, permission flow lag,
   voice start/stop, Edge Light colors, Remote SMS/Telegram commands,
   Bluetooth routing, 10+ minute stability.
3. UI wiring of `AdaptiveHub9` summary/proposals into a screen, then
   screenshot verdict against the approved preview style.

## Unit tests added for AURA 10.0 (`universal/`, 2026-12-12)

Files (pure logic, JUnit, no Android dependencies), under
`app/src/test/java/com/aura/aura_ui/universal/`:

- `UniversalCoreTest.kt` — module registry (duplicate-id rejection,
  providers, health), honest capability coverage
  (available/needs-key/NOT CONFIGURED/refused/missing), plan ready-steps
  respecting verified dependencies, unverified success never completing
  a plan, cycle rejection, multi-workflow capability conflicts.
- `AgentNetworkTest.kt` — exactly the 18 named agents, no consequential
  permission in any standing scope, dynamic selection by capability +
  keywords, NOT CONFIGURED agents never silently selected, delegation
  scope-narrowing (overreach conflict), self-delegation conflict,
  verified-only performance counting.
- `PipelineFactoryTest.kt` — big-request pipeline stage order +
  missing-info questions, BUILD/TEST honestly blocked on phone
  ("build needs computer/GitHub"), pause/resume/cancel/retry state
  machine, Software Factory Android build needing an external result,
  files/versions/rollback/export, HTML build on-device.
- `WorkspaceGovernanceTest.kt` — keyword search ranking + kind filter,
  cross-references/timeline/continuity, governance decisions
  (allowed / out-of-scope / self-grant refused / user grant /
  consequential one-off confirmation / policy refusal / NOT CONFIGURED /
  unknown), minimum-permissions report, improvement-proposal approval
  gate + rollback + honest small-sample measurement, simulation
  estimate assumptions + alternative ranking + historical comparison.

Status: written but **not yet run** — local Gradle cannot run in the
build environment; GitHub Actions CI by the coordinator is the first
real compile + test run, and on-device testing remains PENDING.
