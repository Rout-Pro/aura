# Iris v19 — MCP server + build/config audit (Team F)

Scope: `mcp-server/`, `app/.../aura_ui/mcp/`, `.github/workflows/`, Gradle
config, `app/build.gradle.kts`, proguard rules, MCP tests. No feature removed,
R8 stays OFF, no local Gradle run (Java TCP blocked on the dev VM), CI not
dispatched by this team.

## Fixes landed

### Pairing / transport security
- **PIN expiry** (`lan/PinGate.kt`): a pairing PIN now dies 10 minutes after
  issue (`PIN_TTL_MS`), not only on use/lockout/manual rotation. Expiry is
  lazy (next `pin` read or `tryPin`), notifies the UI via `onPinChanged`, and
  deliberately does **not** reset failures/lockout level — waiting must never
  buy fresh guesses. A just-expired code typed late is refused without
  spending a try.
- **Handshake deadline** (`bridge/WebRtcTransport.kt`): a pending peer that
  does not finish pairing/proof (including user approval) within 3 minutes is
  dropped; a late approval tap then does nothing. Previously a pending peer
  and an unanswered approval dialog lived until replaced.
- **Pre-approval frame cap**: control frames over 16 KiB are refused unread.
- **Peer metadata hygiene**: self-declared client/host/platform/version are
  length-capped and stripped of control characters before they reach the
  approval dialog, audit log, session log, or Logcat.
- **`tokenId` no longer leaks secret bytes**: it was `token.take(8)` — the
  first 8 characters of the bearer token, printed in UI and written to
  audit/session logs. Now `sha256(token)`-derived everywhere (trusted-clients
  store, transport, principal, audit). Display ids change once; matching is
  internal and consistent.
- **Fail-closed scope check** (`server/ScopedToolRegistration.kt`): a tool
  dispatch with no principal used to skip the scope check entirely and run
  with implicit full WRITE. Both production transports install a principal,
  so null now means lost identity and is refused + audited as
  `unauthenticated (no principal)`. Remote touch-pause (ControlLock) ordering
  unchanged: scope → SensitivePolicy → ControlLock → browser handoff →
  foreground gate → ActionGuard.
- **Disconnect stops work**: `WebRtcMcpTransport` cancels the session scope on
  disconnect, so an in-flight tool call stops driving the phone for a PC that
  is gone and the SDK session does not linger until the next client.
- **Controller lifecycle serialised** (`McpServerController`): start/stop/
  disconnect take a lock (concurrent starts could leak a transport fighting
  for the signaling port); teardown clears any stale approval request; the
  session scope is published before launch so a racing disconnect cancels the
  right one.
- **Signaling server robustness** (`lan/LanSignalingServer.kt`): restart
  after `stop()` recreates the worker pool (previously it bound, reported
  listening, and rejected every connection); a throwing peer check refuses
  that socket instead of killing the accept thread; duplicate
  `Content-Length`/`Transfer-Encoding` headers are 400.
- **Trusted-clients ledger**: re-approving a known token keeps the tool
  groups the user chose (it silently widened CORE-only back to
  CORE+ASSISTANT) and the first-approval time; persist failures and a corrupt
  ledger are surfaced via callback, and the corrupt blob is preserved under a
  side key instead of being overwritten by the next pairing.
- **Browser URL gate** (`tools/BrowserTools.kt`): strict URI parse — userinfo
  (`https://bank.example@evil.example`), whitespace/control characters, and
  hostless authorities are rejected. Note: non-ASCII (IDN) hosts now need
  punycode form.
- **Legacy WS router log redaction** (`mcp/MCPCommandRouter.kt`): typed text,
  contact name/number, full deep-link URIs, and raw dispatch payloads are no
  longer written to Logcat.
- **Tavily key store** mirrors ProviderKeyStore's self-heal (delete + retry
  encrypted) instead of falling back to plain prefs over the ciphertext file.
- **Audit ring buffer**: capacity clamped ≥ 1 (was a modulo-by-zero crash),
  entry fields size-capped, analytics call contained so it cannot break the
  approve/deny path.
