# API Integrations

Last updated: 2026-12-12 (Integration Hub model added in AURA 7.0).

AURA is bring-your-own-key: cloud capabilities use the **user's own** API
keys/accounts through each provider's official route. Nothing bypasses a
third-party restriction, no key is hardcoded, and a provider without a key
is **NOT CONFIGURED** — labelled as such, never faked.

## Providers

LLM endpoints are catalogued in `agent/llm/LlmEndpointCatalog.kt`
(`BUILTINS`); the ecosystem provider layer is `ecosystem/EcosystemAi.kt`.

| Integration | Used for | Credential | Where it is stored |
|---|---|---|---|
| Gemini (`gemini`) | Chat, reasoning, vision, Live voice where enabled | User's Gemini API key | `ProviderKeyStore` |
| Groq (`groq`, default selection) | Fast text inference | User's Groq API key | `ProviderKeyStore` |
| OpenRouter (`openrouter`) | Many models, one key | User's OpenRouter key | `ProviderKeyStore` |
| OpenAI (`openai`) | Text, vision | User's OpenAI key | `ProviderKeyStore` |
| Anthropic (`anthropic`) | Claude text/vision | User's Anthropic key | `ProviderKeyStore` |
| Mistral, Qwen (DashScope), Cerebras, Z.ai (GLM), xAI (Grok), Together AI, Moonshot (Kimi), DeepSeek | Additional text endpoints in the catalog | User's key per endpoint | `ProviderKeyStore` |
| Custom endpoint (`custom:<slug>`) | Any OpenAI-compatible endpoint the user configures | URL + key the user supplies | `CustomEndpointStore` (`aura_custom_endpoints`) + `ProviderKeyStore` |
| Tavily | Web search with sources (research) | User's Tavily API key | `TavilyKeyStore` |
| ElevenLabs | Natural text-to-speech | User's ElevenLabs API key | `ElevenLabsSettings` |
| Piper (on-device) | Offline text-to-speech | None — downloaded voice models | `LocalVoiceModels` / `LocalVoices` (files) |
| Telegram Bot | Remote commands from the user's own chat | Bot token from a bot **the user created** in BotFather + chat id | SMS/Telegram settings (entered in-app only) |
| Remote SMS | Owner-number-only SMS commands | None — the user's own phone number | SMS settings |
| MCP servers | Tools from servers the user adds and approves | Per-server secrets | `McpServerStore` / `McpSecretStore` |
| Firebase | Optional sign-in / crash reporting / remote config | A real `google-services.json` | Build config (see NOT CONFIGURED below) |

## Key storage rules

- Keys live in `aura_secure_keys`: `EncryptedSharedPreferences`
  (AES-256 SIV keys / AES-256 GCM values, Android Keystore master key),
  shared by `ProviderKeyStore`, `TavilyKeyStore` and `McpSecretStore`
  under different key names.
- On a ROM with a broken keystore these stores fall back to private
  plaintext prefs **with a user-visible warning** (`isEncrypted` flag) —
  failing closed here would make the app unusable, but the fallback is
  never silent.
- Keys are never logged, never put in a prompt, never shown in the
  marketplace/integration UI, and are sent only to their own provider.
- Keys are entered in-app (Settings / provider screens) — never in chat,
  never in screenshots. The user creates their own keys and bot tokens;
  AURA never asks for passwords or OTPs and never logs in as the user.
- Upgrading keeps saved keys: endpoint ids for the five original providers
  reproduce the pre-existing preference names exactly, so no key migration
  is needed.

## Integration Hub (AURA 7.0)

`marketplace/IntegrationHub.kt` gives every integration one honest status.
The catalog there lists the integrations above with their capabilities,
permissions, and where their configuration lives (`configRef`); the
marketplace store keeps only status/history, never secrets.

Status state machine (`IntegrationStatus`, exact names):

```
NotConfigured ──save key/settings──▶ Configured ──▶ Untested
Untested / Configured ──connection test passes──▶ Working
Untested / Configured / Working ──connection test fails──▶ Error
Working / Error ──configuration changed──▶ Untested   (must re-test)
any ──disconnect──▶ Disconnected ──save again──▶ Configured
any ──configuration removed──▶ NotConfigured
```

Rules:

- **Working requires evidence**: only `recordTest(success = true)` can
  produce it. Saving a key produces `Configured`/`Untested`, never
  `Working`.
- Each state records last successful connection time, the last test
  result (time, success, human-readable detail — never a key), and the
  last error.
- `sanitise()` runs on load/import: a state claiming `Working` without a
  successful recorded test is downgraded to `Untested`.
- Disconnect stops use and keeps history; it does not silently delete
  configuration. Removing configuration returns to `NotConfigured`.
- Wiring: `MarketplaceScreen.onTestIntegration` must run a **real** test
  (e.g. `EcosystemAi.testProvider`, which already performs real provider
  checks) and report the outcome. Until that callback is wired, the
  marketplace UI offers no test button and nothing can be marked Working
  from that screen.

## NOT CONFIGURED list (honest current state)

These are not working until the user supplies the missing piece; the app
labels them NOT CONFIGURED rather than pretending:

- **Every cloud AI provider** until the user saves their own key for it
  (Gemini/Groq/OpenRouter/OpenAI/Anthropic/others, custom endpoint).
- **Tavily web search** until the user saves a Tavily key. Research
  answers without it must say search is not configured.
- **ElevenLabs voice** until the user saves a key **with Text-to-Speech
  and Voices permissions**; Piper is the offline fallback once a voice
  model is downloaded, and the phone's built-in TTS is last resort only.
- **Firebase / Google sign-in**: the bundled `google-services.json` is a
  placeholder, so Google login cannot complete. A real Firebase project
  config is required; until then sign-in is NOT CONFIGURED (the app offers
  "skip for now" paths instead of stalling).
- **Telegram remote commands** until the user creates their own bot,
  enters the (revoked-and-reissued, if ever exposed) token and chat id in
  Settings, and enables the toggle.
- **MCP servers** until the user adds and approves a server.
- **Marketplace connection tests / routine runs** from the marketplace
  screen until the coordinator wires `onTestIntegration` /
  `onRunRoutine` to the real engines (see `ARCHITECTURE.md`).
- **Smart-home hardware control**: not integrated; environment scenes act
  only through existing safe phone actions.

## AURA 10.0 additions (2026-12-12)

The `universal/` layer adds **no new provider integration and stores no
keys**. It models availability honestly so the UI can label state:

- `Availability.AVAILABLE` — implemented and usable on-device.
- `Availability.NEEDS_USER_KEY` — implemented, needs the user's own key
  (e.g. file/code generation stages, creative generation).
- `Availability.NOT_CONFIGURED` — model/plan only, no real backend yet:
  **cloud sync** (no account/backend), **smart-home control** (no hub),
  **video/audio generation** (no configured provider), **on-phone
  compile/test** (Android builds need a computer/GitHub Actions).
- `Availability.REFUSED_BY_POLICY` — deliberately not built:
  background notification / WhatsApp reading. It exists in the
  `PermissionRegistry` only so the refusal is explicit and audited.

`Governance.check` is the single gate: policy refusal and NOT CONFIGURED
beat scope; consequential permissions (`message.send`,
`content.publish`, `data.delete`, `purchase.make`, `account.change`)
always need fresh user confirmation for that one action and can never
become an agent's standing scope. Audit entries carry labels only —
never key/token values.
