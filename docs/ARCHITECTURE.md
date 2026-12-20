# SkyDroid architecture

SkyDroid is an Android/Kotlin voice and text agent that can read the active screen and act on the phone through an AccessibilityService, while keeping the person in control.

## Overview

- **One process, explicit pieces**:
  - `AgentEngine` — the state machine and agent loop (StateFlow state, epoch-based cancellation).
  - `AgentAccessibilityService` — reads the active window's accessibility tree, performs actions and owns overlay windows.
  - `FloatingOverlayController` — the draggable glowing floating button and ask panel (`TYPE_ACCESSIBILITY_OVERLAY` Compose windows).
  - `OverlayController` — approval card, click-through marks and numbered controls.
  - `AgentService` — foreground service with status notification and Stop.
  - Compose UI (`MainActivity`, `SkyDroidScreens`) — Ask screen, Session log tab, Settings.
- **Data flow**:
  `request → built-in command or AI → validated steps → guard/approval → device action → fresh screen → repeat (max 20 rounds) → answer`
- **Dependencies**: Kotlin, Coroutines/Flow, Jetpack Compose (Material 3), OkHttp, kotlinx.serialization, DataStore. Manual DI through `AppContainer`.

## Request pipeline

1. **Built-in commands first** (`LocalCommands`): whole-sentence matches run on the phone with no AI and no network. Supports scroll, open installed app, back/home/recents/notifications/quick settings, type, label, screenshot, show numbers / tap N, wait, "a little more" follow-up (15 s), plus English, Arabic and Chinese quick phrases. Chained commands (`open WhatsApp, open Facebook`) split safely; literal `type`/`label` text is never split.
2. **Follow-up questions** (`FollowUps`): explicit conversation cues answer from short text history without sharing the screen.
3. **AI loop**: sends the request text, a compact accessibility screen map, device info (battery, charging, time) and a screenshot (≤1080 px JPEG q70, memory only) to the chosen OpenAI-compatible provider. Bounds are normalized to 0–1000 and view ids shortened. The model replies with text or one tool call to `android`.
4. **Validation and execution**: every batch is validated before the first step runs (`AndroidTool`), then executed step by step with guard checks, approval questions when needed, adaptive settle delays and a fresh-snapshot comparison that tells the model whether the screen changed.

## The `android` tool

- 1–8 ordered steps per call. Actions: `tap`, `long_press`, `swipe`, `scroll`, `type`, `press`, `open_app`, `wait`, `label`.
- Coordinates are 0–1000 per axis, origin top left. Element ids from the screen map are preferred for taps and labels.
- Every step declares an `effect` (`none`, `pay`, `delete`, `run`, `send`, `move`, `agree`). Parsing tolerates common model quirks (missing/unknown effect, single unwrapped step, quoted numbers, aliases like `click`, `dy`) and clamps numeric ranges.
- Invalid calls are never executed: the engine logs the reason and asks the model to correct it (up to 2 retries per turn).

## Safety model

- **Local facts first** (`SafetyPolicy`): sensitive control names in several languages, app package (messaging/terminal), newline in typed text. The model's declared effect can add a question but never remove one.
- **Ask modes**: only when it matters (default), every tap and keystroke, never.
- **Approval card**: separate overlay window with the real control name, app and exact text (control characters made visible), 24 s countdown (timeout = deny), 400 ms input guard, one approval per step.
- **Voice Allow**: recognized locally by the phone's speech recognizer, whole-sentence only, disabled for pay/delete/run and unnamed controls.
- **Re-checks**: screen signature/target identity verified before acting and after Allow; a screen change aborts. Typing is blocked into password fields for AI steps.
- **Stop**: epoch counter + job cancellation + overlay teardown + service stop. Stale continuations check the epoch before any state change or action.
- **Secrets**: API key encrypted with Android Keystore AES-256-GCM, scoped to provider + normalized server URL; `http` only allowed for localhost/LAN hosts; redirects refused; no raw error bodies or keys in messages.
- **No automatic retries** of clicks/typing; a repeated no-op step pauses with a message instead of looping.

## Android integration details

- **Screen reading** (`ScreenReader`): picks the topmost active/focused application/system window that isn't SkyDroid (so notification shade/dialogs are seen correctly), builds a compact map with roles, labels, view ids, bounds and flags; masks password fields; caches app labels, indexes nodes for constant-time lookup and recycles temporary accessibility nodes; computes a SHA-256 screen signature.
- **Actions** (`DeviceActions`): `ACTION_CLICK`/`ACTION_LONG_CLICK`/`ACTION_SET_TEXT`/`ACTION_IME_ENTER` when the node supports them, `dispatchGesture` fallback at current node bounds, global actions for system keys. Nodes are re-identified by refresh + label before acting; small layout shifts are tolerated.
- **Screenshots**: `AccessibilityService.takeScreenshot` (Android 11+), resize to 1080 px, JPEG 70; encoded screenshots are recycled after use; protected screens fall back to screen map only.
- **Step aside / restore**: because the ask UI is a full-screen Activity, an AI or screen request minimizes SkyDroid (`moveTaskToBack`) to reveal the app behind, waits for it to appear and settle, then restores SkyDroid when finished.
- **Floating overlay**: Compose bubble + status pill and ask panel hosted in `TYPE_ACCESSIBILITY_OVERLAY` windows with a minimal lifecycle/saved-state host; draggable, position stored in SharedPreferences; toggle in Settings.
- **Speech**: `SpeechRecognizer`, preferring on-device recognition on Android 12+; audio is never stored or sent to the AI.
- **Session logs** (`LogRepository`): one session per request with timestamped entries (command, AI round/model, tool call, steps, approvals, screen checks, results/errors), stored locally as JSON (`session_logs.json`, last 40 sessions). Encoding/writes are coalesced on a background writer and shown in the Log tab, Ask screen and overlay panel.
- **Foreground service**: `specialUse` type, ongoing notification with live status and Stop action; Quick Settings tile and launcher shortcut open the app and listen.
