# Contributing to AnyDroid AI（万机 AI）

Thank you for your interest in contributing to **AnyDroid AI**! We aim to keep the app ultra-lightweight, zero-bloat, and compatible across **Android 4.4 (API 19) through Android 16 (API 36)**.

## Design Principles

1. **Pure Java + Native Android Views**: Avoid heavy UI frameworks, Kotlin stdlib bloat, or unnecessary third-party libraries so `Lite` and `Plus` stay around ~130 KB.
2. **Android 4.4 (API 19) Safety**: Always guard API 21+/24+/26+ calls with `Build.VERSION.SDK_INT` checks or place modern-only code under `app/src/modern/` or `app/src/plus/`.
3. **Safety by Default**: Preserve the `CommandGuard` brick-guard and `SandboxPolicy` (`L0`–`L3`) guarantees. Never ship hardcoded API keys or signing secrets.
4. **Tests First**: Add JUnit unit tests for core logic changes (network/SSE parsing, sandbox policies, Markdown rendering, context compaction, shell guards).

## Project Structure & 3-Tier Flavors

```text
app/src/
├── main/       # Shared core (UI, SSE client, AgentEngine, SandboxPolicy, SQLite, SimpleMarkdown)
├── classic/    # Android 4.4–7.1 (API 19): Conscrypt TLS 1.3 + curated modern Root CAs, no Shizuku
├── modern/     # Shared by Lite & Plus (API 24+): Shizuku provider & executor
├── lite/       # Android 7.0+ (API 24): Zero .so, Root + Shizuku
└── plus/       # Android 8.0+ (API 26): Accessibility fallback, Quick Settings Tile, Share receiver
```

## Local Setup & Commands

- **Requirements**: JDK 17, Android SDK (Compile SDK 36, Build Tools 36.0.0).
- Create a local (gitignored) `local.properties` pointing to your Android SDK:
  ```properties
  sdk.dir=/path/to/Android/Sdk
  ```

```bash
# Run unit tests across all 3 flavors (required before opening a PR)
./gradlew :app:testClassicDebugUnitTest :app:testLiteDebugUnitTest :app:testPlusDebugUnitTest

# Build Debug APKs (pass -PincludeX86=true for x86/x86_64 Android emulators)
./gradlew :app:assembleClassicDebug :app:assembleLiteDebug :app:assemblePlusDebug -PincludeX86=true

# Build Unsigned Release APKs (verifies R8 shrinking & lintVital)
./gradlew :app:assembleClassicRelease :app:assembleLiteRelease :app:assemblePlusRelease
```

## Pull Request Checklist

- [ ] All 3 flavor unit test suites pass (`Classic`, `Lite`, `Plus`).
- [ ] All 3 flavor Release builds succeed with R8 enabled (no missing ProGuard keep rules).
- [ ] No API keys, `local.properties`, `.jks`/`.keystore`, or personal logs included.
- [ ] New UI strings added to both `values/strings.xml` and `values-zh-rCN/strings.xml`.
- [ ] API 19 compatibility preserved for `main/` and `classic/`.
