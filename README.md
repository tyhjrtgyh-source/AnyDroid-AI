# AnyDroid AI · 万机 AI

> **AI Agent for Android 4.4–16** — Ultra-lightweight (**133 KB**), pure-Java Android administrator AI terminal that revives 10-year-old Android devices and supercharges modern phones.
>
> 让十年前的老安卓（Android 4.4 KitKat）到最新 Android 16 旗舰机，都能装上极简、高权限、零臃肿的 AI 管理员终端。

![CI](https://github.com/tyhjrtgyh-source/AnyDroid-AI/actions/workflows/build.yml/badge.svg)
![Release](https://img.shields.io/github/v/release/tyhjrtgyh-source/AnyDroid-AI?color=blue&label=Download%20APK)
![Android](https://img.shields.io/badge/Android-4.4%20--%2016-3DDC84?logo=android&logoColor=white)
![Lite APK](https://img.shields.io/badge/Lite%20%2F%20Plus%20APK-133%20KB-blue)
![Pure Java](https://img.shields.io/badge/Stack-Pure%20Java%20%2B%20Native%20View-orange)
![License](https://img.shields.io/badge/License-MIT-green)

> **Direct Download / 直接下载安装**：前往 **[Releases 页面](https://github.com/tyhjrtgyh-source/AnyDroid-AI/releases/latest)** 按手机系统版本选择 `Classic (4.4+)` / `Lite (7.0+)` / `Plus (8.0+)` 直接安装，无需自行编译。

---

## Showcase / 真机与跨代实拍（v2.2.0）

### Real-Device Highlights（小米 4 · Android 11 32-bit 实机）

| Minimalist UI & Pure-Java Markdown | Usage & Quota Dashboard | 4-Tier Sandbox Security (`L0`–`L3`) |
| :---: | :---: | :---: |
| <img src="docs/screenshots/mi4-android11.png" width="240" alt="Xiaomi Mi 4 v2.2.0 Markdown Chat" /> | <img src="docs/screenshots/mi4-dashboard.png" width="240" alt="Usage and Quota Dashboard" /> | <img src="docs/screenshots/mi4-sandbox.png" width="240" alt="4-Tier Sandbox Security" /> |

### 12-Year Android Span（2013 Android 4.4.2 KitKat → Android 16）

| Android 4.4.2 KitKat (2013) · Classic TLS 1.3 | Android 4.4.2 KitKat · v2.2.0 Dashboard | Android 16 (API 36) · Plus Edge-to-Edge |
| :---: | :---: | :---: |
| <img src="docs/screenshots/kitkat-android4.4.png" width="240" alt="Android 4.4.2 KitKat Live TLS 1.3" /> | <img src="docs/screenshots/kitkat-dashboard.png" width="240" alt="Android 4.4.2 KitKat Quota Dashboard" /> | <img src="docs/screenshots/android16-plus.png" width="240" alt="Android 16 API 36 Plus" /> |

---

## 3-Tier Edition Matrix / 三档版本矩阵

Single codebase, zero bloated frameworks, tailored for every generation of Android:

| Edition | Package ID | Min SDK | Signed Release | Highlights |
| :--- | :--- | :--- | :---: | :--- |
| **AnyDroid Classic** | `com.anydroid.ai.classic` | **Android 4.4 (API 19)** | `~3.50 MB` | Bundles **Conscrypt TLS 1.3** + curated modern Root CAs so 2013–2016 phones connect to modern HTTPS LLM APIs cleanly; zero Shizuku overhead; `toolbox` fallback. |
| **AnyDroid Lite** | `com.anydroid.ai` | **Android 7.0 (API 24)** | **`133 KB`** | Zero `.so`, pure Java & native Views; **Root (`su`) + Shizuku** dual administrator engine. |
| **AnyDroid Plus** | `com.anydroid.ai.plus` | **Android 8.0 (API 26)** | **`133 KB`** | Everything in Lite + **rootless Accessibility UI fallback**, **Quick Settings Tile**, and **Share-to-AI** text receiver. |

### Verified Compatibility Matrix / 已验证跨代兼容清单

| Target | Android / API | ABI | Edition | Verified Capabilities |
| :--- | :--- | :--- | :--- | :--- |
| Android 4.4.2 AVD | Android 4.4.2 (API 19) | `x86` | `Classic` | Conscrypt TLS 1.3 HTTPS, SQLite v3, Usage Dashboard (`100M` quota bar), Sandbox L0–L3, zero crashes |
| TYH612M | Android 10 (API 29) | `arm64-v8a` | `Plus` | Rootless / Shizuku + Accessibility fallback |
| Xiaomi Mi 4 (`cancro`) | Android 11 (API 30) | `armeabi-v7a` | `Lite` | Live Root `su` toolchain building, SSE streaming, Markdown, Dashboard, Sandbox L2 |
| Redmi Note 4 (`mido`) | Android 15 (API 35) | `arm64-v8a` | `Plus` | Live Root + Plus services |
| Android 16 AVD | Android 16 (API 36) | `x86_64` | `Plus` | Edge-to-edge UI, `QuickLaunchTileService`, `AnyDroidAccessibilityService`, zero crashes |

---

## Key Features / 核心特性

### 1. Effortless API Setup / 省心配置 API（渠道 + 多模型）
- **Provider + Multi-Model**: Enter `Base URL` and `API Key` once per provider, fetch `/v1/models` with live search & multi-select, and switch models directly from the top bar.
- **Zero-Friction Tools**: 10 built-in presets (DeepSeek, Qiniu AI, SiliconFlow, OpenRouter, DashScope, Volcengine Ark, BigModel, Moonshot, Gemini OpenAI-compat, Local Ollama), **Smart Clipboard Parser** (auto-splits URL / Key / Model), Key paste & visibility toggle, and 1-tap JSON Export/Import (with key or redacted).

### 2. Live SSE Streaming, Smart Scroll & Usage Dashboard / 实时流式、防抢屏与额度仪表盘
- **Native SSE Streaming + Smart Non-Intrusive Scroll**: Real-time typewriter streaming for both `reasoning_content` and replies, plus live `⏳ Running` command cards; scrolling up to inspect thinking content locks your viewport and shows a subtle floating `↓` button instead of yanking you back to the bottom.
- **Usage & Quota Dashboard**: Persistent SQLite ledger (`Today / 7d / All`, `tok/s` speed, per-model breakdown bars, and optional per-provider daily free quota progress bars such as `100M`) plus a **Sandbox Audit Log**.
- **Zero-Dependency Markdown & Message Workbench**: Pure-Java bold, headings, lists, inline code and shaded code blocks; long-press any message to copy, free-select text, regenerate, edit-resend, or export the whole session to Markdown.

### 3. 4-Tier Sandbox Security & Unrestricted Shell Space / 四级沙箱安全分级与自由终端
- **4-Tier Sandbox (`L0`–`L3`) + Interactive Approval**: Switch anytime between `L0 Read-Only`, `L1 Sandbox` (auto-allows `/data/local/tmp/anydroid_sandbox`, prompts for external writes), `L2 Admin` (default — free daily ops, prompts on uninstall/reboot/firewall/system writes with 60s fail-closed timeout), and `L3 Unrestricted` (brick-guard only).
- **Zero Clutter & Maximum Freedom**: Clean 2-bar chat UI with a calm `+` drawer; default **unlimited autonomous steps** (`0`), **60-message goal-pinning context**, up to **300s** command timeout, persistent `cwd`, auto-detected `PATH` (`toybox`/`busybox`/`sqlite3`/Termux), and `!cmd` zero-token direct shell mode.

### 4. Themes & Bilingual UI / 三主题与中英双语
- **Dark / Light / OLED Black** themes, **Small / Medium / Large** font scale, and live **Follow System / 简体中文 / English** language switching.

---

## Build, Test & Contribute / 本地构建与参与贡献

```bash
# Run unit tests across all 3 flavors
./gradlew :app:testClassicDebugUnitTest :app:testLiteDebugUnitTest :app:testPlusDebugUnitTest

# Assemble Debug APKs (pass -PincludeX86=true for x86/x86_64 emulator testing)
./gradlew :app:assembleClassicDebug :app:assembleLiteDebug :app:assemblePlusDebug -PincludeX86=true

# Assemble Unsigned Release APKs (sign with your own keystore via zipalign + apksigner)
./gradlew :app:assembleClassicRelease :app:assembleLiteRelease :app:assemblePlusRelease
```

- See **[CHANGELOG.md](CHANGELOG.md)** for full version history.
- See **[CONTRIBUTING.md](CONTRIBUTING.md)** for flavor architecture and PR guidelines.

> **Security Note**: Release artifacts are unsigned by design. Never commit API keys, `local.properties`, or signing keystores to version control.

## License

[MIT License](LICENSE)
