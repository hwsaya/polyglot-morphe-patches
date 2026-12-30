# PolyglotYT Morphe Migration — Phase 1 Report (`v0.2.0`)

## 1. Build & Artifact Verification

- **Version**: `0.2.0`
- **Target Compatibility**: `com.google.android.youtube` `21.35.448` (`minSdk = 29`) only
- **Gradle Command**: `./gradlew clean :patches:buildAndroid :patches:generatePatchesList --no-daemon` — **BUILD SUCCESSFUL**
- **Artifact**: `patches/build/libs/patches-0.2.0.mpp` (`381 KB`)
- **SHA-256**: `5e045491891a28e42674ee360b19491cf7f5d27bcbafc73475307aa411bfe18e`
- **Embedded Extension DEX (`extensions/polyglot.mpe`)**:
  - Size: `720,400` bytes (`dex\n035`)
  - `icu.nullptr.polyglot.*` descriptors: `305`
  - `com.google.gson.*` descriptors: `308`
  - `app.morphe.extension.shared.*` descriptors: **`0`** (zero collision with official Morphe patches)
  - `app.morphe.*` descriptors: **`0`**
  - Forbidden descriptors (`xposed` / `dexkit` / `mmkv` / `androidx.preference`): **`0`**
- **Bundled String Resources**:
  - `polyglot/values/strings.xml` (`172` `polyglot_`-prefixed strings)
  - `polyglot/values-zh-rCN/strings.xml` (`171` `polyglot_`-prefixed strings)
  - Injected into host `res/values/strings.xml` and `res/values-zh-rCN/strings.xml` at patch time, with English fallback map in `PolyglotStringsFallback.kt`.

## 2. Dependency Audit (`grep` Output)

Command run on `extensions/polyglot/src/`:

```bash
grep -rnE "libxposed|org\.luckypray\.dexkit|DexKit|com\.tencent\.mmkv|MMKV|androidx\.preference|app\.morphe\.extension\.shared" extensions/polyglot/src/
```

Result: **0 matches** (`exit code 1`, confirmed empty).

## 3. Ported & Decoupled Files (Baseline: `hwsaya/PolyglotYT` `0.4.3` / `bc4e93d`)

### Core (`icu.nullptr.polyglot.core`)
- `PolyglotCore.kt` (replaces Xposed `ModuleEntry` / `module` singleton; owns `appContext`, `files`, `config`, `res`, `hostVersionName`, `translationStubMode = true`, logging, and Phase 1 SharedPreferences diagnostic counter)
- `ConfigManager.kt` (migrated from `MMKV` to `SharedPreferences("polyglot_config", MODE_PRIVATE)`; preserves all 0.4.3 keys, defaults, and constants, including `openAiThinkingOffParams` for Phase 2 DashScope `qwen3.8-27b` `enable_thinking=false`)
- `FileManager.kt` (`filesDir/polyglotyt/{config,cache,logs}`; `dexKitDir` removed)
- `PolyglotResources.kt` + `PolyglotStringsFallback.kt` (resolves `polyglot_`-prefixed strings from host `Context` with fallback)

### Captions (`icu.nullptr.polyglot.captions`)
- `CaptionPipeline.kt` (decoupled runtime pipeline wired from `CaptionBridge`; double-checks `PlayerModeGuard.isTranslationAllowed(view, "async_apply")` before applying async results)
- `PlayerModeGuard.kt` (reads `PlayerTypeReader.readSnapshot(view)` via reflection on `app.morphe.extension.youtube.shared.PlayerType.getCurrent()`, with View-tree + PiP + mini-player fallback)
- `BilingualFormatter.kt`, `CaptionCue.kt`, `CaptionLanguageState.kt`, `CaptionSession.kt`, `LanguageDetector.kt`, `SubtitleFilter.kt`, `TranslationScheduler.kt`

