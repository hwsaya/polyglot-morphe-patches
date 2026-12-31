# PolyglotYT Morphe 代码清理分析报告（基于 `v0.4.2`，只分析不改代码）

> **发版前需优先关注的真问题（无数据丢失 / 无密钥泄露，但存在 1 项确定内存泄漏与 1 项主线程高频布局遍历）**
>
> - **【高优先 · 内存泄漏】设置页单例强引用已销毁 `LicenseActivity`**：`PolyglotSettingsScreen.kt:44-51` 在 `object PolyglotSettingsScreen` 上静态强持有 `activeListContainer`（`LinearLayout`）、`activeHeaderTitle`（`TextView`）与 `activeDialogs`（`SettingsDialogs` 内部闭包在 `:139` / `:143` 直接捕获 `activity`），而 `PolyglotSettingsHost.java` 未在 `onDestroy` 释放上述字段。用户每次关闭 PolyglotYT 设置页，被销毁的 `LicenseActivity` 及整棵 View 树会常驻内存直至下次重新打开设置页。
> - **【高优先 · 主线程性能】播放器主 Activity 的 `OnGlobalLayoutListener` 每次布局全树遍历**：`PlayerControlsController.java:62-66` 对每个 `Activity` 的 `decorView` 挂载永久 `OnGlobalLayoutListener`，YouTube 播放页（`WatchWhileActivity`）进度条、评论区、弹幕/控制栏每次布局都会触发 `tryBindInRoot(decor)`（`:140-158`），反复调用 `Resources.getIdentifier` + `decor.findViewById` 全树 DFS 查找 `player_subtitle_button` / `subtitle_button`；同时 `updateSettingsEntrySubtitleInRoot`（`:101-111`）每次都做字符串 `toLowerCase().contains("settings")`。虽不会崩溃，但属于主线程可感知的无谓开销。
> - **安全 / 数据完整性核查结论**：`ConfigTransfer.kt:238-245` 与 `:281` 在安全导出（`includeSecrets = false`）时完整省略 `microsoftApiKey`、`openAiApiKey` 及预设内 `apiKey`，导入时不会误清空已有密钥；`TranslationManager.kt:860-867` 与 `FileLogger.kt:31,174` 均对 `sk-*` 与 `Bearer *` 打码，**未发现密钥泄露或数据丢失隐患**。

---

## 0. 明确保留的故意设计（非屎坑，严禁清理）

以下 6 项设计均经过 Phase 0–3 实机验证，必须在后续清理中保持原样：

1. **`PlayerType` 反射现读 + 异步译文应用前二次校验**（`PlayerTypeReader.java:54-68`、`PlayerModeGuard.kt:14-26`、`CaptionPipeline.kt:82,202`）：12/29 实机已证明原生观察者报出的 `NONE` 会覆盖真实状态；现读不依赖双源加载顺序，异步回写前二次校验防止切离观看页后误渲染。
2. **指纹多点白名单 + 命中上下限 + 桥接幂等去重；单点严格唯一断言**（`CaptionFingerprintMatcher.kt`、`CaptionBridge.java:72-80,111-117,132-136`）：防止 YouTube 版本升级后静默挂错类或重复触发同一字幕帧。
3. **`LicenseActivity` 非破坏性劫持 + 全生命周期守卫**（`PolyglotCaptionPatch.kt:340-530`、`PolyglotSettingsHost.java:21-90`）：保障横竖屏旋转、返回键（含 Android 13+ 预测返回）与文件选择 `onActivityResult` 正常，同时完整放行 YouTube 原生开源许可页。
4. **零依赖官方 `sharedExtensionPatch` 运行时类**：`extensions/polyglot.mpe` 中 `app/morphe/extension/shared` 类数严格为 **`0`**（已静态 DEX 核验），彻底规避双源合并时的重复类冲突。
5. **保留 Gson + `SharedPreferences` + 中文多变体资源注入**（`ConfigManager.kt`、`PolyglotCaptionPatch.kt:279-330`）：稳定覆盖 `zh-Hans`、`zh-Hant-TW`、`zh-Hant-HK` 等全部中文变体。
6. **翻译失败分类与日志打码 + 未配 Key 静默保护 + 快捷面板异常降级**（`TranslationManager.kt:665-680,846-867`、`PlayerQuickPanel.kt:32-44`）。

