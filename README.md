# AnyDroid AI · 万机 AI

> **AI Agent for Android 4.4–16** — Ultra-lightweight (~133 KB), pure-Java Android administrator AI terminal that revives 10-year-old Android devices and supercharges modern phones.
>
> 让十年前的老安卓（Android 4.4 KitKat）到最新 Android 16 旗舰机，都能装上极简、高权限的 AI 管理员终端。

![CI](https://github.com/tyhjrtgyh-source/AnyDroid-AI/actions/workflows/build.yml/badge.svg)
![Release](https://img.shields.io/github/v/release/tyhjrtgyh-source/AnyDroid-AI?color=blue&label=Download%20APK)
![Android](https://img.shields.io/badge/Android-4.4%20--%2016-3DDC84?logo=android&logoColor=white)
![Lite APK](https://img.shields.io/badge/Lite%20APK-133%20KB-blue)
![Pure Java](https://img.shields.io/badge/Stack-Pure%20Java%20%2B%20Native%20View-orange)
![License](https://img.shields.io/badge/License-MIT-green)

> **Direct Download / 直接下载安装**：前往 **[Releases 页面](https://github.com/tyhjrtgyh-source/AnyDroid-AI/releases/latest)** 按手机系统版本选择 `Classic (4.4+)` / `Lite (7.0+)` / `Plus (8.0+)` 直接安装，无需自行编译。

---

## Screenshots / 实机与跨代实拍

| Xiaomi Mi 4 · Android 11 (32-bit, 360dp) | Android 4.4.2 KitKat (2013) · Classic TLS 1.3 |
| :---: | :---: |
| <img src="docs/screenshots/mi4-android11.png" width="280" alt="Xiaomi Mi 4 Android 11" /> | <img src="docs/screenshots/kitkat-android4.4.png" width="280" alt="Android 4.4.2 KitKat" /> |

---

## 3-Tier Edition Matrix / 三档版本矩阵

Single codebase, zero bloated frameworks, tailored for every generation of Android:

| Edition | Package ID | Min SDK | Release APK | Highlights |
| :--- | :--- | :--- | :---: | :--- |
| **AnyDroid Classic** | `com.anydroid.ai.classic` | **Android 4.4 (API 19)** | `~3.50 MB` | Bundles **Conscrypt TLS 1.3** + curated modern Root CAs so 2013–2016 phones connect to modern HTTPS LLM APIs cleanly; zero Shizuku overhead; `toolbox` fallback. |
| **AnyDroid Lite** | `com.anydroid.ai` | **Android 7.0 (API 24)** | **`~133 KB`** | Zero `.so`, pure Java & native Views; **Root (`su`) + Shizuku** dual administrator engine. |
| **AnyDroid Plus** | `com.anydroid.ai.plus` | **Android 8.0 (API 26)** | **`~133 KB`** | Everything in Lite + **rootless Accessibility UI fallback**, **Quick Settings Tile**, and **Share-to-AI** text receiver. |

---

## Key Features / 核心特性

### 1. Effortless API Setup / 省心配置 API（渠道 + 多模型）
- **Provider + Multi-Model**: Enter `Base URL` and `API Key` once per provider, fetch `/v1/models` with live search & multi-select, and switch models directly from the top bar.
- **Zero-Friction Tools**: 10 built-in presets (DeepSeek, Qiniu AI, SiliconFlow, OpenRouter, DashScope, Volcengine Ark, BigModel, Moonshot, Gemini OpenAI-compat, Local Ollama), **Smart Clipboard Parser** (auto-splits URL / Key / Model), Key paste & visibility toggle, and 1-tap JSON Export/Import (with key or redacted).

### 2. Live SSE Streaming, Usage Dashboard & Thinking Control / 实时流式、额度仪表盘与思考掌控
- **Native SSE Streaming + Smart Non-Intrusive Scroll**: Real-time typewriter streaming for both `reasoning_content` and replies, plus live `⏳ Running` command cards; scrolling up to read thinking content locks your viewport and shows a subtle floating `↓` button instead of yanking you back to the bottom.
- **Usage & Quota Dashboard**: Persistent SQLite ledger (`Today / 7d / All`, `tok/s` speed, per-model breakdown bars, and optional per-provider daily free quota progress bars such as `100M`) plus a **Sandbox Audit Log**.
- **Zero-Dependency Markdown & Message Workbench**: Pure-Java bold, headings, lists, inline code and shaded code blocks; long-press any message to copy, free-select text, regenerate, edit-resend, or export the whole session to Markdown.

### 3. 4-Tier Sandbox Security & Unrestricted Shell Space / 四级沙箱安全分级与自由终端
- **4-Tier Sandbox (`L0`–`L3`) + Interactive Approval**: Switch anytime between `L0 Read-Only`, `L1 Sandbox` (auto-allows `/data/local/tmp/anydroid_sandbox`, prompts for external writes), `L2 Admin` (default — free daily ops, prompts on uninstall/reboot/firewall/system writes), and `L3 Unrestricted` (brick-guard only).
- **Zero Clutter & Maximum Freedom**: Clean 2-bar chat UI with a calm `+` drawer; default **unlimited autonomous steps** (`0`), **60-message goal-pinning context**, up to **300s** command timeout, persistent `cwd`, auto-detected `PATH` (`toybox`/`busybox`/`sqlite3`/Termux), and `!cmd` zero-token direct shell mode.

### 4. Themes & Bilingual UI / 三主题与中英双语
- **Dark / Light / OLED Black** themes, **Small / Medium / Large** font scale, and live **Follow System / 简体中文 / English** language switching.

---

## Build & Test / 本地构建与测试

```bash
# Run unit tests across all 3 flavors
./gradlew :app:testClassicDebugUnitTest :app:testLiteDebugUnitTest :app:testPlusDebugUnitTest

# Assemble Debug APKs (Classic Debug includes x86/x86_64 for emulator testing)
./gradlew :app:assembleClassicDebug :app:assembleLiteDebug :app:assemblePlusDebug

# Assemble Unsigned Release APKs (sign with your own keystore via zipalign + apksigner before distribution)
./gradlew :app:assembleClassicRelease :app:assembleLiteRelease :app:assemblePlusRelease
```

> **Security Note**: Release artifacts are unsigned by design. Never commit API keys, `local.properties`, or signing keystores to version control.

## License

[MIT License](LICENSE)
