# AURA Architecture

Last updated: 2026-12-12 (AURA 7.0 marketplace layer added).
This document describes what is actually in the source tree. Where a
capability depends on a provider key or account the user has not supplied,
it is labelled **NOT CONFIGURED** — the app never fakes a result.

## App shape

- Single Android app module (`:app`) plus an on-device MCP server module
  (`:mcp-server`).
- Package `com.aura.aura_ui`, applicationId `com.aura.aura_ui.feature`,
  minSdk 26, targetSdk/compileSdk 36, Kotlin + Jetpack Compose, Hilt.
- Release builds currently ship with R8 minification **off**
  (`isMinifyEnabled = false` in `app/build.gradle.kts`) after a minified
  build crashed on a real device; keep rules stay in place for later.
- One activity (`MainActivity`) hosting `AuraAppShell`: four tabs
  (Home · Agent · Activity · Settings). Agent-behaviour screens live under
  Agent, app-behaviour screens under Settings. New layers add destinations
  inside the Agent section; they do not add bottom tabs.

## Layers, in the order they were added

Version labels below are the ones written in the code headers. The current
build line is "AURA v9"; the feature layers inside it carry their own
spec numbers (3.0 / 4.0 / 5.0–6.0 / 7.0).

| Layer | Package(s) | What it owns |
|---|---|---|
| Core agent | `agent/`, `accessibility/`, `executor/`, `automation/` | On-device agent loop (Koog), LLM routing, screen reading and verified taps/typing, deterministic phone commands, memory, run ledger. |
| Voice & overlay | `voice/`, `audio/`, `overlay/`, `presentation/` | Wake word (sherpa-onnx), STT/TTS, Edge Light, liquid-glass UI components and screens. |
| Remote control | `sms/`, `remote/`, `sync/` | Owner-number Remote SMS commands, Telegram bot commands, device registry/gate. |
| MCP | `mcp/`, `:mcp-server` | On-device MCP server, MCP client bridge, provider key stores. |
| AURA 3.0 Intelligence | `intelligence/` | Predictive suggestions, proactive policy, smart routines (`RoutineScheduler`, AlarmManager), personal context, session context. Own store `aura_intelligence_data`. |
| AURA 4.0 Ecosystem | `ecosystem/` | Command Center, Agent Network (10 specialist roles), Workspace projects/tasks/notes, Knowledge Hub, Creator Studio, Web Research, Model Manager, Workflow Builder + `WorkflowEngine`, Device Intelligence, Security. Own store `aura_ecosystem_data`. |
| AURA 5.0/6.0 (v9 build) | `core6/`, `workspace6/`, `ambient/` | Central Intelligence Core (plans, specialist registry, verification), Workspace 6.0 (project intelligence, Memory 6.0, model router), Ambient/Universal Context (evidence-labelled retrieval, presence, scenes). Own stores `aura_core6_data`, `aura_workspace6_data`, `aura_ambient_data`. These sit **on top of** the ecosystem/intelligence engines; they do not replace them. |
| AURA 7.0 Marketplace | `marketplace/` | Internal Agent Marketplace (catalog, enable/disable, permission scopes, activity log, profile-only custom agents), Integration Hub status model, workflow templates with JSON export/import, advanced automation routines catalog. Own store `aura_marketplace_data`. |

Supporting packages: `data/` (Room database, preferences, repositories),
`di/` (Hilt module), `domain/`, `network/`, `notifications/`, `receivers/`,
`services/` (foreground service, tile), `contacts/`, `ime/`, `compat/`,
`telemetry/`, `eval/` (debug-only eval cockpit), `ui/` (theme),
`uistream/`, `utils/`.

## Data flow

```
User (voice / text / remote command)
  → presentation (Compose screens, overlay) or sms/Telegram receivers
  → agent loop (AuraAgent) / ecosystem engines / intelligence coordinator
  → provider layer (LlmEndpointCatalog + ProviderKeyStore keys)
      or on-device engines (accessibility actions, Piper, routines)
  → verification before anything is reported as done
  → result back to UI / voice reply / notification
  → persisted to the owning layer's encrypted store + audit/activity log
```

Rules that hold across layers:

- **Additive layers, own stores.** Each layer persists to its own encrypted
  JSON store and never writes another layer's data, so adding a layer
  needs no migration and cannot destroy existing user data
  (see `DATABASE_MIGRATIONS.md`).
- **Honest provider state.** A capability that needs an unconfigured
  provider is labelled NOT CONFIGURED. Integration status "Working"
  requires a recorded successful connection test
  (see `API_INTEGRATIONS.md`).
- **Confirmation before consequential actions.** Sending, posting,
  deleting, paying, and running a consequential workflow step always wait
  for the user's explicit confirmation. Message features draft for review;
  they do not auto-send.
- **Imported/web content is untrusted data.** Documents and web results can
  be searched and quoted; they can never authorise an action.
- **No external code.** The marketplace is an internal catalog. Custom
  agents are user-defined profiles (name, role, prompt, category, scopes)
  with no code field; no third-party extension code is installed or run.

## Marketplace layer (7.0) in detail

`marketplace/` is self-contained: pure-logic files have no Android
dependencies and are unit-tested (`MarketplaceLogicTest`).

