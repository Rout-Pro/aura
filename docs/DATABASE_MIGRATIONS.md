# Database & Migrations

Last updated: 2026-12-12 (AURA 7.0 marketplace store added).

AURA keeps user data in two kinds of storage:

1. **One Room database** (`aura_database`) for contacts and STT learning.
2. **Per-layer encrypted JSON stores** (`EncryptedJsonStore` over
   `EncryptedSharedPreferences`, AES-256 at rest with an Android Keystore
   master key) for everything else. Each feature layer owns its store and
   never writes another layer's data — that is the migration-safety
   strategy: adding a layer adds a new store, it does not reshape old data.

## Room database

`data/database/AuraDatabase.kt`, built in `di/AppModule.kt`
(`Room.databaseBuilder(..., "aura_database")`).

| Table | Contents |
|---|---|
| `aura_contacts` | Synced device contacts with phonetic keys + STT aliases. |
| `stt_corrections` | Correction-count ledger driving the STT learning loop. |

- Current schema **version 1**, `exportSchema = false`.
- There is **no destructive-migration fallback** configured. If the schema
  ever changes, the version must be bumped and a real
  `androidx.room.migration.Migration` added, as the class KDoc states.
  Until then, do not change these entities.
- `audioDao()` is declared on the database class; audio data itself is
  handled outside these two tables.

## Encrypted JSON stores

`agent/memory/EncryptedJsonStore.kt`: key → `List<T>` JSON
(kotlinx.serialization, `ignoreUnknownKeys = true`, `encodeDefaults =
true`), so **adding a field with a default value is backward compatible**;
removing/renaming a field needs care because old JSON simply ignores
unknown keys and missing fields fall back to defaults only when defaults
exist. Reads are fail-soft: corrupt or absent JSON reads as an empty list
rather than crashing.

Encryption behaviour (B2/M8, "encrypt-or-warn"):

- `isEncrypted` reports whether the Keystore cipher is actually active.
  On a ROM with a broken keystore the store falls back to private
  plaintext prefs and the UI must warn — never silent.
- Stores holding user-derived PII opt into `failClosedWhenUnencrypted`:
  writes are **refused** rather than persisted in plaintext.

| Store | Owner | Fail-closed | Contents |
|---|---|---|---|
| `aura_memory` | `agent/memory` | yes | User memories. |
| `aura_learnings` | `agent/memory` | yes | Learned corrections/preferences. |
| `aura_run_ledger` | `agent/ledger` | no (durability-critical) | Agent run ledger across process death. |
| `aura_custom_endpoints` | `mcp/bridge` | — | User-defined LLM endpoints (no keys in prompts/logs). |
| `aura_secure_keys` | `mcp/bridge`, `agent/mcpbridge` | no (warns instead) | Provider API keys (per endpoint id), Tavily/Exa keys, MCP secrets. See `API_INTEGRATIONS.md`. |
| `aura_intelligence_data` | `intelligence/` | yes | Routines, outcomes, project memory, suggestions feedback. |
| `aura_ecosystem_data` | `ecosystem/` | no | Projects, tasks, notes, research, creative, documents, workflows, runs, graph links, audit. |
| `aura_core6_data` | `core6/` | — | Central Intelligence Core state. |
| `aura_workspace6_data` | `workspace6/` | — | Workspace 6.0 / Memory 6.0 entries. |
| `aura_ambient_data` | `ambient/` | — | Ambient context/identity/scene state. |
| `aura_marketplace_data` | `marketplace/` | no (UI warns) | Agent enable/scope state, custom agent profiles, activity log, integration states, routine states, imported workflow templates. |

Plain (unencrypted) preference files also exist for non-sensitive settings
(`aura_settings`, `aura_voice_settings`, `aura_onboarding_prefs`, etc.).
Secrets and user content do not belong in them.

## Marketplace store (`aura_marketplace_data`, new in 7.0)

Keys: `agent_states`, `custom_agents`, `activity`, `integrations`,
`routines`, `templates`. Caps: 50 custom agents, 300 activity entries,
60 templates, 100 log entries per routine — enforced in
`MarketplaceStore` / the pure-logic layer so the store stays small.

Safety properties:

- **No migration**: brand-new store; existing stores are untouched.
- **Lazy hydration**: read on first marketplace screen open, nothing at
  app start.
- **Status sanitising on load**: integration states pass through
  `IntegrationHub.sanitise`, so stored/imported data claiming `Working`
  without a recorded successful connection test is downgraded to
  `Untested`. Hand-editing the store cannot fabricate a working
  integration.
- **No secrets**: integration rows reference credentials by integration id
  only. Keys stay in `aura_secure_keys` / provider settings. Activity log
  entries record what changed, never keys, prompts, or message text.

## Migration safety rules for future changes

1. Prefer a **new store** (or new key) over reshaping an existing one.
2. When extending a stored model, add fields **with defaults**; never
   rename a serialized field without a compatibility plan.
3. Never add `fallbackToDestructiveMigration` to the Room database.
4. Keep caps on every list that grows with use.
5. Anything user-derived and sensitive goes in an encrypted store, and
   PII stores should be fail-closed.
6. A downgrade (older APK over newer data) must not crash: fail-soft
   reads + `ignoreUnknownKeys` provide this for JSON stores; Room version
   bumps do not downgrade, which is another reason to change Room rarely.