- **`find_files` query failure** is its own `query_failed` status (was
  `ok` + empty list, which read as "file does not exist").
- **Leaks/races**: `PeerConnectionFactory.dispose()` on transport close
  (every start/stop leaked one); `sendFrame` serialised so concurrent frames
  cannot interleave chunks, and contained against a closing channel.
- 25 unused imports removed across the MCP areas.

### Build / config
- **versionCode floor**: `aura.versionFloor=3868` in `gradle.properties`;
  `auraVersionCode()` returns `max(base + commitCount, floor)`. v18 shipped
  as 3867; a shallow clone / zip / contents-API upload collapsed the commit
  count and would have produced a downgrade Android refuses to install.
  **Bump the floor past the shipped versionCode at every release.**
  versionCode/versionName now share one computed value.
- **Workflow** (`.github/workflows/build-apk.yml`): `permissions:
  contents: read`, one-build-at-a-time concurrency, tests named explicitly
  for both modules (`:app:testDebugUnitTest :mcp-server:testDebugUnitTest`),
  a post-build step that fails CI if the APK's versionCode is ≤ 3867,
  `::warning::` when signing secrets are absent, artifact retention 14 days.
  Signing path unchanged and correct: keystore only in Actions secrets,
  decoded to `$RUNNER_TEMP`, referenced via git-ignored `local.properties`;
  no keystore in the repo (`.gitignore` covers `*.jks`/`*.keystore`).
- **R8 stays OFF** in both modules (not device-proven). Keep rules extended
  for when it returns: newer manifest components (wallpaper, call-state
  receiver, camera-vision activity, package-change receiver), `org.webrtc.**`
  JNI keeps (app + mcp-server consumer rules), enum `values()/valueOf()`
  keeps, `SourceFile,LineNumberTable` for Crashlytics.

## Verified, no change needed
- Pairing crypto: commitment-before-reveal, SAS verification code bound to
  both DTLS fingerprints, token proof via HMAC over binding + fresh nonce,
  constant-time compares, LAN-only ICE filtering, cellular-interface refusal,
  Origin/content-type browser refusal on the signaling port, per-peer and
  global connection caps, request deadline.
- Lockout cannot be bypassed by PIN rotation or (now) expiry.
- Every tool registers through `scopedTool` (single `addTool` call site);
  unclassified tools default to WRITE; remote default toolsets exclude the
  browser group.
- No hardcoded keys/secrets found in source scan; `google-services.json` in
  repo is the placeholder (`your-project`); pairing tokens and secure keys
  are excluded from cloud backup and device transfer.
- Manifest: `QUERY_ALL_PACKAGES` carries its justification comment;
  exported components are the expected set (launcher, assist, QS tile/IME/
  wallpaper behind system bind permissions, SMS receiver behind
  `BROADCAST_SMS`, boot receivers). See shared-change notes below for the
  exceptions worth a second look.
- No-Wi-Fi status: McpCenter already shows a clear "No Wi-Fi / local
  network" error note when `reachableAddresses` is empty (banner wording
  aside — see shared notes).

## Hygiene scan (whole repo, report-only outside Team F area)
- TODO/FIXME: essentially clean (3 hits, all references to a `TODO.md` or a
  generated-test string). No `TODO()`/`NotImplementedError` in main sources.
- Unused-import candidates repo-wide: ~276 (heuristic; Team F area cleaned).
  Largest clusters: `overlay/AuraOverlayService.kt` (~35),
  `MainActivity.kt` (9), `overlay/HITLDialogOverlay.kt`,
  `accessibility/AuraAccessibilityService.kt`.
- Dead-code candidates (top-level class/object referenced nowhere else, not in
  tests/manifest): `automation/AppAutomationManager`,
  `ambient/AmbientCoordinator`, `universe/CollaborationMonitor8`,
  `universe/SecurityEventLog8`, `adaptive/AdaptiveHub9`,
  `agent/conversation/EphemeralTokenClient`, `data/audio/AmplitudeAnalyzer`,
  `ui/theme/AppleOverlayColors`, `AuraSpacing`/`AuraElevation`/`AuraRadius`.
  (`di/AppModule` is Hilt-wired, not dead.) Verify before deleting — some may
  be reflective/entry-point code.
