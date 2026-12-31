# PolyglotYT-Morphe 清理报告（v0.4.3）

本次清理严格按 `PolyglotYT-Morphe-cleanup-brief.md` 执行 Batch 1（高优先级）与 Batch 2（中优先级）全部 6 项改造，不涉及 Batch 3 大文件拆分、Phase 4 CI/签名流程或 `21.35.448` 之外的版本兼容变更。

## 1. 逐项修改与防回归护栏对照

### 任务 1：`PolyglotSettingsScreen` 静态强引用释放与生命周期收口
- **修改文件**：
  - `patches/src/main/kotlin/icu/nullptr/polyglot/patches/youtube/PolyglotCaptionPatch.kt`
  - `extensions/polyglot/src/main/java/icu/nullptr/polyglot/extension/PolyglotSettingsHost.java`
  - `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/settings/PolyglotSettingsScreen.kt`
  - `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/settings/SettingsDialogs.kt`
- **护栏落实**：
  - **护栏 1.1（只守 Polyglot 分支）**：`PolyglotCaptionPatch.ensureOnDestroyHook` 无论目标 APK 是否覆写 `LicenseActivity.onDestroy()`，均先经 `PolyglotSettingsHost.shouldGuardLifecycle(p0, "onDestroy")` 守卫；仅在 Polyglot 设置分支调用 `PolyglotSettingsHost.onDestroy(p0)`，原生“开源许可”分支直接透传 `super.onDestroy()`。`PolyglotSettingsHost.onDestroy` 内部亦以 `shouldInterceptSilent` 二次守卫。
  - **护栏 1.2（旋转 vs 真正退出、实例身份守卫）**：`PolyglotSettingsScreen.detach(activity)` 保证在主线程执行，校验 `activeActivityRef?.get() !== activity` 防止旧实例销毁误清新建实例状态；安全 `dismiss` 引导弹窗与 `SettingsDialogs` 活动弹窗，注销 API 33+ `OnBackInvokedCallback`，清空 `activeDialogs` / `activeListContainer` / `activeHeaderTitle` / `activeActivityRef`；仅在 `!activity.isChangingConfigurations && activity.isFinishing` 时清空 `screenKeyStack` 与 `onboardingShownInSession`，屏幕旋转保留页面栈。
  - **护栏 1.3（异步回调存活校验）**：`SettingsDialogs` 统一通过 `showTracked` 追踪活动对话框并暴露 `dismissActiveDialog()`；连通性测试、配置导出、日志导出及导入回调回到主线程前均校验 `isContextAlive(baseContext())`（`!isFinishing && !isDestroyed`），`PolyglotSettingsScreen.onActivityResult` 与 `handleBackPressed` 同步做存活校验，避免 `WindowManager$BadTokenException`。

### 任务 2：`CaptionPipeline` 热路径反射缓存与 `toCaptionCue` 合并
- **新增 / 修改文件**：
  - 新增 `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/captions/ReflectionFieldCache.kt`
  - `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/captions/CaptionPipeline.kt`
  - `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/captions/CaptionLanguageState.kt`
- **护栏落实**：
  - **护栏 2.1（兼容 minSdk 29 与 `Editable` 专用缓存）**：使用 `ConcurrentHashMap<Class<*>, ...>` 而非 API 34+ 的 `ClassValue`；`hasEditableInstanceField` 固定缓存 `Editable::class.java` 判定。
  - **护栏 2.2（反射顺序与单字段容错）**：`getInstanceFields` 沿 `clazz -> superclass` 顺序收集非 `static` 字段，按原 `declaredFields` 顺序排列，逐字段 `runCatching { field.isAccessible = true }` 容错，返回不可变 `List<Field>`。
  - **护栏 2.3（单次取值与共用缓存）**：`CaptionPipeline.toCaptionCue()` 合并为单次 `ReflectionFieldCache.instanceFieldValues(this)` 后分别提取 `CharSequence`、`Long`、`Int`；`CaptionLanguageState.instanceStringValues()` 直接复用 `ReflectionFieldCache.instanceStringValues(this)`。

