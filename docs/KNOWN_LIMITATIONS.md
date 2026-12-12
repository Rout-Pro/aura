# Aura v9 — Known Limitations

Date: 2026-12-12. Written honestly; if it is listed here, it does not
work yet or is deliberately not built.

## Hard limits (by design, will not be removed)

- AURA **never silently rewrites its own production source code**. Code
  changes exist only as reviewable proposal/patch text; a human/coordinator
  reviews, builds and ships any change.
- **No configuration change without explicit user approval.** Improvement
  proposals wait for approval; pending/rejected proposals change nothing.
- Agents **cannot grant themselves permission**. Actions outside the
  user-granted scope are refused.
- Credentials/secrets (passwords, PINs, OTPs, API keys, tokens) are never
  stored in memory features and never shown in logs/reports; diagnostic
  text is redacted.
- Unverified work is never reported as complete; estimates always carry
  assumptions + uncertainty and are not guarantees.
- Phone unlock password/PIN is never stored or auto-entered.
- WhatsApp/background notification reading is not built.

## NOT CONFIGURED (needs Gyan's accounts/keys)

- Firebase / Google login — placeholder config; login stalls until a real
  Firebase project is connected.
- ElevenLabs voice — needs Gyan's own key entered in Settings.
- Paid model/provider APIs and pricing — cost/routing show
  NOT CONFIGURED until configured; no prices are invented.
- Telegram Remote SMS — needs bot token + chat id entered in-app.
- Play Store release signing — builds are debug-signed.

## Not yet done / pending

- v9 cloud build (GitHub Actions) and full unit-test run: pending with
  the coordinator. Local Gradle cannot run in the build environment.
- On-device test of v9 by Gyan: pending. Earlier builds had permission-
  flow lag; the fix must be judged on his phone, not by CI alone.
- Adaptive 9.0 (`adaptive/`) is pure logic + `AdaptiveHub9`; it has no
  dedicated screen yet and is not wired into navigation.
- Adaptive/memory/operations state in the 9.0 package is in-memory model
  logic; persistence wiring (Room/DataStore) is future work — do not
  assume it survives process death until that lands.
- Pattern/prediction quality depends on recorded outcomes; with little
  history, estimates say so (high uncertainty) instead of pretending.
- Build-failure diagnosis is pattern matching on logs; unknown failures
  are reported as "cause NOT determined", not guessed.

## AURA 10.0 limitations (added 2026-12-12)

- `universal/` is a pure-logic model layer: no screen, no persistence
  store, and no live wiring into the agent loop yet. State (plans,
  delegations, audit, workspace index) is in-memory until the
  coordinator wires UI + storage; do not assume it survives process
  death.
- **The phone cannot compile or test Android apps.** Universal Task
  Pipeline BUILD/TEST stages and Software Factory BUILD/TEST for Android
  projects are labelled NOT CONFIGURED on phone / "build needs
  computer/GitHub" and can only be marked done with a real external
  result (e.g. a GitHub Actions run). Source/HTML/documentation export
  models exist; actual file IO/export is the caller's job.
- Universal Workspace search is a **local keyword index**, not semantic
  or cloud search. It only finds items callers feed into it.
- Simulation/Digital Twin projections are labelled estimates from
  caller/AI inputs; there is no simulation engine on the phone.
- NOT CONFIGURED: cloud sync, video/audio generation, smart-home
  control — no backend/account/provider configured; the governance
  registry labels them as such instead of pretending.
- Background notification / WhatsApp reading remains refused by policy;
  `Governance.check` denies it even if confirmed.
- Agent selection is deterministic scoring (capability + keywords +
  verified success rate), not a learned router; quality improves only
  as verified outcomes are recorded.
- On-device test of v9 + 10.0 is still PENDING; CI (GitHub Actions) is
  the first real compile/test of this package.

## AURA 11.0 — Collective Intelligence limitations

- The `collective` package is a pure-logic coordination/model layer. It does
  not call models, fetch the web, or run in the background by itself; real
  work goes through the user's configured providers and existing app routes.
  Without configured provider keys, model routing honestly reports
  NOT CONFIGURED and routes nothing.
- Specialist "agents" are roles coordinated by the Master Controller, not
  separate independently-running AI models.
- Long-horizon background continuity is NOT guaranteed: Android Doze,
  battery savers and OEM task killers may stop Aura at any time. Work
  resumes from the last checkpoint when the app runs again; interrupted
  mid-flight tasks are re-queued, not assumed complete.
- Research Lab credibility scores are heuristics, not truth guarantees.
  Citations exist only for real retrieved sources; without a working
  source-fetch route the workflow stops at the SOURCES gate.
- Self-Evolution never rewrites production code silently and has no
  auto-apply path. Every change needs review, explicit user approval,
  passing tests and regression checks before a controlled release.
- Universal Memory refuses credential-like text, but the guard is pattern
  based; users must still keep secrets in secure storage/Settings only.
- Decision-support rankings and confidence values are estimates labelled
  "prediction, not fact"; outcomes must be verified afterwards.
- Knowledge-graph topic clustering is keyword-based grouping, not semantic
  AI clustering. AI-inferred relationships stay marked as inferred (and
  below full confidence) until the user confirms them.
- Model quality/latency/cost estimates are NOT CONFIGURED unless supplied by
  a configured provider; unknown values are never invented.
- Compile + unit tests for this package run in CI (coordinator); on-device
  behaviour is not yet verified.