---

## 1. Phase 2 屎坑清单（10 项）在 `v0.4.2` 的复核现状

| # | Phase 2 原始项 | `v0.4.2` 现状 | 证据（文件 + 行号） | 当前影响面 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | `util/HookStatus.kt`（LSP 死代码） | **已清** | Phase 3 已删除文件，全仓 0 引用 | 无 |
| 2 | `SettingsTree.kt` / `CustomSettingsNodes.kt` / `SettingsDialogs.kt` / `SettingsKeys.kt` 未消费 | **基本已清，留 1 处残余字段** | 已被 `PolyglotSettingsScreen.kt` 正式消费；仅 `SwitchSettingsNode.syncsScreenInPlace`（`SettingsTree.kt:59`、`CustomSettingsNodes.kt:471,546,606`）从未被读取（`PolyglotSettingsScreen.kt:356` 每次点击均直接 `syncScreen()`） | 极小（无害死字段） |
| 3 | `PlayerControlsStub.java` | **已清（演变为新热点）** | Phase 3 已删除并替换为 `PlayerControlsController.java`（288 行）；但 `OnGlobalLayoutListener` 全树扫描逻辑延续至今（见第 4 节） | 中（主线程布局高频扫描） |
| 4 | `OpenAICompatibleTranslator.kt:228` `JsonReader.isLenient` 弃用警告 | **仍在** | `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/translate/providers/OpenAICompatibleTranslator.kt:228` | 低（编译警告，未来 Gson 升级才破坏） |
| 5 | `CaptionPipeline.kt` 高频反射未缓存 `Field` | **仍在** | `CaptionPipeline.kt:79` → `hasInstanceFieldAssignableTo`（`:566-577`）；`:477,511,521,524` → `instanceFieldValues`（`:547-558`） | 中（主线程高频反射与临时 `ArrayList` 分配） |
| 6 | `CaptionBridge` 与 `PlayerModeGuard` 重复读 `PlayerType` 快照 | **仍在** | `CaptionBridge.java:94,121` 与 `PlayerModeGuard.kt:19`（同一字幕事件读 2 次） | 低-中（主线程多余反射 + View 兜底判断） |
| 7 | `onTimelineBuilt` 桥接层与核心层重复扫 `List` 字段 | **仍在** | `CaptionBridge.java:39-52` 先扫一遍 `getDeclaredFields()` 打日志，`CaptionPipeline.kt:477`（`extractTimelineCues`）再扫一遍 `declaredFields` 提取 cues | 低（每个视频/切轨触发 1 次，属于代码重复与冗余反射） |
| 8 | `TranslationScheduler.kt`（1,170 行）与 `TranslationManager.kt`（890 行）过重 | **仍在（计划发版后拆分）** | `TranslationScheduler.kt:1-1170`、`TranslationManager.kt:1-890` | 维护成本高；运行期稳定，按计划放发版后 |
| 9 | `PolyglotSettingsHost.java` 临时诊断壳过胖（423 行） | **已清** | Phase 3 已瘦身至 96 行纯桥接壳，渲染全部迁入 `PolyglotSettingsScreen.kt` | 无 |
| 10 | `PolyglotCaptionSpikePatch.kt` 命名带 `Spike` | **已清** | Phase 3 已正式更名为 `PolyglotCaptionPatch.kt`（`polyglotCaptionPatch` / `PolyglotYT Captions`），全仓 `Spike` 0 匹配 | 无 |

---

## 2. 性能热点深度分析

### 热点 A：`CaptionPipeline.kt` 高频反射未缓存 `Field` / 类判定