### 任务 3：`PlayerControlsController` 节流、资源 ID 缓存与设置入口副标题保活
- **修改文件**：
  - `extensions/polyglot/src/main/java/icu/nullptr/polyglot/extension/PlayerControlsController.java`
  - `extensions/polyglot/src/main/java/icu/nullptr/polyglot/extension/PolyglotRuntime.java`
- **护栏落实**：
  - **护栏 3.1（`-1` 哨兵与宿主 `ApplicationContext`）**：`cachedCcResId` / `cachedSettingsTitleResId` 以 `-1` 表示未解析，`0` 表示已解析但不存在；仅通过 `PolyglotRuntime.getAppContext()` 解析，不缓存瞬时 Activity `Context`。
  - **护栏 3.2（精确 O(1) 命中判定）**：仅当 `ccRef` 存活、已挂载且 `isShown()`，且 `toggleRef` 存活、已挂载且 `toggle.getParent() == cc.getParent()` 时直接短路跳过整树扫描；任一条件不满足则走扫描流程。
  - **护栏 3.3（300ms 冷却 + 尾触发补偿 + 销毁清理）**：按 Activity 维度在 `WeakHashMap<Activity, ActivityBindState>` 中维护冷却时间戳与 `pendingScan`；冷却期内收到请求时仅挂载一次延时补偿扫描，并在 `PolyglotRuntime.onActivityDestroyed` 调用 `PlayerControlsController.onActivityDestroyed(activity)` 移除回调与状态；`tryAttachFromAnyView` 统一走同一节流状态机。
  - **护栏 3.4（设置入口副标题更新不受按钮短路影响）**：`refreshSettingsEntrySubtitle` 独立于播放器按钮短路逻辑，并在 `onActivityResumed` 主动触发一次 `post` 刷新，不依赖视图树变化。

### 任务 4：`PlayerType` 单次快照读取与 `onTimelineBuilt` 去重
- **修改文件**：
  - `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/captions/PlayerModeGuard.kt`
  - `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/captions/CaptionPipeline.kt`
  - `extensions/polyglot/src/main/java/icu/nullptr/polyglot/extension/CaptionBridge.java`
- **护栏落实**：
  - **护栏 4.1（不向后传外部快照）**：未在 `PlayerModeGuard` 或 `CaptionPipeline` 增加外部 `Snapshot` 透传参数；`CaptionPipeline.onCaptionRenderTextWithSummary` 与 `onCaptionOverlayUpdateWithSummary` 在通过前置早退后于内部单次调用 `PlayerModeGuard.evaluate(view, source)`，并将 `snapshotSummary` 返回给 `CaptionBridge` 打日志。`async_apply` 与 `style_reapply` 路径仍各自实时读取 `PlayerModeGuard.isTranslationAllowed`。
  - **护栏 4.2（单次字段扫描与异常诊断保留）**：移除 `CaptionBridge.onTimelineBuilt` 中的重复 `getDeclaredFields()` 循环；`CaptionPipeline.inspectTimeline` 复用 `ReflectionFieldCache.getInstanceFields` 单次扫描，仅在提取为空、抛异常或候选列表长度歧义时输出 `[Polyglot][Timeline] diag ... lists=[...]` 诊断日志，唯一正常提取时仅输出一行 `[Polyglot][Timeline]` 日志。

### 任务 5：死代码、冗余诊断 getter 与 `[Phase2]` 日志前缀清理
- **删除清单**：
  - `ConfigManager.translationStubMode`（及 `PolyglotCore.translationStubMode`、`TranslationManager` 中 stub 分支；`ConfigTransfer` 导入时自动忽略未知键，向后兼容）
  - `SwitchSettingsNode.syncsScreenInPlace` 及 `CustomSettingsNodes.kt` 中 3 处赋值
  - 6 个零调用诊断 getter：
    - `CaptionBridge.getDiagnosticCounters()`
    - `CaptionBridge.getLastRenderSummary()`
    - `PolyglotRuntime.getInitSource()`
    - `PolyglotRuntime.getInitCallCount()`
    - `PolyglotCore.getConfigSummary()`
    - `PolyglotCore.getTokenUsageSummary()`
