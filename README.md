```
 ██████╗ █████╗ ██████╗ ██████╗ ██╗
██╔════╝██╔══██╗██╔══██╗██╔══██╗██║
██║     ███████║██████╔╝██████╔╝██║   // PROJECT CAPRICORN
██║     ██╔══██║██╔═══╝ ██╔══██╗██║   LOCAL NPU RELIC ENGRAM · SM8845
╚██████╗██║  ██║██║     ██║  ██║██║
 ╚═════╝╚═╝  ╚═╝╚═╝     ╚═╝  ╚═╝╚═╝
```

**CAPRI** (`evdroid`) is a local-first, NPU-accelerated Android system agent and Relic HUD built for Snapdragon flagships (tested on **Motorola Signature / Snapdragon 8 Gen 5 `SM8845`**).  
It runs `Q4_0` GGUF and QAIRT models directly on the Qualcomm Hexagon NPU via **GenieX**, drives Android UIs through a **Reactive Observe → Act** Accessibility + Vision loop, and speaks in Capri's *Cyberpunk: Edgerunners 2* gestalt engram persona tuned for Kokoro **`af_sky`** neural TTS.

---

## Architecture

| Subsystem | Implementation | Purpose |
| :--- | :--- | :--- |
| **Primary NPU Engine** | `com.qualcomm.qti:geniex-android:0.12.0` (`GenieXProvider`) | Loads local `Q4_0` `.gguf` (`Qwen3-4B`, `MAI-UI-2B`) and `qairt` bundles on HTP NPU (`nCtx = 8192`, greedy `temperature = 0.0f` for JSON UI steps) |
| **Fallback Chain** | `LiteRTLMProvider` → `CustomOpenAIProvider` → `GeminiProvider` / `OpenRouterProvider` | On-device LiteRT/AICore fallback, localhost/Tailscale nodes, and a single emergency cloud slot |
| **Reactive UI Loop** | `ReactiveUiLoop` + `OpenDroidAccessibilityService` | Launches target app → dumps top 40 interactive nodes → picks **one** next action (`CLICK_NODE`, `CLICK_CONTENT_DESC`, `TYPE_INTO_NODE`, `PRESS_ENTER`, `SCROLL`, `DONE`) |
| **Vision Fallback** | `takeScreenshotAndEncode()` + VLM | Captures screen when Accessibility tree has `< 3` nodes or stalls twice |
| **Engram Memory** | 4-tier Room DB + Android Keystore `AES-256-GCM` | Working context, Long-Term Facts, Learned App Routines, and Encrypted Vault |
| **Guardrails** | `AutoApprovalPolicy` (`YOLO` default) + `ActionSchema.neverAutoApprove` | Auto-runs safe system/app actions while pausing for mandatory confirmation before UPI/checkout/destructive steps |
| **Voice (`af_sky`)** | `TextToSpeechEngine` + `SpeechRecognitionEngine` | Prefers `com.k2fsa.sherpa.onnx.tts.engine` (Kokoro `af_sky`, `pitch = 1.06f`, `rate = 1.14f`), strips markdown/JSON, falls back to local neural TTS |

---

## 4-Tab Relic HUD

- **LINK** (`CommandScreen`) — Distraction-free prompt stream, `CapriPerchSprite` live state (`IDLE` / `THINKING` / `ALERT`), `YOLO` guardrail chip, push-to-talk mic, and tabular `JetBrains Mono` NPU telemetry (`t/s`, `TTFT`, `RAM`).
- **SHARD** (`ModelsScreen`) — Local `.gguf` / `.litertlm` / `.task` importer, `NPU / GPU / CPU` compute target & `llama_cpp / qairt` runtime toggles, and reorderable fallback chain.
- **ENGRAM** (`MemoryScreen`) — Searchable 4-tier Room memory inspector + `Read & Remember` screen captures.
- **RIG** (`SystemScreen`) — Accessibility, Shizuku, Notification, and Battery status rows, WebView Vision override, UPI guardrail toggle, Voice Audition (`af_sky`), and Floating Pill toggle.

---

## Moto AI Hardware Key ADB Bindings

Bind the dedicated Moto AI hardware button on `ZD2232NCCT` directly to `CapriOverlayActivity` (`com.opendroid.aiagent.ACTION_CAPRI_HUD`):

```bash
# Single press -> CAPRI // RELIC HUD
adb -s ZD2232NCCT shell settings put system tap_app_quick_single "com.opendroid.aiagent/.CapriOverlayActivity"

# Double press -> Remember current screen
adb -s ZD2232NCCT shell settings put system tap_app_quick_double "com.opendroid.aiagent/.CapriOverlayActivity"

# Press & hold -> Direct Voice Link
adb -s ZD2232NCCT shell settings put system tap_app_quick_press_hold "com.opendroid.aiagent/.CapriOverlayActivity"
```

You can also trigger the HUD directly over ADB for testing:
```bash
adb -s ZD2232NCCT shell am start -a com.opendroid.aiagent.ACTION_CAPRI_HUD --es mode hud
```

---

## Headless Build & Deploy

Requires **JDK 21** and **Android SDK 36** (`platform-tools`, `platforms/android-36`, `build-tools/36.0.0`):

```bash
# 1. Build debug APK
./gradlew assembleDebug --no-daemon

# 2. Install onto connected device
adb -s ZD2232NCCT install -r app/build/outputs/apk/debug/app-debug.apk

# 3. Push local Q4_0 GGUF into app-private GenieX storage
adb -s ZD2232NCCT push ~/models/Qwen3-4B-Q4_0.gguf /sdcard/Download/Qwen3-4B-Q4_0.gguf
adb -s ZD2232NCCT shell "mkdir -p /sdcard/Android/data/com.opendroid.aiagent/files/models/geniex && cp /sdcard/Download/Qwen3-4B-Q4_0.gguf /sdcard/Android/data/com.opendroid.aiagent/files/models/geniex/Qwen3-4B-Q4_0.gguf"
```

---

## Attribution & License

- **Visual Assets, Character Sprites & Mainframe Glass Aesthetic:** Ported from [lachydotmcg/capri-desktop](https://github.com/lachydotmcg/capri-desktop) under the **PolyForm Noncommercial 1.0.0** license (for personal, noncommercial use only).
- **On-Device Inference:** Powered by Qualcomm GenieX (`com.qualcomm.qti:geniex-android`) and Sherpa-ONNX (`k2-fsa/sherpa-onnx`) with Kokoro `af_sky`.