### Translate (`icu.nullptr.polyglot.translate`)
- `TokenUsageTracker.kt` (migrated from `MMKV` to `SharedPreferences("polyglot_token_stats", MODE_PRIVATE)`)
- `TranslationManager.kt` (Phase 1 stub guard `if (PolyglotCore.translationStubMode)` in `submitTranslationJob` short-circuits all batch and single-line network requests and logs diagnostics)
- `TranslationCache.kt`, `TranslationRequest.kt`, `TranslationResult.kt`, `Translator.kt`, `ConnectivityTester.kt`, `HttpHelpers.kt`
- `providers/MicrosoftTranslator.kt`, `providers/OpenAICompatibleTranslator.kt`, `providers/YouTubeCommentTranslator.kt`

### Settings Data & Logic (`icu.nullptr.polyglot.settings`)
- `ConfigTransfer.kt`, `GlossaryManager.kt`, `PromptSettings.kt`, `SettingsOptions.kt`, `SettingsTree.kt`, `CustomSettingsNodes.kt`, `SettingsDialogs.kt`, `SettingsKeys.kt`
- Audited and confirmed zero `androidx.preference` references.

### Utilities (`icu.nullptr.polyglot.util`)
- `AlignDiag.kt`, `DegradeNotifier.kt`, `FileLogger.kt`, `HookStatus.kt`, `Logger.kt`

### Java Bridge (`icu.nullptr.polyglot.extension`)
- `PolyglotRuntime.java` (initializes `PolyglotCore.init(resolved, youtubeVersion)`)
- `CaptionBridge.java` (delegates all 4 caption hooks to `CaptionPipeline`)
- `PolyglotSettingsHost.java` (keeps Phase 0.5 minimal shell + `LicenseActivity` lifecycle guards; adds Phase 1 core init status, `CaptionPipeline` summary, and `Pref +1` SharedPreferences persistence check button)
- `PlayerTypeReader.java`, `PlayerControlsStub.java`

### Not Ported (Xposed / Host-Preference Specific)
- `ModuleEntry.kt`, `YouTubeModule.kt`, `BaseHook.kt`, `HookUtils.kt`, `DexKitSupport.kt`, `CaptionHook.kt` (replaced by `CaptionPipeline.kt` + Morphe bytecode hooks)
- `NativeSettingsPage.kt`, `HostPreferenceAdapter.kt`, `PreferenceMethods.kt`, `ReflectionSupport.kt`, `HostToolbarTitle.kt`, `SettingsHook.kt`, `SettingsConstants.kt`

## 4. Unverified Real-Device Checklist (Pending User Verification on OnePlus 13T Root Mount)

The following items could not be executed in the headless build sandbox and require real-device verification:

1. **Dual-Source Patching**: Patch YouTube `21.35.448` with Official Morphe Patches `2.8.0` + `patches-0.2.0.mpp` via Morphe Manager (`2.13.0`), confirming zero DEX/resource merge errors and clean installation.
2. **Core Initialization & Settings Diagnostics**: Open `YouTube Settings -> PolyglotYT`, verify `Runtime / Core Init: true / true`, tap `Pref +1`, force-stop and relaunch YouTube, and verify `prefCounter` persists across process restarts.
3. **4 Caption Hooks -> Core Pipeline & Stubbed Translation**: Play a captioned video on watch page, inspect `logcat -s PolyglotMorphe`, and verify:
   - `[Phase1][Timeline]` extracts cues into `CaptionSession` / `TranslationScheduler`.
   - `[Phase1][RenderText]`, `[Phase1][OverlayUpdate]`, `[Phase1][TrackState]` flow into `CaptionPipeline`.
   - `[Phase1][Stub] Short-circuited ...` logs fire without issuing real network requests or crashing.
4. **Player Mode Guarding**: Switch between watch page, fullscreen, mini-player, PiP, and home feed preview; confirm `PlayerModeGuard` reflects `PlayerType` accurately and blocks non-watch states.
5. **Regression**: Verify `Settings -> About -> Open source licenses` still opens the stock `LicenseActivity` untouched, and rotating inside `PolyglotYT` settings does not crash.
