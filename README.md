# SkyDroid

**[github.com/essopsp/skydroid](https://github.com/essopsp/skydroid)**

SkyDroid is an Android/Kotlin AI agent: a voice/text AI copilot that can see and control the phone, while keeping you in charge.

Tell it what to do by voice or text. Short built-in commands run **on the device with no AI and no network**. Anything else sends your words, a compact accessibility "screen map" and a screenshot to the AI you choose (OpenAI, Google Gemini, OpenRouter, DeepSeek, or your own OpenAI-compatible server such as Ollama/LM Studio). Before anything that could cost you something, SkyDroid asks in its own window — and **Stop always works**.

> See [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) for how the agent loop, tool schema, safety guard and Android integration fit together.

## What is inside

- **Kotlin + Coroutines/Flow + Jetpack Compose (Material 3)**, single module, manual DI (`AppContainer`).
- **AccessibilityService** for screen reading (structured tree, password masking, view ids, bounds) and actions:
  - node `ACTION_CLICK` / `ACTION_LONG_CLICK` / `ACTION_SET_TEXT` / `ACTION_IME_ENTER`
  - global actions (`back`, `home`, `recents`, `notifications`, `quicksettings`)
  - `dispatchGesture` (tap, long press, swipe, scroll) as universal fallback
- **Screenshots** via `AccessibilityService.takeScreenshot` (Android 11+), resized to 1080 px JPEG q70 in memory only to reduce upload size and vision-token cost.
- **Voice**: phone speech recognizer, preferring on-device speech (API 31+) — audio is never stored or sent.
- **Local built-in commands** (no AI, no screenshot):
  - `scroll down` / `scroll up` / `scroll down 400` / `scroll to the top` / `a little more`
  - `open camera`, `open whatsapp`, `open settings`, `open files`, … (installed launcher apps only)
  - `back` / `home` / `recents` / `notifications` / `quick settings`
  - `type Hello` / `label Look here` / `screenshot` / `wait`
  - `show numbers` → `tap 7` (always asks, shows which control)
  - `a little more` follow-up within 15 s
  - chained commands: `open WhatsApp, open Facebook`, `open camera then open settings`, `go back and scroll down`
  - Arabic & Chinese quick phrases (`مرر للأسفل`, `ارجع`, `افتح واتساب`, `افتح فيسبوك`, `向下滚动`, …)
  - app names match installed launcher labels, Arabic names and package variants (WhatsApp / WhatsApp Business / Facebook / Facebook Lite / Messenger, …)
- **AI tool** `android` with 1–8 validated steps: `tap`, `long_press`, `swipe`, `scroll`, `type`, `press`, `open_app`, `wait`, `label`; every step declares an `effect` (`none`, `pay`, `delete`, `run`, `send`, `move`, `agree`).
- **Guard / approval model**:
  - local facts first (button labels in many languages, app package, newline in typed text), model `effect` can only add a question
  - `Only when it matters` / `Every tap and keystroke` / `Never`
  - 24 s timeout = deny, 400 ms input guard, one approval per step
  - voice `Allow` recognized locally only when the step isn't sensitive; `pay`/`delete`/`run`/unnamed need a tap
  - screen signature + target bounds re-checked before acting and after `Allow`; "No visible change" hint fed back to the model; max 20 rounds
- **Overlays** via `TYPE_ACCESSIBILITY_OVERLAY`: approval card, click-through marks (7 s), numbered badges (48 max, 20 s, one use).
- **Safe secrets**: API key encrypted with Android Keystore AES-256-GCM, scoped to provider + server address, never saved if encryption fails; redirects refused; `http` only allowed for localhost/LAN/local hostnames.
- **Streaming OpenAI-compatible client** with SSE tool-call accumulation, persistent HTTP connections, throttled live-text updates, and bounded retries for rate limits/server errors and connection refusals; no raw error bodies/keys in messages.
- **Efficiency hardening**: normalized compact screen maps, indexed control lookup, cached app labels/settings/Keystore access, adaptive action settling, faster screen-stability detection, recycled screenshot bitmaps, precompiled command-matching patterns, and coalesced background session-log writes.
- **Floating glowing button**: when Accessibility is on, a draggable glowing orb floats over other apps, changes colour with the agent state and shows a status pill ("Listening…", "Tapping “Wi-Fi”…", "Waiting for your answer", "Done"). Tap it to open a compact ask panel (voice, text, Stop, live activity, reply); toggle it under Settings → Overlay & voice.
- **Session log per request**: every request is recorded locally with what happened — built-in command, AI round/model, tool call, each step, approvals asked/answered, screen-change checks, errors and final result. View it in the **Session log** tab or the live activity feed in the app/panel; persisted as JSON (last 40 sessions) on the phone only.
- **Modern glowing UI**: animated glow orb, phase-coloured status indicators, gradient atmosphere, glass cards, activity timeline.
- **Unit tests** for local commands, tool validation, safety policy, SSE parsing, screen map, provider rules.

## Build

Requirements: JDK 17+ (JDK 21 recommended), Android SDK platform 36, build-tools 36.

```bash
cd skydroid
# local.properties must point at your SDK:
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest :app:assembleDebug
# Installable debug APK: app/build/outputs/apk/debug/app-debug.apk
```

The GitHub Actions workflow publishes this **debug-signed test APK** as an artifact. It is installable for testing, but is not a production/Play Store release. CI uses a temporary debug key, so a later CI APK may not install as an update over it; uninstall the earlier test build first. `assembleRelease` remains unsigned until a private release keystore is configured.

Install on a device/emulator:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## First run

1. Open **SkyDroid**.
2. Tap **Settings → Access → Turn on Accessibility** and enable **SkyDroid screen control**. (Android shows its own warning; SkyDroid only reads the active window and acts on your request.)
3. Allow the microphone (and notifications on Android 13+) when asked.
4. In **Settings → Your AI**, pick a service, paste an API key (the service is recognized locally from the key prefix; e.g. `sk-…`, `sk-or-…`, `AIza…`), or use *Your own server* for Ollama/LM Studio. **Test connection** sends one tiny `Reply with OK.` request before you save.
5. Press **Save**. Try `scroll down` — it runs entirely on the phone. Then try `open camera`, `show numbers`, or ask a question.

You can also use the **Ask SkyDroid** Quick Settings tile or launcher long-press shortcut to open and start listening immediately.

## Project layout

```
app/src/main/kotlin/app/skydroid/
  SkyDroidApp.kt / AppContainer.kt        manual DI graph
  agent/
    AgentEngine.kt                       state machine, epoch, AI loop, guard, local commands
    ToolSchema.kt                        `android` tool JSON + strict batch validator
    LocalCommands.kt                     built-in commands (EN/AR/ZH)
    SafetyPolicy.kt                      costs, ask modes, needsHand, multilingual keywords
    FollowUps.kt                         explicit follow-up detection
  data/
    AppSettings.kt / SettingsRepository.kt / SecretStore.kt / ProviderCatalog.kt
  device/
    AgentAccessibilityService.kt
    ScreenReader.kt / ScreenModel.kt     tree capture, masking, screen map, signature
    DeviceActions.kt                     clicks, gestures, typing, global actions, screenshots
    AppLauncher.kt                       launcher-app allowlist + aliases
    OverlayController.kt                 marks, numbers, approval + voice Allow
    ImageUtils.kt
  llm/
    OpenAiCompatClient.kt                streaming chat completions, sanitized errors
    LlmClient.kt                         accumulator + response types
  service/
    AgentService.kt                      foreground task + Stop notification
    AgentTileService.kt                  Quick Settings tile
  voice/SpeechInput.kt                   on-device-first speech recognizer
  ui/
    MainActivity.kt / MainViewModel.kt / SkyDroidScreens.kt / theme/Theme.kt + Glow.kt
    ui/overlay/OverlayUi.kt              floating bubble, panel, activity feed
    device/FloatingOverlayController.kt  overlay windows via AccessibilityService
app/src/test/kotlin/app/skydroid/ unit tests
docs/REVERSE_ENGINEERING.md
```

## Known limits

- Screenshots need Android 11+ (API 30); older versions get the screen map only. `FLAG_SECURE` screens have no screenshot.
- Accessibility cannot read every custom-rendered UI; the model can fall back to coordinates from the screenshot.
- No live audio/video conversation, local vision models, workflows, screen recordings or spoken replies yet.
- Android's background-activity/voice rules differ by OEM; some phones may restrict the accessibility overlay or on-device recognizer.

## License

Released under the MIT License. See [LICENSE](LICENSE).