| File | Responsibility |
|---|---|
| `MarketplaceModels.kt` | Categories, permission scopes, agent/profile/activity models, stated limits. |
| `AgentCatalog.kt` | Built-in agents (all 11 categories), enable/disable, scope validation, custom-agent validation, activity log logic. |
| `IntegrationHub.kt` | Integration catalog + status state machine (`NotConfigured/Configured/Untested/Working/Error/Disconnected`). |
| `WorkflowTemplates.kt` | Templates, variables, conditional branches, approval steps, JSON export/import with validation, conversion to the ecosystem `EcoWorkflow` model. |
| `AutomationRoutines.kt` | Routine catalog, trigger support, pause/resume/cancel, verification/confirmation flags, run logs. |
| `MarketplaceStore.kt` | Encrypted persistence + `StateFlow`s, following the `EcosystemStore` pattern. |
| `MarketplaceScreens.kt` | Hub UI (Agents · Integrations · Templates · Routines · Activity). |

Built-in marketplace agents name the existing engine that does their work
(`engineRef`, e.g. Agent Network roles, WorkflowEngine, Knowledge Hub).
The marketplace does not duplicate those engines; workflow templates
convert into `EcoWorkflow` so the existing `WorkflowEngine` runs them.

### Wiring points (for the build coordinator)

- Navigation: add one destination for `MarketplaceScreen(onBack = …)` in
  `AuraAppShell` (Agent section) and an entry row, e.g. from the ecosystem
  Command Center. No new bottom tab.
- `MarketplaceScreen.onTestIntegration`: wire to a real connection test
  (e.g. `EcosystemAi.testProvider`) and report `(success, detail)`; until
  wired, the UI offers no test button and statuses stay Untested.
- `MarketplaceScreen.onRunRoutine`: wire routine runs to the existing
  engines/scheduler; until wired, routines can be configured, paused and
  resumed but not started from the marketplace screen, and the UI says so.

## AURA 10.0 — Universal layer (`universal/`, added 2026-12-12)

Self-contained pure-logic package (no Android imports, no dependency on
the 5.0–9.0 packages; those modules can *register* here instead of being
imported). It is the coordination vocabulary above the earlier layers:

| File | Responsibility |
|---|---|
| `UniversalCore.kt` | Universal Intelligence Core: intent → capability → agent/model selection → execution plan (dependencies, cycle/dangling checks) → monitoring events → error detection → verification. `ModuleRegistry` for new modules to register into, honest `CapabilityCoverage` (available / needs key / NOT CONFIGURED / refused / missing), `WorkflowCoordinator` for multiple simultaneous workflows + capability-conflict surfacing. |
| `AgentNetwork.kt` | Agent Network registry: the 18 agents (Master Intelligence, Strategic Planning, Research, Automation, Software Development, Coding, Testing, Creative Studio, Document Intelligence, Knowledge, Project Management, Communication, Data Intelligence, Security, Verification, Workflow Optimization, Device Intelligence, Performance). Extensible registration, dynamic selection (capability + keywords + verified success rate), structured delegation that can only narrow permission scope, conflict detection, performance tracking. |
| `UniversalTaskPipeline.kt` | Universal Task Execution for big requests ("create a complete Android app from my idea"): requirements → missing-info questions → spec → architecture → generate files → integrate where supported → build/test → error analysis → fix proposals → verification → deliverable. Checkpoints, pause/resume/cancel/retry/recovery, append-only history. BUILD/TEST are labelled "build needs computer/GitHub" and blocked honestly on the phone. |
| `SoftwareFactory.kt` | Software Factory: IDEA → REQUIREMENTS → ARCHITECTURE → DESIGN → CODE → BUILD → TEST → DEBUG → VERIFY → EXPORT, per-stage honest status (Android BUILD/TEST = NOT CONFIGURED on phone until a real external result is recorded), project types (Android/website/web/HTML/utility/automation/documentation), file list, version history, rollback (pointer only, versions kept), export records. |
| `UniversalWorkspace.kt` | Universal Workspace index: one local **keyword** index (honestly not semantic/cloud search) over projects/tasks/agents/workflows/knowledge/documents/research/software/creative/simulations/devices/activity, with timelines, cross-project references and continuity (resume) state. |
| `SimulationTwin.kt` | Simulation + Digital Twin unified model: current snapshot vs planned alternatives, resources/dependencies/risks, historical comparison. Every projection is an `Estimate` with mandatory assumptions + uncertainty. |
| `Adaptive10.kt` | Improvement proposals that are measurable, reviewable and reversible behind an approval gate. No silent code/settings change path exists in the API. |
| `Governance.kt` | Security & Governance: central `PermissionRegistry`, per-agent scopes, append-only audit (labels only, never secrets), confirmation policy for send/publish/delete/purchase/account-change, minimum-permissions report. Agents can never grant themselves permission; consequential permissions can never become standing scope. |

Wiring note for the coordinator: `universal/` has no screen or store yet.
UI wiring should feed `UniversalWorkspaceIndex` from the existing layer
stores, register existing layers in `ModuleRegistry` as `DeclaredModule`s,
and route consequential actions through `Governance.check`. Until wired,
it changes no existing behaviour.