- **证据链**：
  - `CaptionPipeline.kt:79`：每次进入 `onCaptionRenderText`（主线程）都调用 `view.javaClass.hasInstanceFieldAssignableTo(Editable::class.java)`（`:566-577`），顺着 `View` 继承链（YouTube 字幕自定义 View 通常 5–7 层继承，到 `View`/`Object`）逐层调用 `clazz.declaredFields`（JVM 每次返回新克隆数组）。
  - `CaptionPipeline.kt:510-526`（`toCaptionCue()`）：对 Overlay 中每条 item，**单条 item 内连续调用 3 次 `instanceFieldValues()`**（`:511` 找 `CharSequence`、`:521` 调 `firstInstanceFieldValue<Long>()`、`:524` 调 `firstInstanceFieldValue<Int>()`），每次都遍历完整继承链反射取值并分配新 `ArrayList`！
  - `CaptionLanguageState.kt:226`：切轨时也遍历 `clazz.declaredFields` 无缓存（低频，切轨/切视频触发）。
- **调用频率估计**：
  - `onCaptionRenderText`：正常播放每 1–3 秒 1 次，滚动/逐词自动字幕（ASR）可达 **2–5 次/秒**，全在主线程。
  - `onCaptionOverlayUpdate` → `toCaptionCue`：每次字幕刷新 1–4 个 item，每条 item 触发 3 次全字段反射 = **3–12 次全反射/秒**（ASR 场景）。
- **优化方案**：
  - 用 `ConcurrentHashMap<Class<*>, Boolean>` 缓存 `Editable` 字段判定结果（`editableFieldClassCache`）。
  - 用 `ConcurrentHashMap<Class<*>, List<Field>>` 缓存类继承链上所有已设 `isAccessible = true` 的非静态 `Field` 列表（`instanceFieldsCache`）。
  - `toCaptionCue()` 改为单次读取 `val values = instanceFieldValues()` 后在同一列表上提取 `CharSequence`、`Long`、`Int`，立刻把反射读次数砍掉 2/3。
- **预期收益**：主线程字幕渲染热路径消除 95%+ 反射元数据扫描与临时数组/集合分配。
- **回归风险**：**极低**（类的字段结构在进程生命周期内不可变，缓存结果与每次遍历 100% 等价）。

### 热点 B：`CaptionBridge` 与 `PlayerModeGuard` 重复读 `PlayerType` 快照

- **证据链**：
  - `CaptionBridge.java:87` 调用 `CaptionPipeline.onCaptionRenderText` → `CaptionPipeline.kt:82` 调 `PlayerModeGuard.isTranslationAllowed(view, "render")` → `PlayerModeGuard.kt:19` 第 1 次调 `PlayerTypeReader.readSnapshot(view)`。
  - 返回后 `CaptionBridge.java:94` 在 `if (shouldLog)` 中第 2 次调 `PlayerTypeReader.readSnapshot(view)` 仅用于打日志。
  - `CaptionBridge.java:121`（`onCaptionOverlayUpdate`）与 `CaptionPipeline.kt:189`（内部 `PlayerModeGuard`）同样重复读取 2 次。
- **调用频率估计**：与字幕变化同频（1–5 次/秒，主线程）。
- **优化方案**：保留 `PlayerTypeReader.readSnapshot(view)` 现读语义不变，仅让 `CaptionBridge` 将单次读取的 `PlayerTypeReader.Snapshot`（或在 `PlayerModeGuard` 中接受可选预读 `snapshot` 参数）透传给 `CaptionPipeline`；异步回写路径（`async_apply`）继续独立现读，绝不复用旧快照。
- **预期收益**：字幕事件内 `PlayerType` 反射调用直接减半，且日志记录的状态与守卫实际判定状态严格为同一瞬间快照（消除极小概率的日志与判定时间差）。
- **回归风险**：**极低**（不改变任何判定条件，不缓存跨事件状态）。

### 热点 C：`onTimelineBuilt` 重复扫描 `List` 字段

- **证据链**：`CaptionBridge.java:39-52` 遍历 `timeline.getClass().getDeclaredFields()` 仅为了拼 `lists=[a=120,b=120,c=120]` 日志；随后 `:58` 调用 `CaptionPipeline.onTimelineBuilt(timeline)` → `:477` 再通过 `instanceFieldValues()` 全继承链反射扫描提取 `List` 字段。
- **调用频率估计**：低频（每个视频或切字幕轨触发 1–2 次）。
- **优化方案**：删除 `CaptionBridge.java:36-56` 的重复反射循环，由 `CaptionPipeline.onTimelineBuilt` 提取完 cues 后统一输出一条简洁日志（同时把残留的 `[Phase2][Timeline]` 前缀改为 `[Polyglot][Timeline]`）。
- **预期收益**：消除重复反射与重复日志（目前一次 timeline 会连打 `CaptionBridge` 和 `CaptionPipeline` 两条 `[Timeline]` 日志）。
- **回归风险**：**极低**。

