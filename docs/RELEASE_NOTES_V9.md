# Aura v9 — Release Notes

Date: 2026-12-12. Status: source complete in this tree; cloud build (GitHub
Actions) and on-device test are handled by the coordinator and are PENDING
at the time of writing. Nothing below claims a passed build or device test
until CI and Gyan's phone confirm it.

## What exists in source (5.0 – 9.0)

Earlier Aura (voice assistant, screen control, Edge Light, Remote SMS +
Telegram commands, liquid-glass UI) is unchanged by this work.

- **Intelligence / Ecosystem layers** (`intelligence/`, `ecosystem/`):
  predictive suggestions, personal context, routines; command center,
  agent network, workflow builder, knowledge hub, model manager,
  security and research screens.
- **5.0–6.0 era packages** (`ambient/`, `sync/`, `core6/`, `workspace6/`):
  ambient context/scenes/presence; encrypted sync bundles + task
  continuity; central intelligence core, plan builder, specialist
  registry, task execution + verification engines; creative/knowledge/
  memory/model-router/project workspace logic.
- **7.0 era package** (`marketplace/`): agent catalog, automation
  routines, integration hub, workflow templates + screens.
- **8.0 era package** (`universe/`): collaboration, creation studio,
  digital twin, knowledge, modality, project management, reasoning,
  security, simulation models + store.
- **9.0 — Adaptive Intelligence** (`adaptive/`, new in this release):
  - Adaptive Intelligence Engine: patterns from task outcomes/feedback
    (repeated errors, successful workflows, inefficient patterns, better
    tool/agent selection, negative-feedback clusters). Pipeline:
    Execution → Verification → Feedback → Pattern → Improvement Proposal
    → User Approval → Updated Config. **No config change without explicit
    user approval** — enforced in code and unit tests.
  - Controlled Self-Improvement Workspace: performance analysis,
    recurring bugs, inefficient workflows, agent performance,
    architecture recommendations, optimization plans, before/after
    comparison, config version history + rollback. Proposed code changes
    are **proposal/patch TEXT only**. AURA never silently rewrites its own
    production source code.
  - Autonomous Operations Manager model: long-running tasks,
    dependencies, priority, checkpoints, pause/resume, restart recovery,
    retry limits, failure detection, completion verification. Unverified
    work is never reported complete.
  - Memory & Experience helpers: Experience/Project/Workflow/Preference/
    Knowledge categories, relevance retrieval, summaries, duplicate
    detection, correction with version history, deletion, import/export.
    Credentials/secrets are refused, never stored.
  - Multi-Agent 9.0 registry: 14 specialists (Orchestrator, Strategic
    Planning, Adaptive Reasoning, Research, Software Development, QA,
    Automation, Creative, Project Management, Knowledge,
    Security/Privacy, Performance, Verification, Workflow Optimization),
    dynamic selection, structured handoffs, conflict resolution, agent
    performance analysis, workload limits. Agents cannot grant themselves
    permission — scope is checked against user-granted actions.
  - Predictive Project Intelligence: progress/delay/dependency/resource/
    missing-info/bottleneck analysis, alternative plans, next actions.
    Estimates carry assumptions + uncertainty; never a guarantee.
  - Software Development Intelligence helpers: architecture/code-quality/
    dependency analysis model, build-failure diagnosis by log pattern,
    test scaffold text, security checklist, documentation generation,
    version comparison, safe patch proposals. No build success is claimed
    without a real compile.
  - Quality Intelligence: build health, crash/API/provider/agent/workflow/
    memory/DB/permission signals, issue detection with severity, suggested
    fixes, test recommendations, resolution history, quality reports.
    Diagnostic text is redacted (no private data, no credentials).
  - Model Intelligence helpers: cost estimates where pricing is known
    (unknown = **NOT CONFIGURED**, never invented), latency tracking
    (average/p95), task-specific routing. Keys are never exposed.
  - Claim labelling everywhere: verified facts, user preferences,
    assumptions and AI conclusions are kept separate.

## NOT CONFIGURED (needs Gyan's accounts/keys — not faked)

- Firebase / Google login (placeholder config; login stalls without a
  real Firebase project).
- ElevenLabs voice key (user enters it in Settings; never in chat).
- Any paid model/provider API keys and their pricing (cost shows
  NOT CONFIGURED until configured).
- Telegram bot token/chat id for Remote SMS (entered in-app only).
- Play Store signing/release (debug-signed builds only so far).

## Pending verification

- GitHub Actions compile + unit tests for the full v9 tree (coordinator).
- On-device test by Gyan (install, permission flow, voice, screens).
- Adaptive 9.0 is a pure-logic package with a hub (`AdaptiveHub9`) ready
  for UI wiring; it does not yet have its own screen.

## AURA 10.0 — Universal layer (added 2026-12-12, same v9 build line)

New self-contained package `universal/` (pure logic + unit tests, no new
screen yet, existing features untouched):

- **Universal Intelligence Core**: intent → capability → agent/model
  selection → dependency-aware execution plan → monitoring → error
  detection → verification; module registry new layers register into;
  multi-workflow coordination with capability-conflict surfacing; honest
  capability coverage (available / needs your key / NOT CONFIGURED /
  refused / missing).
