# polyglot-morphe-patches

Standalone third-party Morphe patch source for migrating [PolyglotYT](https://github.com/hwsaya/PolyglotYT) (`0.4.3`, `bc4e93d`) to YouTube patched via Morphe.

## Current Stage: Phase 1 Core Decoupling (`v0.2.0`)

- **Target YouTube Version**: `21.35.448` (`minSdk = 29`)
- **Verified Toolchain**: Morphe Patcher `2.9.2` / Morphe Manager `2.13.0` / Official Morphe Patches `2.8.0`
- **Status**:
  - Phase 0 (`0.1.0`): Dual-source patching, 4 caption fingerprint groups, `PlayerType` reflection reading, CC button long-press stub — verified on device.
  - Phase 0.5 (`0.1.1` / `0.1.2`): Static settings XML entry + non-destructive `LicenseActivity` hijacking with full lifecycle guards — verified on device.
  - **Phase 1 (`0.2.0`)**: Core decoupling (`PolyglotCore`, `SharedPreferences` `ConfigManager` & `TokenUsageTracker`, `polyglot_`-prefixed string injection, `CaptionPipeline` wired to all 4 hooks, `PlayerModeGuard` reflection + async double-check, translation network calls stubbed). Pending real-device verification; see `docs/PHASE1_REPORT.md`.

## Dual-Source Conflict Warning

This patch conflicts with the official Morphe **Captions** patch's bilingual subtitles feature. Disable bilingual subtitles in official Morphe Captions when patching with both sources.

## Build Commands

```bash
./gradlew clean :patches:buildAndroid :patches:generatePatchesList
```

Outputs:
- `patches/build/libs/patches-0.2.0.mpp`
- `patches-list.json`
