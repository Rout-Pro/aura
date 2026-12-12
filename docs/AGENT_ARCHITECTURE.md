# Agent Architecture — Collective Intelligence (AURA 11.0)

Package: `com.aura.aura_ui.collective` (pure Kotlin logic, no Android APIs,
no network, no background execution). It is self-contained and does not
depend on the ambient/sync/core6/workspace6/marketplace/universe/adaptive/
universal packages. Existing features are untouched; coordinators wire this
package into UI surfaces.

## Master Controller + specialist agents (`CollectiveAgents.kt`)

12 roles: Strategic Reasoning, Planning, Research, Development, Creative,
Data, Knowledge, Automation, Security, QA, Verification, Optimization.
Agents are **roles** coordinated by the Master Controller — not separate
models. Model calls go through the user's configured providers.

- **Collaborative planning**: dependency validation, topological order,
  parallel execution groups (same dependency level), cycle detection.
- **Structured exchange**: typed messages (PLAN / FINDING / EVIDENCE /
  QUESTION / VERDICT / WARNING) logged per task.
- **Duplicate/conflicting action prevention**: a second live task with the
  same `actionKey` is refused by the controller guard, so the same real
  action never runs twice.
- **Independent verification**: the producing agent can never verify its own
  result; self-verification is refused, rejected results move to BLOCKED.
- **Conflicting-result detection**: same `actionKey`, different results →
  `ConflictReport`.
- **Performance evaluation**: per-agent completed/failed, verified
  approvals/rejections, average confidence, 0..1 score.
- **Task reassignment**: re-queue with reason, previous agent released.
- **Resource-aware scheduling**: assignment respects per-agent parallel
  capacity and a total resource budget; best-performing eligible agent wins.

## Long-Horizon Execution (`LongHorizon.kt`)

Objective → milestones → tasks with dependencies, checkpoints, resume after
interruption (mid-flight tasks re-queue; checkpointed work stays done),
blocked detection, missing-resource listing, milestone verification,
pause/cancel/inspect, and honest alternative-plan suggestions.

**Android limit (labelled in code and UI status):** background continuity is
NOT guaranteed — Doze, battery savers and OEM killers may stop Aura at any
time. Work resumes from the last checkpoint when the app runs again.

## Controlled Self-Evolution (`SelfEvolution.kt`)

`ANALYSIS → ISSUE → PROPOSAL → REVIEW → USER_APPROVAL → TEST → REGRESSION →
CONTROLLED_RELEASE → RELEASED`, plus REJECTED / ROLLED_BACK.

- Analysis models: code quality, repeated failure (real counts vs threshold),
  dependency, workflow findings.
- Patch proposals are reviewable diff text with before/after comparison.
- **Approval gate is absolute**: no user approval → no TEST stage.
- A proposal that disables a security control is blocked at REVIEW.
- There is deliberately no auto-apply path (`AUTO_APPLY_ALLOWED = false`).
- Version history keeps a rollback target for every release.

## Universal Intelligence Memory (`UniversalMemory.kt`)

Categories: Personal Preference, Project, Experience, Workflow, Research,
Knowledge, Development, Agent Performance. Consolidation (same category +
normalized title), bidirectional relationship mapping, source attribution on
every entry, and full version history. **Credentials are refused** by a
guard (password/key/token/private-key/card patterns) — secrets belong in
secure storage/Settings, never in memory.

## Reasoning & Decision Support (`DecisionSupport.kt`)

Decision records keep proposed decision, evidence, assumptions, risks,
alternatives, confidence/uncertainty and user approval together. Risky
decisions need explicit approval; evidence-free decisions are not actionable.
Scenario comparison ranks by upside − risk. Outcome verification records what
actually happened. Every prediction is labelled "prediction, not fact".

## Model Orchestration (`ModelOrchestration.kt`)

Quality-aware routing over **configured** models only, with user preferences
(quality vs latency, max latency, allowed providers) and daily/monthly
spending limits that fail closed. Unknown quality/latency/cost is reported
as `NOT CONFIGURED`, never invented. There is no API-key field in routing —
keys are never exposed.

## Knowledge Graph 11 (`KnowledgeGraph11.kt`)

Relationship types (related/part-of/depends-on/caused-by/mentioned-with/
same-project/contradicts/supports). User-confirmed edges (confidence 1.0)
are kept strictly separate from AI-inferred edges (confidence capped < 1.0)
until the user confirms them. Topic clustering is keyword-based and labelled
as such. Timeline analysis buckets nodes by day.

## Facade (`CollectiveFacade.kt`)

`Collective11.statusLines()` / `notConfiguredLines()` give honest status text
for Settings/About surfaces, including what stays NOT CONFIGURED until the
user provides provider keys.

## Tests

`app/src/test/java/com/aura/aura_ui/collective/CollectiveLogicTest.kt`
(JUnit4, pure logic): duplicate-action prevention, conflict detection,
independent verification, parallel groups, resource budget, long-horizon
blocked/resume/milestone, credibility scoring, research gates + citation
honesty, evolution approval gate + security block + rollback, credential
refusal, memory consolidation, decision gate, routing/spending limits,
graph origin separation. Local Gradle does not run in this environment;
compile + tests run in CI via the coordinator.
