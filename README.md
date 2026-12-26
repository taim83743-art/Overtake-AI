# Overtake AI

**Overtake AI** is an on-device Android AI agent powered by locally downloaded **Qwen2.5 GGUF** models via `llama.cpp`, real Android **Accessibility APIs**, a movable **floating assistant overlay**, **voice input/output**, explicit **safety confirmation gates**, and official Google **Material 3 Expressive** UI components.

---

## Core Architecture

- **Local Qwen Inference (`LlamaCppEngine`)**: Runs downloaded `.gguf` model files locally using `io.github.ljcamargo:llamacpp-kotlin:0.5.3` (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`). Requires **no API key** and works offline once a model is downloaded.
- **Model Manager (`ModelDownloadManager`)**: Resumable HTTP Range downloader targeting official Hugging Face `Qwen/` repositories with pause, resume, cancel, GGUF magic header check, streaming SHA-256 verification, hardware RAM/storage compatibility checks, and manual `.gguf` file import via SAF.
- **Screen Understanding (`OvertakeAccessibilityService`)**: Real `AccessibilityService` exposing visible interactive UI elements (`CLICK`, `SET_TEXT`, `SCROLL`, `TOGGLE`), masking password fields (`isPassword`), and gracefully handling `FLAG_SECURE`/inaccessible screens.
- **7-Stage Task Automation Engine (`TaskAutomationEngine`)**:
  `1. OBSERVE → 2. UNDERSTAND → 3. PLAN → (Safety Confirmation) → 4. EXECUTE → 5. VERIFY → 6. REPEAT → 7. REPORT`
  Immediate cancellation via the prominent **X** button halts token generation and cancels any pending step.
- **Safety Guard (`SafetyGuard`)**: Always requires explicit approval before sending messages/posts, making payments/purchases, deleting files/data, installing apps, or changing important device settings.
- **Floating Assistant Overlay (`FloatingOverlayService`)**: Foreground service using `TYPE_APPLICATION_OVERLAY` rendering a movable Compose bubble and expandable M3 Expressive assistant panel.
- **Voice Support (`VoiceController`)**: Uses Android `SpeechRecognizer` and `TextToSpeech` with clear recording status and stop controls.
- **Material 3 Expressive UI**: Uses official `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `MaterialShapes`, `LinearWavyProgressIndicator`, `LoadingIndicator`, `ContainedLoadingIndicator`, `HorizontalFloatingToolbar`, `SplitButtonLayout`, and `ToggleButton` button groups.

---

## Supported Qwen2.5 GGUF Models

| Model | Params | Quant | Size | Suggested RAM | Source Repository |
|---|---|---|---|---|---|
| Qwen2.5 0.5B Instruct | 0.5B | `Q4_K_M` | 491 MB | 1.4 GB+ | `Qwen/Qwen2.5-0.5B-Instruct-GGUF` |
| Qwen2.5 0.5B Instruct (HQ) | 0.5B | `Q8_0` | 676 MB | 1.9 GB+ | `Qwen/Qwen2.5-0.5B-Instruct-GGUF` |
| Qwen2.5 1.5B Instruct | 1.5B | `Q4_K_M` | 1.12 GB | 2.8 GB+ | `Qwen/Qwen2.5-1.5B-Instruct-GGUF` |
| Qwen2.5 3B Instruct | 3B | `Q4_K_M` | 2.10 GB | 4.8 GB+ | `Qwen/Qwen2.5-3B-Instruct-GGUF` |

You can also import any local Qwen `.gguf` file via **Models → Import**.

---

## Setup & Permissions

1. Open the app and go to **Models** to download a compatible Qwen2.5 GGUF model (or import one locally).
2. Tap **Load Local** to map the GGUF weights into native memory.
3. On **Home**, grant the optional/required Android bridges:
   - **Accessibility Service**: Enable *Overtake AI Screen Agent* under Android Settings → Accessibility.
   - **Floating Overlay**: Allow *Display over other apps* for the movable bubble.
   - **Microphone**: Optional for hands-free Speech-to-Text voice tasks.
   - **Notifications**: Recommended for persistent foreground overlay stop controls.

---

## Toolchain Compatibility Note

The requested legacy toolchain (`Gradle 8.2 / AGP 8.2.2 / Kotlin 1.9.22 / SDK 34`) cannot compile official **Material 3 Expressive** APIs (`MaterialExpressiveTheme`, `MotionScheme`, `MaterialShapes`, `HorizontalFloatingToolbar`, `SplitButtonLayout`, `LinearWavyProgressIndicator`) or the modern Compose BOM (`2026.06.01`). This project uses the container's verified compatible stack:

- **Gradle**: `9.3.1`
- **AGP**: `9.1.1`
- **Kotlin**: `2.4.21`
- **Compose BOM**: `2026.06.01`
- **Material 3 Expressive**: `androidx.compose.material3:material3:1.5.0`
- **compileSdk / targetSdk**: `37` (`minSdk = 24`, with runtime `Build.VERSION.SDK_INT` guards for API 26+ overlay/notification features)

---

## GitHub Actions CI & Automatic Releases

See `.github/workflows/android-build.yml` and `.github/scripts/diagnose_and_repair.py`:
- Starts automatically on **every branch push (`**`), tag push (`v*`), pull request**, and manual `workflow_dispatch`.
- Sets up **JDK 21** (required for Gradle `9.3.1` / AGP `9.1.1`), installs the matching Android SDK platform, and decodes `debug.keystore.base64` (or generates a debug keystore if absent).
- Runs up to **3 bounded build-and-repair attempts**: automatically detects and repairs missing `debug.keystore`, non-executable `./gradlew`, missing `local.properties` SDK path, missing Android SDK platforms/licenses, JVM heap OOM (`-Xmx4096m`), and stale dependency caches (`--refresh-dependencies`). Logs every error and applied fix into the GitHub Step Summary and `build-diagnostics/`.
- Automatically publishes **`Overtake-AI.apk`** to **GitHub Releases** on every successful push (updating the `latest-debug` release on branch pushes, or creating a versioned release without duplicates on `v*` tags). Broken/missing APKs are never published.
- Optional external AI diagnosis can be enabled securely via GitHub Secrets (`REPAIR_API_KEY`, `REPAIR_API_URL`).

---

## Known Limitations

- Screens marked `FLAG_SECURE` (e.g., banking apps, password vaults, DRM video) or system lock screens do not expose accessibility trees. Overtake AI reports this transparently instead of inventing UI nodes.
- Real inference speed depends on CPU cores, thermal throttling, quantization, and available RAM.
