## Summary

- What does this PR change and why?

## Edition Impact

- [ ] `Classic` (Android 4.4+ / API 19)
- [ ] `Lite` (Android 7.0+ / API 24)
- [ ] `Plus` (Android 8.0+ / API 26)

## Verification

- [ ] `./gradlew :app:testClassicDebugUnitTest :app:testLiteDebugUnitTest :app:testPlusDebugUnitTest`
- [ ] `./gradlew :app:assembleClassicRelease :app:assembleLiteRelease :app:assemblePlusRelease`
- [ ] Confirmed no API keys, keystores, or `local.properties` are committed
- [ ] Verified bilingual strings (`values` & `values-zh-rCN`) if UI text changed
