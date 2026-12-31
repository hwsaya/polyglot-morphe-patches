# PolyglotYT Morphe Migration — Phase 2 Report (`v0.3.0`)

## 1. Build & Artifact Verification

- **Version**: `0.3.0`
- **Target Compatibility**: `com.google.android.youtube` `21.35.448` (`minSdk = 29`) only
- **Gradle Command**: `./gradlew clean :patches:buildAndroid :patches:generatePatchesList --no-daemon` — **BUILD SUCCESSFUL**
- **Artifact**: `patches/build/libs/patches-0.3.0.mpp` (`386 KB`)
- **SHA-256**: `d34cd5b1052e23664b9661e2cff5ce8d0a4af428202290875810ce2a630fe0e8`
- **Embedded Extension DEX (`extensions/polyglot.mpe`)**:
  - Size: `729,568` bytes (`dex\n035`)
  - `icu.nullptr.polyglot.*` descriptors: `306`
  - `com.google.gson.*` descriptors: `308`
  - `app.morphe.extension.shared.*` descriptors: **`0`**
  - `app.morphe.*` descriptors: **`0`**
  - Forbidden descriptors (`xposed` / `dexkit` / `mmkv` / `androidx.preference`): **`0`**
- **Dependency & Secret Leak Audits**:
  - `grep -rnE "libxposed|org\.luckypray\.dexkit|DexKit|com\.tencent\.mmkv|MMKV|androidx\.preference|app\.morphe\.extension\.shared" extensions/polyglot/src/` -> **0 matches**
  - Secret scan across `extensions/`, `patches/`, `docs/` -> **0 matches** (no plaintext API keys or personal configs).

## 2. Phase 2 端到端闭环链路说明

1. **关闭翻译桩**：`ConfigManager.translationStubMode` 默认值改为 `false`（持久化键 `phase2_translation_stub_mode`，保留调试开关）。`TranslationManager.submitTranslationJob` 在日志中明确区分 `[Phase2][Stub]` 与 `[Phase2][Real]`。
2. **双语渲染闭环**：
   - **Timeline 入队**：`PolyglotCaptionSpikePatch.hookTimelineBuild` 在 `RETURN_OBJECT` 处回调 `CaptionBridge.onTimelineBuilt` -> `CaptionPipeline.onTimelineBuilt` -> 提取 cues 索引至 `TranslationScheduler.onTimelineObserved`。
   - **RenderText 双语写回**：`hookRenderText` 在方法入口传递 `target.method.name` 并调用 `CaptionBridge.onCaptionRenderText(View, CharSequence, String): CharSequence`，将返回值通过 `move-result-object p1` 写回宿主方法参数；`CaptionPipeline.onCaptionRenderText` 完整对齐 0.4.3 的匹配优先级（`matched_cue` -> `exact_fallback` -> `containing_fallback` -> `passthrough`），并缓存渲染器 `Method` 供异步译文到达时通过 `refreshVisibleRenderers` 回写（带 `applyingTranslatedText` 防重入锁）。
   - **OverlayUpdate / TrackState 同步**：`CaptionBridge.onCaptionOverlayUpdate` 与 `onCaptionTrackState` 分别驱动无时间轴视频的流式补齐与切轨/切视频会话重置。
3. **播放模式守卫**：`PlayerModeGuard.isTranslationAllowed(view, source)` 每次现读 `PlayerTypeReader.readSnapshot(view)`；仅 `WATCH_WHILE_MAXIMIZED` / `WATCH_WHILE_FULLSCREEN` / `WATCH_WHILE_SLIDING_MAXIMIZED_FULLSCREEN` 允许发请求与渲染；异步译文回写前在主线程再次校验 `PlayerModeGuard.isTranslationAllowed(renderer, "async_apply")`，若已切离观看页则丢弃应用。
4. **失败降级与脱敏日志**：网络超时、断网、Key 缺失、HTTP 401/403/429/5xx 或批量对齐异常均不阻塞原文显示，`TranslationManager` 按 `API_KEY_MISSING` / `AUTH_ERROR` / `RATE_LIMIT` / `NETWORK_TIMEOUT` / `NETWORK_UNAVAILABLE` / `SERVER_ERROR` / `CLIENT_HTTP_ERROR` / `ALIGNMENT_ERROR` 分类记日志，并对 `Bearer ...` / `sk-...` 自动打码。
5. **最小端到端配置区与百炼 `qwen3.8-27b` 支持**：在 `PolyglotSettingsHost`（`LicenseActivity` 最小壳）内新增总开关、服务商选择（`google` / `microsoft` / `openai`）、目标语言、密码样式 API Key（本地 `SharedPreferences` 存储、不打日志）、Endpoint、模型名、Thinking 模式（`default` / `off` / `on`）与 `openAiThinkingOffParams` JSON 输入框；保持 0.4.3 默认 prompt / 温度 / 分块大小不变；Token 统计走 `TokenUsageTracker` 并在诊断区展示。
   - 脱敏请求示例（百炼 `qwen3.8-27b`，`openAiThinking = "off"`，`openAiThinkingOffParams = {"enable_thinking": false}`）：
     ```json
     {
       "model": "qwen3.8-27b",
       "messages": [
         {"role": "system", "content": "<0.4.3 system prompt>"},
         {"role": "user", "content": "<0.4.3 batch/single user prompt>"}
       ],
       "enable_thinking": false
     }
     ```
     Header: `Authorization: Bearer ***`