---

## 3. 可读性与结构评估：发版前安全小步 vs 发版后大拆分

| 文件 | 行数 | 当前职责分析 | 建议归类 |
| :--- | :--- | :--- | :--- |
| `TranslationScheduler.kt` | 1,170 | 混杂 5 块核心状态机：时间轴分块规划（`:788-886`）、Seek/突发防抖（`:620-748`）、语言检测与跳过判定（`:536-618,1118-1170`）、窗口调度与派发（`:888-1006`）、Cue 模糊/时间检索（`:1007-1096`）。 | **发版后大拆分**（拆为 `ChunkPlanner`、`SeekDebouncer`、`CueLocator`、`LanguageGate`）。**发版前仅可做 1 个安全小步**：删掉从未被调用的死方法 `onAppBackgroundChanged`（`:492`）与 `onPlayerModeChanged`（`:502`）。 |
| `TranslationManager.kt` | 890 | 混杂：并发/取消/连接注册（`:62-106`）、批量自适应缩容状态机（`:108-230`）、批量/单行翻译执行与重试（`:232-837`）、错误分类与脱敏（`:846-888`）。 | **发版后大拆分**（拆出 `BatchAdaptiveController` 与 `ErrorClassifier`）。**发版前仅做安全小步**：清理残留的 `[Phase2]` 日志前缀（`:669,730,739`）与不再需要的 `translationStubMode` 分支（见第 4 节）。 |
| `SettingsDialogs.kt` | 756 | 聚合了 6 类弹窗：通用单选/文本弹窗、OpenAI 预设 CRUD 弹窗、配置导入/导出弹窗、缓存/日志清理弹窗、Token 统计弹窗、连通性测试弹窗。 | **发版前保持不动**（刚完成 fix2 弹窗重构）；发版后可按功能拆出 `PresetDialogs.kt` 与 `TransferDialogs.kt`。 |
| `PolyglotSettingsScreen.kt` | 471 | 职责清晰（单一设置页渲染器 + 导航栈 + 首次引导 + SAF 导入回调），但用 `object` 静态强持有 View 引用导致 Activity 泄漏。 | **发版前必清小步**：补充 `PolyglotSettingsHost.onDestroy` 回调释放静态 View/Dialogs 引用；其余结构良好无需大拆。 |
| `PlayerQuickPanel.kt` | 396 | 职责单一清晰（播放器长按深色快捷面板 + 目标语言单选器），与 `PolyglotSettingsScreen` 有少量 `dp()` / `selectableItemBackground` 样式辅助重复。 | **无需大拆**；发版后如继续扩展 UI 可抽轻量 `UiMetrics` 工具。 |
| `PolyglotSettingsHost.java` | 96 | 极简静态桥接壳，职责非常干净。 | 仅需补 `onDestroy(Activity)` 桥接一行即可，保持现状。 |

---

## 4. Phase 3 及历史新增代码里的新发现（重复 / 死代码 / 隐患）

1. **【隐患 · 内存泄漏】`PolyglotSettingsScreen` 静态强引用未释放**
   - **证据**：`PolyglotSettingsScreen.kt:44-51`（`activeListContainer`、`activeHeaderTitle`、`activeDialogs`）在 `attach()`（`:114,128,138`）赋值后无清理路径；`PolyglotCaptionPatch.kt:106` 已对 `LicenseActivity.onDestroy` 做了守卫，但 `PolyglotSettingsHost.java` 未在 `onDestroy` 时通知 `PolyglotSettingsScreen.detach(activity)`。
   - **修法**：在 `PolyglotSettingsHost` 增加 `onDestroy(Activity)` 并在 `PolyglotCaptionPatch.kt` 的 `onDestroy` 守卫分支调用 `PolyglotSettingsScreen.detach(activity)`，比对 `activeActivityRef?.get() === activity` 后将三个强引用置 `null`（不影响横竖屏旋转时新旧实例交接）。