- **Agent Network (18 agents)**: Master Intelligence, Strategic
  Planning, Research, Automation, Software Development, Coding, Testing,
  Creative Studio, Document Intelligence, Knowledge, Project Management,
  Communication, Data Intelligence, Security, Verification, Workflow
  Optimization, Device Intelligence, Performance — extensible registry,
  dynamic selection, structured delegation (scope can only narrow),
  conflict detection, verified-only performance tracking. No agent holds
  a consequential permission (send/publish/delete/purchase/account) in
  standing scope, and no agent can grant itself permission.
- **Universal Task Execution pipeline**: big requests go requirements →
  missing-info questions → spec → architecture → generate files →
  integrate where supported → build/test → error analysis → fix
  proposals → verification → deliverable, with
  checkpoints/pause/resume/cancel/retry/recovery/history. Build/test on
  the phone is honestly labelled "build needs computer/GitHub" — never
  faked as compiled.
- **Software Factory**: IDEA → REQUIREMENTS → ARCHITECTURE → DESIGN →
  CODE → BUILD → TEST → DEBUG → VERIFY → EXPORT for Android / website /
  web / HTML / utility / automation / documentation projects, with file
  management model, version history, rollback and export records.
- **Universal Workspace index**: one local keyword search index over
  projects/tasks/agents/workflows/knowledge/documents/research/
  software/creative/simulations/devices/activity, timelines,
  cross-project references, continuity/resume state.
- **Simulation + Digital Twin**: current vs planned, resources/
  dependencies/risks/alternatives, historical comparison; projections
  are labelled estimates with assumptions, never guarantees.
- **Adaptive 10.0 helpers**: measurable, reviewable, reversible
  improvement proposals behind a user-approval gate; no silent
  code/settings change.
- **Security & Governance**: central permission registry, agent scopes,
  audit history, confirmation policy (send/publish/delete/purchase/
  account change), minimum-permissions report.

### NOT CONFIGURED in 10.0 (honest, not faked)

- Cloud sync (no backend/account), video/audio generation (no
  configured provider), on-phone Android compile/test (needs
  computer/GitHub), smart-home control (no hub/account).
- Background notification / WhatsApp reading: **refused by policy**, not
  built, and the governance gate denies it even with confirmation.
- `universal/` has no dedicated screen/store yet; wiring into UI and
  the existing layer stores is coordinator follow-up work.
- Device test of the v9 build including 10.0 remains PENDING.

## AURA 11.0 — Collective Intelligence (collective package)

New self-contained pure-logic package `com.aura.aura_ui.collective`.
No existing feature removed or changed; no Android/network dependency.

- **Collective Intelligence Network**: Master Controller + 12 specialist
  agent roles (Strategic Reasoning, Planning, Research, Development,
  Creative, Data, Knowledge, Automation, Security, QA, Verification,
  Optimization), collaborative planning with parallel execution groups,
  structured exchange log, independent verification (self-verification
  refused), conflicting-result detection, agent performance evaluation,
  task reassignment, resource-aware scheduling, and a controller guard
  that prevents duplicate/conflicting live actions.
- **Long-Horizon Execution**: objective → milestones → tasks, dependencies,
  checkpoints, resume after interruption, blocked/missing-resource
  detection, alternative plans, milestone verification, pause/cancel/
  inspect. Background continuity is explicitly NOT guaranteed on Android
  (labelled in code and status text).
- **AI Research Lab**: QUESTION → PLAN → SOURCES → EVIDENCE → FINDINGS →
  VERIFICATION → REPORT state machine with fail-closed gates, source
  credibility scoring, evidence comparison, hypothesis model, and citation
  management that only cites real retrieved sources (never fabricated).
  Claims labelled verified/unverified/hypothesis/AI suggestion/missing
  evidence. See `docs/RESEARCH_LAB.md`.
- **Controlled Self-Evolution**: ANALYSIS → ISSUE → PROPOSAL → REVIEW →
  USER APPROVAL → TEST → REGRESSION → CONTROLLED RELEASE pipeline.
  Proposals are reviewable diff text with before/after comparison; the
  user-approval gate is absolute; security-disabling proposals are blocked;
  no auto-apply path exists; version history + rollback included.
- **Universal Intelligence Memory helpers**: 8 categories, consolidation,
  relationship mapping, source attribution, version history, and a guard
  that refuses to store credentials.
- **Reasoning & Decision Support**: decision records (evidence, assumptions,
  risks, alternatives, confidence/uncertainty, approval), scenario
  comparison, outcome verification; predictions labelled "not a fact".
- **Model Orchestration helpers**: quality-aware routing over configured
  models, spending limits (fail closed), latency/cost estimates shown as
  NOT CONFIGURED when unknown, user preferences; API keys never exposed.
- **Knowledge Graph 11 helpers**: typed relationships, user-confirmed vs
  AI-inferred kept separate, keyword-based topic clustering (honestly
  labelled), timeline analysis.
- Docs: `docs/RESEARCH_LAB.md`, `docs/AGENT_ARCHITECTURE.md`.
- Unit tests: `CollectiveLogicTest` (pure logic). Compile/CI by coordinator;
  on-device verdict pending.