## 3. 现状架构图

```mermaid
flowchart TB
    subgraph PatchLayer["Patch Layer (patches/)"]
        P1["PolyglotContextPatch<br/>Application/Activity init hook"]
        P2["CaptionFingerprintMatcher<br/>4 组字幕指纹 + 命中数断言"]
        P3["PolyglotCaptionSpikePatch<br/>字节码注入 + polyglot_ 字符串注入<br/>+ XML 设置入口 + LicenseActivity 生命周期守卫"]
        P2 --> P3
        P1 -.dependsOn.-> P3
    end

    subgraph BridgeLayer["Extension Bridge Layer (icu.nullptr.polyglot.extension)"]
        B1["PolyglotRuntime<br/>宿主上下文与版本解析"]
        B2["CaptionBridge<br/>4 组 Hook 入口 / 日志限流 / 返回双语 CharSequence"]
        B3["PlayerTypeReader<br/>反射现读 Morphe PlayerType + View/PiP 兜底"]
        B4["PolyglotSettingsHost<br/>LicenseActivity 最小配置壳与诊断面板"]
        B5["PlayerControlsStub<br/>Phase 0 CC 长按探测桩"]
    end

    subgraph CoreLayer["Core Layer (icu.nullptr.polyglot.*)"]
        C1["core/<br/>PolyglotCore, ConfigManager(SP),<br/>FileManager, PolyglotResources"]
        C2["captions/<br/>CaptionPipeline, TranslationScheduler,<br/>CaptionSession, PlayerModeGuard,<br/>BilingualFormatter, CaptionLanguageState"]
        C3["translate/<br/>TranslationManager, TranslationCache(SQLite),<br/>TokenUsageTracker(SP),<br/>OpenAI / Microsoft / Google Providers"]
        C4["settings/ & util/<br/>ConfigTransfer, GlossaryManager, PromptSettings,<br/>SettingsTree(Phase 3), FileLogger, AlignDiag"]
    end

    P1 --> B1
    P3 --> B2
    P3 --> B4
    B1 --> C1
    B2 --> C2
    B2 --> B3
    B2 --> B5
    B4 --> C1
    B4 --> C2
    B4 --> B3
    C2 --> B3
    C2 --> C1
    C2 --> C3
    C3 --> C1
    C3 --> C4
```

## 4. 屎坑清单（仅审计记录，本阶段不修改）

### 4.1 明确保留的故意设计（非屎坑，不得清理）

| 模块 | 设计内容 | 保留依据 |
| :--- | :--- | :--- |
| `PlayerTypeReader.java` + `PlayerModeGuard.kt` | 字幕事件与异步回写前反射现读 `app.morphe.extension.youtube.shared.PlayerType.getCurrent()`，缺失时回退 View/PiP | 12/29 实机已证明原生观察者报出的 `NONE` 会覆盖真实状态；反射现读不依赖源加载顺序且开销极低 |
| `CaptionFingerprintMatcher.kt` | 4 组指纹完整移植 DexKit 约束 + 多点白名单 + 命中数上下限断言 | 防止 YouTube 混淆升级后静默挂错类；Phase 0/0.5/1 实机已验证稳定 |
| `PolyglotCaptionSpikePatch.kt` (`hookLicenseActivityLifecycle`) | 对 `LicenseActivity` 注入非破坏性 `onCreate` 及 `onSaveInstanceState` 等生命周期守卫 | Phase 0.5-fix1 实机修复了横竖屏旋转 `onSaveInstanceState` NPE，同时保留原生开源许可页 |

### 4.2 待清理清单