2. **【性能隐患】`PlayerControlsController.java` 的 `OnGlobalLayoutListener` 过度触发**
   - **证据**：`PlayerControlsController.java:62-66` 每次全局布局无节流地执行 `tryBindInRoot(decor)`（`:140-158`）与 `updateSettingsEntrySubtitleInRoot(decor)`（`:101-111`）；且 `context.getResources().getIdentifier(name, "id", pkg)` 每次都查字符串表未缓存 `resId`；`CaptionBridge.java:82,118` 在每次字幕文本变化/Overlay 更新时又额外调用 `PlayerControlsController.tryAttachFromAnyView(view)`。
   - **修法**：缓存两个字幕按钮的 `resId`（进程内不变）；在 `OnGlobalLayoutListener` 内增加轻量防抖/节流（如 300ms 间隔或发现 CC 按钮且同级开关已挂载且处于 `isAttachedToWindow` 时直接 O(1) 短路返回）；`updateSettingsEntrySubtitleInRoot` 仅对 `Activity` 类名匹配设置页的实例注册/检查，不在播放页每次布局做字符串匹配。
3. **【死代码 / Phase 2 调试残余】**
   - `ConfigManager.kt:59`（`phase2_translation_stub_mode`）、`PolyglotCore.kt:32-33,69,118`、`TranslationManager.kt:665-672`：Phase 2 的翻译桩开关已无 UI 入口，恒为 `false`，属于死分支。
   - `CaptionPipeline.kt:62,202` 与 `TranslationManager.kt:669,730,739`：仍残留 `[Phase2]` 日志前缀，与 `CaptionBridge.java` 已统一的 `[Polyglot]` 前缀不一致。
   - 零调用诊断方法：`CaptionBridge.java:149`（`getDiagnosticCounters`）、`:157`（`getLastRenderSummary`）、`PolyglotRuntime.java:119`（`getInitSource`）、`:127`（`getInitCallCount`）、`PolyglotCore.kt:108`（`getConfigSummary`）、`:122`（`getTokenUsageSummary`）——均为 Phase 0.5/2 临时诊断面板的残余，Phase 3 切正式设置页后已无任何调用方。
   - `TranslationScheduler.kt:492`（`onAppBackgroundChanged`）与 `:502`（`onPlayerModeChanged`）：0.4.3 Xposed 遗留方法，Morphe 下无任何调用方。
   - `SettingsTree.kt:59`（`SwitchSettingsNode.syncsScreenInPlace`）及 `CustomSettingsNodes.kt:471,546,606`：从未被 `PolyglotSettingsScreen` 读取。
4. **【轻微逻辑瑕疵】`ConfigTransfer.kt:432` 空导入顺序**
   - **证据**：`ConfigTransfer.kt:396-433` 先执行 `cfg.commitBatch { ... }`，再判断 `require(applied > 0)`；若传入 `{}` 会多做一次空 `SharedPreferences.commit()` 后再报错。无数据损坏风险，但可顺手将校验提到 `commitBatch` 前（或统计非空字段数）。
5. **【编译弃用警告（共 7 条，均为无害 API 弃用）】**
   - `OpenAICompatibleTranslator.kt:228`：`JsonReader.isLenient = true` → 可改为 `Strictness.LENIENT`。
   - `PolyglotSettingsScreen.kt:65-66`：`window.statusBarColor` / `navigationBarColor`（Android 15+ 弃用，但 API 29–34 仍需生效，可加 `@Suppress("DEPRECATION")` 或按 SDK 判断）。
   - `SettingsDialogs.kt:95,343,374,516`：`SOFT_INPUT_ADJUST_RESIZE`（API 30+ 标记弃用，但对 Dialog 窗口避让键盘在各厂商 ROM 仍最稳妥，建议保留并加 `@Suppress("DEPRECATION")`）。

---

## 5. `v0.4.2` 现状三层架构图与重耦合边

