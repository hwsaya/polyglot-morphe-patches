# PolyglotYT Morphe 迁移 Phase 0.5 阶段报告（设置入口改进版 B 路）

## 1. 本阶段改动清单

- **移除 Manifest Activity 注入**：删除 `PolyglotCaptionSpikePatch.kt` 中 `AndroidManifest.xml` 的 `<activity>` 注入及已废弃的 `PolyglotSettingsActivity.java`。
- **静态 XML 设置页入口注入**：
  - 向 `res/values/strings.xml` 仅追加 `polyglot_settings_title` 与 `polyglot_settings_entry_title`（带 `polyglot_` 前缀，避免与官方 `morphe_` 冲突）。
  - 向 `res/xml/settings_fragment_cairo.xml`（采用与官方 Morphe 一致的 `PreferenceCategory` + `@layout/preference_group_title` / `@layout/preference_with_icon` 结构）及 `res/xml/settings_fragment.xml` 顶部插入 `polyglot_settings_entry`，`<intent>` 指向 `com.google.android.libraries.social.licenses.LicenseActivity` 且 `android:data="polyglot_settings_intent"`，`android:targetPackage` 从宿主 manifest 动态读取。断言至少命中其一（`>= 1`）。
- **非破坏性 `LicenseActivity.onCreate(Bundle)` 拦截**：
  - 精确匹配 `Lcom/google/android/libraries/social/licenses/LicenseActivity;->onCreate(Landroid/os/Bundle;)V`，严格唯一断言（`size == 1`）。
  - 动态读取 `LicenseActivity` 的字节码直接父类 `superclass`，仅在 `PolyglotSettingsHost.shouldIntercept(p0)` 返回 `true`（`data == "polyglot_settings_intent"` 或备用 extra `polyglot_settings_host == true`）时执行 `invoke-super { p0, p1 }, <superClass>->onCreate(Landroid/os/Bundle;)V` -> `PolyglotSettingsHost.attach(p0, p1)` -> `return-void`；否则原样放行至原生开源许可页。
- **双入口统一与旋转状态恢复**：
  - `PlayerControlsStub.openSettingsHost` 改为发出与设置页 XML 完全相同的 `LicenseActivity` + `data="polyglot_settings_intent"` Intent。
  - `PolyglotSettingsHost` 在内存静态槽位保存输入框草稿（并在重建时重新挂载纯 View 壳、恢复草稿、记录 `attach #N` 与 `recreated` 状态），适配 Root 挂载无法补写 `configChanges` 的旋转重建场景。
- **兼容版本与隔离约束**：`Compatibility.kt` 收窄为仅 YouTube `21.35.448`；保持零 `extensions/shared` 与零 `app/morphe/extension/shared` 类；四组字幕指纹与 `PlayerType` 反射逻辑未改动。

## 2. 编译与产物状态（已实测通过）

- 构建命令：`./gradlew clean :patches:buildAndroid :patches:generatePatchesList --no-daemon`（JDK 21 + Gradle 9.9.4 + Android Build-Tools 36.0.0）
- 通过任务：`:extensions:polyglot:minifyReleaseWithR8`、`:extensions:polyglot:syncExtension`、`:patches:desugarPatchesClasses`、`:patches:checkAndroidApi`（Android API 26 签名校验）、`:patches:buildAndroid`、`:patches:generatePatchesList`
- 产出补丁包：`patches-0.1.1.mpp`（186 KB，SHA-256 `7d6c528c82f6cfd42040bfc4b1b3709c38170efabcbc09005440f0a62a7ef74c`）
- 产物校验：内含 `classes.dex` 与 `extensions/polyglot.mpe`，`app/morphe/extension/shared` 及 `extensions/shared.mpe` 冲突数为 `0`；`patches-list.json` 目标版本仅 `21.35.448`。

## 3. 未验证项清单（均未实测，需 OnePlus 13T Root 挂载实机验证）

以下项目因沙盒无 YouTube `21.35.448` APK 与 Android 实机，**均未实测**：

1. **双源两种顺序实测**：「先官方 2.8.0 后 Polyglot 0.1.1」与「先 Polyglot 0.1.1 后官方 2.8.0」两种叠加顺序下，YouTube 设置页是否同时显示 Morphe 与 PolyglotYT 入口、官方设置是否仍正常打开。
2. **双入口打开与原生许可页放行**：点击设置页 PolyglotYT 入口、长按播放器 CC 按钮是否均能打开空壳设置页；打开 YouTube 原生开源许可页是否正常放行无误伤。
3. **`android:data="polyglot_settings_intent"` 传参实机验证**：Root 挂载下无法给 `LicenseActivity` 补加 `intent-filter` 的 `data` 声明，需实机确认传 `data` 字符串启动 `LicenseActivity` 不崩溃。若实测该设备或系统版本因未声明 `data` 崩溃，需将 `<intent>` 与 `PlayerControlsStub` 改为通过 `extra`（`polyglot_settings_host=true`）传参并同步移除 `data`（`PolyglotSettingsHost.shouldIntercept` 已预留 `extra` 分支）。
4. **单补 Polyglot 源验证**：不加官方 Morphe 源单独打补丁时，设置页入口可见且双入口均可打开。
5. **旋转重建与回归验证**：设置壳内输入文本并横竖屏旋转确认不崩、壳重新挂载且草稿恢复；核对 `adb logcat -s PolyglotMorphe` 中四组字幕指纹与 `PlayerType` 反射日志无回归。