- **接入清单（按护栏 5.2 补接而非删除）**：
  - `TranslationScheduler.onAppBackgroundChanged(inBackground)`：在 `PolyglotRuntime` 维护 `STARTED_ACTIVITIES` 计数，于 `onActivityStarted`（`0 -> 1`）回调 `false`，于 `onActivityStopped`（`1 -> 0`）回调 `true`。
  - `TranslationScheduler.onPlayerModeChanged(false)`：在 `PlayerModeGuard.evaluate` 记录 `lastAllowed`，于 `true -> false` 切换时触发，及时中止退回 feed / miniplayer 后的后台预取。
- **日志前缀统一**：
  - `CaptionPipeline`、`TranslationManager` 中所有 `[Phase2]` 日志前缀统一替换为 `[Polyglot]`；不改动任何 `SharedPreferences` 持久化键名。

### 任务 6：Gson `Strictness.LENIENT` 与 `ConfigTransfer` 校验顺序修复
- **修改文件**：
  - `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/translate/providers/OpenAICompatibleTranslator.kt`：`isLenient = true` 替换为 `strictness = Strictness.LENIENT`。
  - `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/settings/ConfigTransfer.kt`：将 `require(applied > 0) { "No valid configuration fields found" }` 移入 `cfg.commitBatch { ... }` 末尾、位于 `editor.commit()` 之前，确保 `{}` 或 `{"unknown": 1}` 抛异常中止且不产生空提交。

---

## 2. 编译与产物静态审计（v0.4.3）

- **构建命令**：`./gradlew clean :patches:buildAndroid :patches:generatePatchesList --no-daemon`（`BUILD SUCCESSFUL`，Kotlin / Java 编译零警告）
- **产物校验**：
  - `patches-0.4.3.mpp`：大小 `439,144` 字节（`428.9 KB`），SHA-256：`2fdc72c8616ccc42139238d85049674d0bc35a2548bda3eb2f6bd6fd2b697ca2`
  - `extensions/polyglot.mpe`：大小 `762,956` 字节（`745.1 KB`）
  - DEX 类统计：总类数 `918`，`icu/nullptr/polyglot/*` 类数 `352`，**`app/morphe/extension/shared` 类数 `0`**
  - 关键资源：34 个 `polyglot_*.xml` 矢量图标、3 套多语言 `strings.xml`（`values` / `values-zh` / `values-zh-rCN`）
  - `patches-list.json`：版本 `0.4.3`，兼容目标严格锁定 YouTube `21.35.448`（`minSdk = 29`）
  - 清理校验：DEX 中已删除符号与 `[Phase2]` 字符串均为 `0` 命中；全部 49 个 Polyglot Kotlin/Java 源文件注释数为 `0`，无敏感密钥泄漏。

---

## 3. 未经真机验证清单（待实机回归）

本次构建仅完成静态编译与 DEX/资源审计，以下项目尚未在真机（YouTube `21.35.448` + Morphe Manager `2.13.0` + Official Morphe Patches `2.8.0`）上实测：

1. **设置页生命周期与旋转**：反复进入/退出 PolyglotYT 设置页、在子页面旋转横竖屏确认页面栈保留、退出后再进确认回到首页且无内存/窗口泄漏；打开原生“开源许可”页面确认完全不受影响。
2. **异步弹窗安全退出**：在连通性测试、配置导出或日志导出进行中立即按返回退出设置页，确认不发生 `WindowManager$BadTokenException` 崩溃。
3. **播放器按钮与设置入口副标题**：全屏/竖屏切换、视频切集、旋转屏幕后确认播放器内 Polyglot 开关按钮正常挂载、无重复按钮、点击生效；修改服务商或总开关返回 YouTube 设置主列表确认副标题即时更新。
4. **字幕翻译与后台/退回停止预取**：Watch 页正常翻译、双语显示与 `[Polyglot][Timeline]` 单行日志输出；切到后台或收起到 Miniplayer / 首页信息流后确认后台预取及时暂停且无残留翻译请求。
5. **配置导入空 JSON 校验**：向导入框输入 `{}` 或 `{"unknown": 1}`，确认提示失败且原有配置项未被清空或改写；导入有效配置正常生效。