```mermaid
flowchart TB
    subgraph PatchLayer["Patch Layer (patches/)"]
        P1["PolyglotContextPatch<br/>Manifest 主 Activity onCreate 注入"]
        P2["CaptionFingerprintMatcher<br/>4 组字幕指纹 + 上下限断言"]
        P3["PolyglotCaptionPatch (PolyglotYT Captions)<br/>4 组字节码 Hook + 34 矢量图标<br/>+ values/zh/zh-rCN/繁体变体注入<br/>+ XML 设置入口 + LicenseActivity 守卫"]
        P2 --> P3
        P1 -.dependsOn.-> P3
    end

    subgraph BridgeLayer["Extension Bridge Layer (icu.nullptr.polyglot.extension)"]
        B1["PolyglotRuntime<br/>初始化入口 + ActivityLifecycleCallbacks"]
        B2["CaptionBridge<br/>4 组字幕回调 + 幂等去重 + 双语返回值"]
        B3["PlayerTypeReader<br/>反射现读 PlayerType + View/PiP 兜底"]
        B4["PolyglotSettingsHost<br/>LicenseActivity 极简生命周期转发壳 (96行)"]
        B5["PlayerControlsController<br/>CC 长按/同级开关注入 + 入口副标题刷新"]
    end

    subgraph CoreLayer["Core Layer (icu.nullptr.polyglot.*)"]
        C1["core/<br/>PolyglotCore, ConfigManager(SP),<br/>FileManager, PolyglotResources"]
        C2["captions/<br/>CaptionPipeline(586行), TranslationScheduler(1170行),<br/>CaptionSession, PlayerModeGuard, BilingualFormatter"]
        C3["translate/<br/>TranslationManager(890行), TranslationCache(SQLite),<br/>TokenUsageTracker(SP), OpenAI/Microsoft/Google"]
        C4["settings/<br/>PolyglotSettingsScreen(471行), SettingsDialogs(756行),<br/>PlayerQuickPanel(396行), ConfigTransfer(505行),<br/>SettingsTree + CustomSettingsNodes"]
    end

    P1 --> B1
    P3 --> B2
    P3 --> B4
    B1 --> C1
    B1 --> B5
    B2 ==>|热点1: 字幕高频调用| C2
    B2 -.冗余读快照.-> B3
    B2 --> B5
    B4 --> C4
    B5 --> C4
    B5 --> C1
    B5 --> C2
    C2 ==>|核心耦合边: 调度↔网络| C3
    C2 --> B3
    C2 --> C1
    C3 --> C1
    C4 ==>|双向依赖: 面板/设置刷新按钮| B5
    C4 --> C1
    C4 --> C2
    C4 --> C3
```

**耦合最重的 3 条边**：
1. **`CaptionPipeline` / `TranslationScheduler` ↔ `TranslationManager`（核心层内部）**：回调闭包、generation 取消令牌、自适应批量缩容紧密交织，也是发版后大拆分的主要对象。
2. **`PlayerControlsController`（Bridge）↔ `PolyglotSettingsScreen` / `PlayerQuickPanel`（Core/settings）**：双向交叉依赖——Bridge 调用 `PlayerQuickPanel.show()`，而 `PolyglotSettingsScreen.syncScreen()` 与 `PlayerQuickPanel` 又反向回调 `PlayerControlsController.refreshToggleVisuals()`。运行期无环初始化问题，但跨层边界略显交叉，发版后可通过观察者回调解耦。
3. **`CaptionBridge`（Bridge）→ `PlayerTypeReader`（Bridge）与 `PlayerModeGuard`（Core）**：同一事件内两处各自现读快照，在发版前通过透传快照即可解耦冗余调用。

---

## 6. 清理排期建议（按「风险 × 收益」分三批）

### 第一批：发版前必清（低风险、高收益，直接消除内存泄漏与主线程热点）

