# PolyglotYT Morphe 迁移 Phase 0 尖峰验证报告

## 1. 工程与代码实现状态

- **独立仓骨架**：已基于 `MorpheApp/morphe-patches-template`（`software.morphe.patches` `2.3.1` / `morphe-patcher` `2.9.2`）构建独立源仓库，保留 CI (`release.yml` / `open_pull_request.yml`) 与 `PatchListGenerator.kt`，已移除 `extensions/shared` 与 `morphe-patches-library` 依赖，避免 `app.morphe.extension.shared.*` 在双源同补时与官方源发生重复类冲突。
- **独立 Context 初始化 (`PolyglotContextPatch.kt` + `PolyglotRuntime.java`)**：通过 `resourceXml("AndroidManifest.xml")` 解析 Launcher Activity（含 `activity-alias`）及 `WatchWhileActivity` / `Shell_HomeActivity`，沿继承链定位 `onCreate(Bundle)` 并在入口注入 `PolyglotRuntime.init(p0)`，以 `extendWith("extensions/polyglot.mpe")` 合并自有扩展。
- **4 组字幕指纹移植 (`CaptionFingerprintMatcher.kt` + `PolyglotCaptionSpikePatch.kt`)**：
  - 单点组（`addLineAnchor`、`timelineBuild`、`trackClass`）均加严格 `size == 1` 断言，不唯一即抛出 `PatchException`。
  - 多点组（`renderTextMethods`、`overlayUpdateMethods`、`trackStateMethods`）完整保留 `CaptionHook.kt` 的 `View` 继承链 + `Editable`/`SparseArray` 字段类型检查 + 二级排除白名单 + 命中数上限断言（`1..12` / `1..8`）；桥接层 `CaptionBridge.java` 按 `(View, text)` / `(View, items)` / `track` 实现幂等去重日志。
- **冲突声明**：官方 Morphe `Captions` 双语字幕冲突提示已写入补丁 `description` 与 `README.md`。
- **Manifest Activity 注入与 stub 入口 (`PolyglotSettingsActivity.java` + `PlayerControlsStub.java`)**：向 `AndroidManifest.xml` 声明 `exported="false"` 且配置 `configChanges` 的纯 View 空壳 Activity，通过 `ActivityLifecycleCallbacks` + `ViewTreeObserver` 绑定播放器 `player_subtitle_button` 长按显式 Intent 启动；Activity 内置 `EditText` 供实测键盘弹起与旋转稳定性。
- **PlayerType 反射现读 (`PlayerTypeReader.java`)**：在字幕渲染回调中反射调用 `app.morphe.extension.youtube.shared.PlayerType.getCurrent()`（缓存 `Method`），无官方源或反射失败时自动降级到 `FALLBACK_VIEW_TREE`（含 PiP 与视口宽度兜底），不挂原生观察者。

## 2. 编译与产物状态（已实测通过）

- 构建命令：`./gradlew :patches:buildAndroid :patches:generatePatchesList --no-daemon`（JDK 21 + Gradle 9.9.4 + Android Build-Tools 36.0.0）
- 通过任务：`:extensions:polyglot:minifyReleaseWithR8`、`:extensions:polyglot:syncExtension`、`:patches:desugarPatchesClasses`、`:patches:checkAndroidApi`（Android API 26 签名校验）、`:patches:buildAndroid`、`:patches:generatePatchesList`
- 产出补丁包：`patches-0.1.0.mpp`（181 KB，SHA-256 `aa81298b61cce1f61ac7d3b8135012483f77542fe7a3416f178335af8a1d2084`）
- 产物校验：内含 `classes.dex` 与 `extensions/polyglot.mpe`，`app/morphe/extension/shared` 及 `extensions/shared.mpe` 冲突数为 `0`。

## 3. 未验证项清单（均未实测，需真实 YouTube APK 与实机验证）

以下项目因沙盒环境不含 YouTube 原版 APK 与 Android 实机，**均未实测**：

1. **4 组指纹真实 APK 命中清单**：需在当前 Morphe 推荐版 YouTube (`21.35.448`) 上实际执行打补丁，核对单点组唯一命中、多点组无误伤，并将 patcher 日志中的类名与方法签名回填至 `docs/FINGERPRINT_AUDIT.md`。
2. **双源同补两种顺序实测**：需在 Morphe Manager 专家模式下分别实测「先官方源后 Polyglot 源」与「先 Polyglot 源后官方源」，确认无重复类冲突、指纹仍命中，以及官方 `Captions` 开/关两种状态下的实际表现，并将结论回填至 `README.md` 的已验证组合表。
3. **Manifest Activity 注入实机验证**：需在实机上验证双源同补后长按字幕按钮能否以显式 Intent 打开 `PolyglotSettingsActivity`，以及横竖屏旋转、软键盘弹起是否崩溃。若使用 Root Mount 安装方式，系统可能忽略修改后的 `AndroidManifest.xml`；如实测 Mount 模式或双源下 Manifest Activity 受阻，按决策 D1 切换退路方案（播放器内纯 View 弹窗页栈）。
4. **PlayerType 四状态实机读值**：需实测正式观看页 (`WATCH_WHILE_MAXIMIZED`)、小窗 (`WATCH_WHILE_MINIMIZED`)、信息流 (`INLINE_MINIMAL`)、全屏 (`WATCH_WHILE_FULLSCREEN`) 四种状态下的日志读值是否与实际一致，并单补 Polyglot 源验证无官方源时的降级路径不崩溃。
