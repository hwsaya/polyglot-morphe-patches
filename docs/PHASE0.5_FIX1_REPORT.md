# PolyglotYT Morphe 迁移 Phase 0.5 fix1 阶段报告（旋转崩溃修复）

## 1. 根因与修复方案

- **崩溃根因**：`0.1.1` 仅对 `LicenseActivity.onCreate(Bundle)` 做了条件拦截，导致原 `LicenseActivity` 的视图字段（如 `TextView`）未初始化；横竖屏旋转重建时系统调用 `LicenseActivity.onSaveInstanceState(Bundle)`，访问空 `TextView` 触发 `NullPointerException`。
- **修复方式**：保留非破坏性拦截架构，对 `LicenseActivity` 的生命周期与回调覆写逐一注入条件守卫：
  - 宿主模式（`data == "polyglot_settings_intent"` 或 `polyglot_settings_host == true`）：通过 `PolyglotSettingsHost.shouldGuardLifecycle(Activity, String)` 命中并打印日志，直接 `invoke-super` 调用 `LicenseActivity` 直接父类实现后返回，跳过原方法体。
  - 非宿主模式（原生开源许可页）：原样放行，行为零变化。
  - `onOptionsItemSelected(MenuItem)` 在宿主模式下先由 `PolyglotSettingsHost.onOptionsItemSelected` 处理 `android.R.id.home` 关闭页面，未消费再转发 `super`。

## 2. `LicenseActivity` 生命周期审计与守卫清单

| 方法签名 | 断言策略 | 宿主模式处理 |
| :--- | :--- | :--- |
| `onCreate(Bundle)V` | 必选，严格 `size == 1` | `invoke-super` -> `PolyglotSettingsHost.attach` -> `return-void` |
| `onSaveInstanceState(Bundle)V` | 必选（已实测崩溃点），严格 `size == 1` | `invoke-super` -> `return-void` |
| `onSaveInstanceState(Bundle, PersistableBundle)V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onRestoreInstanceState(Bundle)V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onRestoreInstanceState(Bundle, PersistableBundle)V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onPostCreate(Bundle)V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onStart()V` / `onResume()V` / `onPostResume()V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onPause()V` / `onStop()V` / `onRestart()V` / `onDestroy()V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onBackPressed()V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onConfigurationChanged(Configuration)V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onNewIntent(Intent)V` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | `invoke-super` -> `return-void` |
| `onOptionsItemSelected(MenuItem)Z` | 可选，存在时 `size == 1`，缺失则跳过并记日志 | 优先处理 `android.R.id.home` 关闭，否则转发 `invoke-super` |

打补丁时还会通过 `[PolyglotYT] LicenseActivity (super=...) declared methods: [...]` 打印该类在 `21.35.448` 中的全部非构造方法清单，便于核对是否有其他残留回调。

## 3. 编译与产物状态（已实测通过）

- 构建命令：`./gradlew clean :patches:buildAndroid :patches:generatePatchesList --no-daemon`（JDK 21 + Gradle 9.9.4 + Android Build-Tools 36.0.0）
- 通过任务：`:extensions:polyglot:minifyReleaseWithR8`、`:extensions:polyglot:syncExtension`、`:patches:desugarPatchesClasses`、`:patches:checkAndroidApi`（Android API 26 签名校验）、`:patches:buildAndroid`、`:patches:generatePatchesList`
- 产出补丁包：`patches-0.1.2.mpp`（193 KB，SHA-256 `82f1c3f08cc76573646d7797a10b43eb9b0632ec946472bfd5d394b8c3d45e82`）
- 产物校验：内含 `classes.dex` 与 `extensions/polyglot.mpe`，`app/morphe/extension/shared` 及 `extensions/shared.mpe` 冲突数为 `0`；兼容目标保持仅 YouTube `21.35.448`。

## 4. 未验证项清单（均未实测，需 OnePlus 13T Root 挂载实机验收）

1. **设置壳旋转与草稿恢复**：输入文本后多次横竖屏旋转不崩溃、空壳重新挂载、草稿保留。
2. **双入口验证**：YouTube 设置页入口与长按 CC 按钮均可打开空壳页。
3. **原生开源许可页验证**：打开、旋转、返回均正常，无拦截误伤。
4. **日志与回归验证**：`adb logcat -s PolyglotMorphe` 输出 `Guarded LicenseActivity.onSaveInstanceState -> super` 等守卫日志；四组字幕指纹与 `PlayerType` 反射无回归。
5. **双源另一顺序与单补验证**：如 `0.1.1` 尚未测完「先 Polyglot 后官方」与单补 Polyglot 源，需在 `0.1.2` 一并实测。