| # | 类别 | 位置 | 影响 | 建议修法 | 风险 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | LSP 遗留 | `extensions/polyglot/.../util/HookStatus.kt`（48 行） | 仍按 Xposed 运行时 Hook 计数模型存在，Morphe 静态补丁下无写入方，属于死代码 | 在 Phase 3 确认设置页不再展示旧 Hook 状态后移除，或改为展示补丁版本与核心初始化状态 | 低 |
| 2 | LSP 遗留 | `extensions/polyglot/.../settings/SettingsTree.kt`、`CustomSettingsNodes.kt`、`SettingsDialogs.kt`、`SettingsKeys.kt` | 仍未被 `PolyglotSettingsHost` 消费，且 `SettingsIcon` 保留了字符串占位名，增加约 1,400 行未激活代码 | Phase 3 正式设置 UI 接入时统一绑定图标与渲染器，清理不再需要的节点适配逻辑 | 中（需与 Phase 3 UI 方案同步） |
| 3 | LSP 遗留 | `extensions/polyglot/.../extension/PlayerControlsStub.java`（110 行） | 每次 `onResume` 与字幕首次渲染都会遍历 View 树找 CC 按钮，但当前主入口已是 XML + `LicenseActivity` | Phase 3 明确是否保留“长按 CC 快捷入口”；若不保留则删除，若保留则按 Activity 弱引用限频一次 | 低 |
| 4 | LSP 遗留 | `extensions/polyglot/.../translate/providers/OpenAICompatibleTranslator.kt:228` | Gson 2.15.0 下 `JsonReader.isLenient = true` 触发编译弃用警告 | 改为 `reader.strictness = Strictness.LENIENT` | 低 |
| 5 | 性能 | `extensions/polyglot/.../captions/CaptionPipeline.kt`（`hasInstanceFieldAssignableTo`、`instanceFieldValues`） | 高频主线程 `onCaptionRenderText` 每次都反射遍历 View 继承链全部字段判断 `Editable`；`extractTimelineCues` / `extractCueList` 每次全量扫描字段 | 按 `Class<?>` 缓存 `Boolean`（是否含 `Editable`）及已解析的 `Field` 列表（`ConcurrentHashMap`） | 低 |
| 6 | 性能 | `extensions/polyglot/.../extension/CaptionBridge.java` + `captions/PlayerModeGuard.kt` | 单次 `onCaptionRenderText` / `onCaptionOverlayUpdate` 内重复调用两次 `PlayerTypeReader.readSnapshot(view)`（桥接日志一次、守卫一次） | 由桥接层或 `CaptionPipeline` 统一读取一次并透传快照，减少冗余反射调用 | 低 |
| 7 | 性能 | `extensions/polyglot/.../extension/CaptionBridge.java:34-54` + `CaptionPipeline.kt:479` | `onTimelineBuilt` 中桥接层先反射遍历 `List` 字段打日志，`CaptionPipeline` 又反射遍历一遍提取 cues | 合并字段扫描，由 `CaptionPipeline` 一次提取后返回摘要日志 | 低 |
| 8 | 可读性 | `extensions/polyglot/.../captions/TranslationScheduler.kt`（1,170 行）、`translate/TranslationManager.kt`（885 行） | 单文件职责过重（分块、Seek 防抖、语言检测、并发限流、自适应降级混在一起），定位回归问题困难 | 闭环稳定后按职责拆分为 `ChunkPlanner`、`SeekDetector`、`BatchAdaptiveController` 等独立类 | 中（核心调度状态机，需回归测试护航） |
| 9 | 可读性 | `extensions/polyglot/.../extension/PolyglotSettingsHost.java`（423 行） | 临时诊断壳与最小配置表单全部手写堆叠在单文件内 | Phase 3 替换为正式设置 UI 后拆离诊断视图与配置控制器 | 低 |
| 10 | 可读性 | `patches/.../PolyglotCaptionSpikePatch.kt` | 文件与符号名仍带 Phase 0 的 `Spike` 字样，与正式补丁定位不符 | 闭环稳定后重命名为 `PolyglotCaptionPatch.kt`（同步更新 `dependsOn` 与文档） | 低（不影响外部补丁名） |

## 5. 未验证项（待 OnePlus 13T 实机验证）

沙盒环境无真实 Android 设备与外部翻译 API 密钥，以下验收项均**未实机验证**：

1. **双源同补与真实双语渲染**：官方 Morphe Patches `2.8.0` + `patches-0.3.0.mpp` 同补 YouTube `21.35.448`，填入真实 API Key（含百炼 `qwen3.8-27b` + `openAiThinking=off` + `{"enable_thinking": false}`）后播放带字幕视频，验证双语字幕显示、切轨、快进快退、暂停恢复不串行不重复，且 `TokenUsageTracker` 计数增长。
2. **播放模式守卫实测**：验证信息流预览、迷你播放器、画中画下不发出 `[Phase2][Real]` 请求，切回全屏/竖屏观看页恢复翻译，异步结果在切走后被 `async_apply` 守卫丢弃。
3. **失败降级实测**：断网或填错 API Key 时原文照常显示、无崩溃、无无限重试，`logcat -s PolyglotMorphe` 输出 `[Phase2][Error][...]` 分类日志且无 Key 明文。
4. **配置持久化实测**：保存配置后强退并重启 YouTube，验证 API Key、模型名、目标语言、Thinking 参数及总开关均持久保留。