| 序号 | 清理项 | 风险 | 收益 | 工作量 | 真机回归验证方法（测什么 / 看什么日志） |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | **`PolyglotSettingsScreen` 释放静态强引用**（`PolyglotSettingsHost.onDestroy` → `detach(activity)`） | 低 | 高（消除 Activity 泄漏） | 0.5h | 连续开关设置页 5 次 + 子页内旋转屏幕，确认不崩且子页栈正常；`logcat -s PolyglotMorphe` 观察无 `NullPointerException` 或异常重建。 |
| 2 | **`CaptionPipeline` 反射缓存 + `toCaptionCue` 合并单次扫描**（`editableFieldClassCache` + `instanceFieldsCache`） | 低 | 高（主线程字幕热路径减反射 95%+） | 0.5h | 播放带时间轴字幕与自动生成滚动字幕（ASR）各 1 个视频，快进/切轨/开关字幕，确认双语渲染与居中样式完全一致，`logcat` 无 `Unable to refresh visible caption`。 |
| 3 | **`PlayerControlsController` 布局监听节流 + `resId` 缓存**（播放页避免每次全局布局全树 DFS） | 低 | 高（降低播放页 UI 线程开销） | 0.5h | 竖屏/全屏横屏切换、拖进度条、上下滑评论区，确认 CC 旁 Polyglot 按钮正常出现且不重复注入；进出 YouTube 设置页确认入口副标题仍动态刷新。 |
| 4 | **合并 `CaptionBridge` 与 `PlayerModeGuard` 重复读 `PlayerType` + 移除 `onTimelineBuilt` 重复扫描** | 低 | 中-高（快照减半 + 日志与判定严格一致） | 0.5h | 切信息流预览 / 迷你播放器 / 画中画 / 全屏观看页，核对 `logcat -s PolyglotMorphe` 中 `PlayerModeGuard` 拦截与 `[Polyglot][Timeline]` 单条日志输出正常。 |

### 第二批：发版前可选（极低风险、纯代码整洁度收益）

| 序号 | 清理项 | 风险 | 收益 | 工作量 | 真机回归验证方法 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 5 | **清理 Phase 2 死代码与日志前缀**（移除 `translationStubMode` 死分支、6 个零调用诊断 getter、`TranslationScheduler` 2 个零调用方法、`syncsScreenInPlace` 死字段、统一 `[Phase2]` → `[Polyglot]`） | 极低 | 中（瘦身 DEX、日志口径统一） | 0.5h | 完整跑一遍设置页 + 双语翻译 + Token 统计，`logcat` 确认全部日志统一 `[Polyglot]` 且无 `[Phase2]` 残余。 |
| 6 | **消除 `OpenAICompatibleTranslator.kt:228` `isLenient` 弃用警告**（改为 `Strictness.LENIENT`）+ 修正 `ConfigTransfer.kt:432` 空导入校验顺序 | 极低 | 低-中（零不必要告警、空 `{}` 不再空 commit） | 0.25h | 用 OpenAI 兼容端点跑真实翻译；导入 `{}` 与合法 JSON 验证提示与落盘正常。 |

### 第三批：发版后（Phase 4 之后单独规划，中风险结构重构）

| 序号 | 清理项 | 风险 | 收益 | 工作量 | 回归验证方法 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 7 | **拆分 `TranslationScheduler.kt`（1,170 行）** 为 `ChunkPlanner`、`SeekDebouncer`、`CueLocator`、`LanguageGate` | 中 | 高（显著提升核心调度可读性与可测性） | 3–4h | 建议先补 JVM 单元测试覆盖分块、Seek 防抖、语言跳过，再真机回归长视频/ASR/切轨/频繁拖动。 |
| 8 | **拆分 `TranslationManager.kt`（890 行）** 为 `BatchAdaptiveController`、`ErrorClassifier` 与请求执行器 | 中 | 高（隔离自适应缩容状态机与 HTTP 执行） | 2–3h | 模拟断网、错误 Key、批量部分对齐失败场景，核对降级日志分类与单行回退闭环。 |
| 9 | **拆分 `SettingsDialogs.kt`（756 行）并解耦 `PlayerControlsController` ↔ `settings/` 双向依赖** | 低-中 | 中（模块边界清晰，消除 Bridge↔Core 双向引用） | 1.5–2h | 真机遍历预设 CRUD、导入导出、快捷面板开关与设置页同步。 |