- Deprecated API: ~40+ `@Suppress("DEPRECATION")`, mostly
  `AccessibilityNodeInfo.recycle()` in the accessibility package (harmless,
  noisy); `allNetworks` in LanNetwork/McpHealthRegistry (documented);
  `androidx.security:security-crypto:1.1.0-alpha06`
  EncryptedSharedPreferences is deprecated upstream — plan a migration for
  the key stores.
- Direct dependencies with zero imports in main sources (verify on a CI
  branch before removing; some may be runtime/theme/transitive load-bearing):
  retrofit + converter-gson (gson itself is used directly — would need an
  explicit gson dep), biometric, bcpkix, zxing, androidx.media, datastore,
  permissionx, lottie, compose-shimmer, constraintlayout, appcompat,
  material. Also: coroutines pinned three ways (app 1.7.3, mcp-server
  core 1.8.1 + android 1.8.1), many hardcoded versions beside the catalog,
  compose BOM 2024.09 vs lifecycle 2.9.2 skew.
- Largest files: `AuraOverlayService.kt` 3615, `OnboardingScreen.kt` 2367,
  `AuraAccessibilityService.kt` 2342, `NaturalCommandExecutor.kt` 2102,
  `VoiceAssistantOverlay.kt` 2096, `AppBrowserBridge.kt` 1603 (Team F area —
  split candidate, not touched in an audit pass).
- 21 `GlobalScope`/`runBlocking` hits, 15 `Thread.sleep`, 9 empty catches,
  1 `printStackTrace` in main sources (locations outside Team F area).

## Shared changes needed (other teams' areas — not edited here)
1. **McpCenter banner** (`presentation/screens/McpCenterScreen.kt`): while
   Listening with no LAN address the banner still says "Running — Your AI
   app can connect now", contradicting the no-Wi-Fi error note below it.
   Banner should reflect the empty-address state.
2. **Legacy WS plane** (`services/AssistantForegroundService.kt` +
   `network/ConnectionManager.kt`): `MCPCommandRouter` commands (gestures,
   screenshot, UI tree, launch, deep link, contact resolve) bypass
   SensitivePolicy, ControlLock/touch-pause, scope, and audit entirely. It is
   gated by the legacy-backend pref (default off), but if that toggle is ever
   exposed, this plane needs the same gates as `scopedTool` or removal.
3. **Manifest receivers** (`AndroidManifest.xml`): `BootReceiver` (×2) and
   `IrisCallStateReceiver` are `exported=true` with no permission — any app
   can deliver explicit intents to them (protected-broadcast actions do not
   stop explicit delivery). `exported=false` still receives the protected
   system broadcasts (as `AppPackageChangeReceiver` already relies on).
   Verify `AuraAccessibilityService exported=false` binds on target OEMs.
4. **MCP resources/prompts** bypass `scopedTool`: `aura://device/status`
   answers during touch-pause with no audit entry, and user skill prompts
   are served to remote PCs. Low sensitivity, but decide deliberately.
5. **Browser navigation after open**: SensitivePolicy checks the initial
   `browser_open`/`browser_tabs` URL only; in-page navigation/redirects to
   banking domains or LAN/loopback admin pages are not re-screened
   (`AppBrowserBridge` WebViewClient has no `shouldOverrideUrlLoading`
   gate). Loopback/LAN URLs are accepted by design for now.
6. **Pairing tokens at rest** are plaintext SharedPreferences
   (`aura_mcp_trust`, MODE_PRIVATE, backup-excluded). Encrypting them
   (Keystore-backed, like the API-key store) is a migration worth scheduling.
7. **Audit log is in-memory only** (500-entry ring, lost on process death).
   The session log persists; decide if connection events need the same.
8. **ControlLockGate fails open** if `pausedByHuman()` throws — documented
   product decision in code, flagged here because it is the remote
   touch-pause boundary.
9. Workflow actions are pinned by tag (`@v4`/`@v3`), not commit SHA.
