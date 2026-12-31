# polyglot-morphe-patches

Standalone third-party Morphe patch source for migrating [PolyglotYT](https://github.com/hwsaya/PolyglotYT) (`0.4.3`, `bc4e93d`) to YouTube patched via Morphe.

## Current Stage: Phase 3 Feature-Complete Formal Build (`v0.4.0`)

- **Patch Name**: `PolyglotYT Captions`
- **Target YouTube Version**: `21.35.448` (`minSdk = 29`)
- **Verified Toolchain**: Morphe Patcher `2.9.2` / Morphe Manager `2.13.0` / Official Morphe Patches `2.8.0`
- **Milestone Progress**:
  - Phase 0 (`0.1.0`): Dual-source patching, 4 caption fingerprint groups, `PlayerType` reflection reading, CC button long-press entry — verified on device.
  - Phase 0.5 (`0.1.1` / `0.1.2`): Static settings XML entry + non-destructive `LicenseActivity` hijacking with full lifecycle guards — verified on device.
  - Phase 1 (`0.2.0`): Core decoupling (`PolyglotCore`, `SharedPreferences` `ConfigManager` & `TokenUsageTracker`, `polyglot_`-prefixed strings, `CaptionPipeline`, `PlayerModeGuard`) — verified on device.
  - Phase 2 (`0.3.0`): Real translation network pipeline, bilingual `renderText` write-back & async refresh loop, DashScope thinking parameter support — verified on device.
  - **Phase 3 (`0.4.0`)**: Formal native-styled Settings UI (`PolyglotSettingsScreen`), 34 bundled vector icons + dynamic entry subtitle, player toolbar quick-toggle button (with graceful fallback to long-press CC), 0.4.3 JSON config import/export (paste + file picker, atomic commit, secret export warning), first-run onboarding dialog, and unconfigured-key silent short-circuit. Pending real-device verification; see `docs/PHASE3_REPORT.md`.

## Migrating Config from PolyglotYT 0.4.3 (Xposed)

1. In PolyglotYT 0.4.3 (Xposed), open **Settings → Export Config** (choose full export if you want to carry over API keys and presets).
2. Patch YouTube `21.35.448` with Official Morphe Patches + `patches-0.4.0.mpp`.
3. Open **YouTube Settings → PolyglotYT** (or long-press the CC button in the player).
4. In the first-run onboarding dialog (or **Settings → Import Config**), paste the JSON or tap **Choose File** to import your 0.4.3 `.json` backup. All 34 config fields and OpenAI presets apply immediately without restarting YouTube.

## Dual-Source Conflict Warning

This patch conflicts with the official Morphe **Captions** patch's bilingual subtitles feature. Disable bilingual subtitles in official Morphe Captions when patching with both sources.

## Build Commands

```bash
./gradlew clean :patches:buildAndroid :patches:generatePatchesList
```

Outputs:
- `patches/build/libs/patches-0.4.0.mpp`
- `patches-list.json`
