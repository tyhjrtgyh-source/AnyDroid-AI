# Changelog

All notable changes to **AnyDroid AI（万机 AI）** are documented in this file.

## [2.2.0] - 2026-12-31

### Added
- **Smart Non-Intrusive Scroll + Floating `↓` Button**: Reading thinking content or tool outputs while streaming or executing commands now locks your viewport instead of yanking you back to the bottom; a floating `↓` button appears whenever you scroll away from the bottom.
- **Professional Usage & Quota Dashboard (`usage_logs`)**: Independent SQLite persistent ledger surviving chat clears, showing **Today / 7d / All** totals, input/output split, average generation speed (`tok/s`), per-model distribution bars, and optional per-provider daily free quota progress bars (e.g., `100M`).
- **4-Tier Sandbox Security (`L0`–`L3`) + Interactive Approval + Audit Log (`audit_logs`)**:
  - `L0 Read-Only`: read-only inspection commands only.
  - `L1 Sandbox`: auto-allows writes inside `/data/local/tmp/anydroid_sandbox`, prompts for external writes.
  - `L2 Admin` (default): seamless daily admin ops; interactive approval modal (60s fail-closed timeout) for uninstall, clear, disable, reboot, firewall, or `/system` writes.
  - `L3 Unrestricted`: brick-guard only.
- **Native Zero-Dependency SSE Streaming + Live Running Tool Card**: Pure `HttpURLConnection` SSE parser for live `reasoning_content` and reply streaming (with automatic non-SSE JSON fallback) plus live `⏳ [Running]` command cards.
- **Pure-Java `SimpleMarkdown` & Long-Press Workbench**: Zero-dependency Markdown rendering (bold, italic, headings, lists, inline code, shaded code blocks) and long-press message actions (copy all, free text select, regenerate, edit & resend, export session to Markdown).

### Verified
- All 3 flavors (`Classic` / `Lite` / `Plus`) unit-tested and signed with the same release key (`Lite` & `Plus` `133.3 KB`, `Classic` `3.50 MB`).
- Verified live across Android 4.4.2 KitKat (API 19, Conscrypt TLS 1.3 + SSE), Xiaomi Mi 4 (Android 11 ARM32), and Android 16 (API 36).

---

## [2.1.0] - 2026-12-31

### Changed
- **Unrestricted Execution Space**: Default `maxSteps` changed from `15` to `0` (unlimited steps until task completion; stop anytime via stop button / floating bar / notification).
- **Anti-Amnesia 60-Message Context Compactor**: Expanded history window to 60 messages while permanently pinning the user's original turn goal to prevent drift on long multi-step runs.
- **Universal `run_shell` Engine**: Simplified back to one unrestricted persistent-`cwd` shell tool with up to `300s` per-command timeout, auto-detected toolbox `PATH`, and `!cmd` zero-token direct execution.
- **Minimalist 2-Bar UI & Collapsible Settings**: Removed permanent status and chip toolbars in favor of a calm `+` drawer and collapsed advanced settings.

---

## [2.0.0] - 2026-12-30

### Added
- **3-Tier Edition Matrix** from a single codebase:
  - `Classic` (`com.anydroid.ai.classic`, Android 4.4+ / API 19, bundled Conscrypt TLS 1.3 + curated modern Root CAs).
  - `Lite` (`com.anydroid.ai`, Android 7.0+ / API 24, zero `.so`, Root + Shizuku).
  - `Plus` (`com.anydroid.ai.plus`, Android 8.0+ / API 26, Root + Shizuku + rootless Accessibility UI fallback, Quick Settings Tile, and `ACTION_SEND` share receiver).
- **Provider + Multi-Model Setup**: 10 built-in presets, `/v1/models` live fetcher with search & multi-select, Smart Clipboard Parser, and 1-tap JSON Export/Import.
- **Themes & Bilingual UI**: Dark / Light / OLED Black themes, 3 font scales, and runtime Simplified Chinese / English switching.
