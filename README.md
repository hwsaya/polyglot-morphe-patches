# polyglot-morphe-patches

Standalone third-party Morphe patch source for migrating [PolyglotYT](https://github.com/hwsaya/PolyglotYT) (`0.4.3`, `bc4e93d`) to YouTube patched via Morphe.

## Verified Compatibility Matrix

Compatible YouTube version is strictly declared as **`21.35.448`** only (`minSdk = 29`). Dual-source patching with Official Morphe Patches requires enabling **Expert Mode** in Morphe Manager.

| Component | Verified Version | Notes |
| --- | --- | --- |
| Official Morphe Patches | `2.8.0` | Disable official Captions bilingual subtitles |
| PolyglotYT Patches | `0.4.3` | Standalone third-party source (`PolyglotYT Captions`) |
| YouTube | `21.35.448` | Only declared compatible version (`minSdk = 29`) |
| Morphe Manager | `2.13.0` | Enable **Expert Mode** for dual-source patching |
| Morphe Patcher | `2.9.2` | Bundled via `software.morphe.patches` `2.3.1` |

## Dual-Source Conflict Warning

This patch conflicts with the official Morphe **Captions** patch's bilingual subtitles feature. When patching with both Official Morphe Patches and PolyglotYT Patches:

1. Enable **Expert Mode** in Morphe Manager so multiple patch sources can be selected together.
2. Disable the **bilingual subtitles** option inside official Morphe **Captions** (or keep only PolyglotYT's bilingual subtitle translation enabled).

## Migrating Config from PolyglotYT 0.4.3 (Xposed)

PolyglotYT `0.4.3` (Xposed) JSON exports are directly importable without manual editing:

1. In PolyglotYT `0.4.3` (Xposed), open **Settings → Export Config** (choose full export if you want to carry over API keys and OpenAI presets).
2. Patch YouTube `21.35.448` with Official Morphe Patches `2.8.0` + PolyglotYT Patches `0.4.3`.
3. Open **YouTube Settings → PolyglotYT** (or long-press the **CC** button in the player).
4. In the first-run onboarding dialog (or **Diagnostics & tools → Import config**), paste the JSON or tap **Choose file** to import your `0.4.3` `.json` backup. All supported fields and OpenAI presets commit atomically and take effect immediately without restarting YouTube.

## Milestone Status

- **Phase 0 (`0.1.0`)**: Dual-source patching, 4 caption fingerprint groups, `PlayerType` reflection reading, CC long-press entry — verified on device.
- **Phase 0.5 (`0.1.1` / `0.1.2`)**: Static settings XML entry + non-destructive `LicenseActivity` hijacking with full lifecycle guards — verified on device.
- **Phase 1 (`0.2.0`)**: Core decoupling (`PolyglotCore`, `SharedPreferences` `ConfigManager` & `TokenUsageTracker`, `polyglot_`-prefixed strings, `CaptionPipeline`, `PlayerModeGuard`) — verified on device.
- **Phase 2 (`0.3.0`)**: Real translation network pipeline, bilingual `renderText` write-back & async refresh loop, DashScope thinking parameter support — verified on device.
- **Phase 3 (`0.4.0`–`0.4.2`)**: Native-styled Settings UI (`PolyglotSettingsScreen`), 34 bundled vector icons + dynamic entry subtitle, player toolbar quick-toggle button (with graceful fallback to long-press CC), 0.4.3 JSON config import/export, first-run onboarding dialog — verified on device.
- **Pre-Release Cleanup (`0.4.3`)**: Static strong-ref release & lifecycle guards, reflection field cache, `PlayerControlsController` throttling & subtitle refresh decoupling, `PlayerType` single-read & `onTimelineBuilt` deduplication, background/player-mode scheduler hooks, `Strictness.LENIENT`, atomic empty-JSON import guard — verified on device.

## Signing & Public Key Verification

`software.morphe.patches` (`2.3.1`) supports Ed25519 bundle signing via the `MORPHE_SIGNING_KEY` environment variable (configured in GitHub Actions Secrets) or a local `morphe-signing.key` (gitignored). When no signing key is present, builds complete cleanly unsigned.

Once release signing is enabled by the maintainer, the corresponding Ed25519 public key is published at `morphe-signing.pub` in the repository root and embedded into `patches-bundle.json` for Morphe Manager verification. See `docs/PHASE4_REPORT.md` for full key generation and Secrets setup steps.

## Local Build & Regression

```bash
./gradlew clean :patches:buildAndroid :patches:generatePatchesList
```

Outputs:
- `patches/build/libs/patches-0.4.3.mpp`
- `patches-list.json`

For upgrading target YouTube versions or validating a release candidate, use `docs/REGRESSION_CHECKLIST.md`.
