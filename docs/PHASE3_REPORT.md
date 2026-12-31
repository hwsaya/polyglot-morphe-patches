# PolyglotYT Morphe Phase 3 Report (`v0.4.0`)

## 1. 交付摘要与产物校验

| 项目 | 数值 / 状态 |
| :--- | :--- |
| 版本 | `0.4.0` |
| 补丁名称 | `PolyglotYT Captions` (`polyglotCaptionPatch`) |
| 兼容目标 | 仅 `com.google.android.youtube` `21.35.448` (`minSdk = 29`) |
| 构建产物 | `patches/build/libs/patches-0.4.0.mpp` (`424,194 bytes`) |
| `.mpp` SHA-256 | `f5e44bceffd14e55c18c09b4a401e1ade7c9a52c30fabe54612489ef2fa48ea1` |
| 扩展 DEX (`extensions/polyglot.mpe`) | `740,336 bytes`，总类数 `890`（Polyglot `324`，Gson `320`） |
| **`app/morphe/extension/shared` 类数** | **`0`（静态 DEX 校验通过）** |
| 内置矢量图标资源 | `34` 个 `polyglot_outline_*_24.xml`（全部打包入 `.mpp` 并注入宿主 `res/drawable/`） |
| 内置字符串资源 | `polyglot/values/strings.xml` + `polyglot/values-zh-rCN/strings.xml`（含 15 个 Phase 3 新增词条） |
| 源码规范检查 | `libxposed` / `DexKit` / `MMKV` / `androidx.preference` / `HookStatus` / `PlayerControlsStub` / `PolyglotCaptionSpikePatch` 引用均为 `0`；Polyglot 源码注释为 `0`；无任何 API Key 或密钥泄露 |

---

## 2. 0.4.3 设置树节点覆盖对照表

正式设置页 `PolyglotSettingsScreen` 直接消费 `PolyglotSettingsTree` + `CustomSettingsNodes` + `SettingsDialogs`，在被劫持的 `LicenseActivity` 中以 YouTube 原生暗色/亮色扁平列表呈现，所有修改即时落盘并生效（无需重启）。

| 0.4.3 节点 / 屏幕 | 节点类型 | Phase 3 覆盖状态 | 备注 |
| :--- | :--- | :--- | :--- |
| `enabled`（启用双语字幕） | Switch | 已覆盖 | 联动刷新播放器开关按钮视觉与 `TranslationScheduler` |
| `provider`（翻译服务：Google / Microsoft / OpenAI） | Selection | 已覆盖 | 按当前服务动态切换下方配置项显隐 |
| `target_language`（目标语言） | Selection | 已覆盖 | 完整保留 0.4.3 全部语言列表 |
| `skip_languages`（跳过语言） | Text | 已覆盖 | 逗号分隔语言代码 |
| `subtitle_mode`（字幕显示模式） | Selection | 已覆盖 | 完整保留双语上下序/仅译文等模式 |
| `bilingual_style_enabled`（双语样式） | Switch | 已覆盖 | 即时触发 `CaptionPipeline.reapplyVisibleStyle()` |
| `subtitle_center_align_enabled`（字幕居中对齐） | Switch | 已覆盖 | 即时刷新字幕样式 |
| `watch_page_only_enabled`（仅观看页翻译） | Switch | 已覆盖 | 拦截首页预览、迷你播放器、PiP、Shorts |
| `openai_presets`（OpenAI 预设管理） | Action / Dialog | 已覆盖 | 完整 CRUD（应用、新建、编辑、删除） |
| `openai_endpoint`（OpenAI Endpoint） | Text | 已覆盖 | 支持任意兼容端点（如 DashScope 等） |
| `openai_api_key`（OpenAI API Key） | Text (Password) | 已覆盖 | 掩码输入框（`TYPE_TEXT_VARIATION_PASSWORD`），摘要脱敏 |
| `openai_model`（OpenAI 模型） | Text | 已覆盖 | 支持自定义模型名 |
| `openai_translation_mode`（翻译模式） | Selection | 已覆盖 | 批量上下文 / 单行兼容 |
| `openai_temperature`（温度） | Text | 已覆盖 | 浮点范围校验 |
| `openai_thinking`（思考模式开关） | Selection | 已覆盖 | Default / Off / On |
| `openai_thinking_off_params`（关闭思考额外参数） | Text | 已覆盖 | JSON 对象校验 |
| `openai_thinking_on_params`（开启思考额外参数） | Text | 已覆盖 | JSON 对象校验 |
| `openai_prompts` 子页（System / User / Batch Prompt） | Sub-Screen + Text | 已覆盖 | 支持返回栈与旋转保留 |
| `microsoft_endpoint`（Microsoft Endpoint） | Text | 已覆盖 | — |
| `microsoft_api_key`（Microsoft API Key） | Text (Password) | 已覆盖 | 掩码输入框，摘要脱敏 |
| `microsoft_region`（Microsoft Region） | Text | 已覆盖 | — |
| `glossary_screen` 子页（启用术语表 / 术语表内容） | Sub-Screen + Switch/Text | 已覆盖 | — |
| `advanced_screen` 子页（`probe_lines` / `debounce_ms` / `batch_size` / `prefetch_chunks` / `request_timeout_ms` / `max_retries` / `local_cache_enabled` / `daily_token_budget` / `debug_log_enabled`） | Sub-Screen + Switch/Text | 已覆盖 | 全量 0.4.3 高级参数 |
| `test_connection`（测试连接） | Action | 已覆盖 | 异步连通性探测与弹窗反馈 |
| `token_usage`（Token 用量统计与重置） | Action | 已覆盖 | 当日/累计请求数、缓存命中与重置确认 |
| `clear_cache`（清理本地翻译缓存） | Action | 已覆盖 | — |
| `export_config`（导出 JSON 配置） | Action | 已覆盖 | 支持“不含密钥（安全）”与“含密钥（弹窗二次警告确认）” |
| `import_config`（导入 JSON 配置） | Action | 已覆盖 | 支持粘贴 JSON 与系统文件选择器（`ACTION_OPEN_DOCUMENT`）双入口 |
| `export_debug_log` / `clear_debug_log` | Action | 已覆盖 | 日志自动脱敏 `sk-` 等敏感串 |
| `hook_status`（0.4.3 Xposed Hook 状态页） | — | **按架构决策移除** | Xposed 运行时专属状态，Morphe 静态编译期已断言全部指纹；同步删除 `util/HookStatus.kt` |

---

## 3. 0.4.3 JSON 配置导入/导出 34 字段映射表

`ConfigTransfer` 沿用 0.4.3 `schemaVersion = 1` 格式，与 Xposed 0.4.3 导出的 JSON 100% 互通。导入流程采用 **预校验（JSON 语法 + schemaVersion + 关键字段合法性） → 原子写入（`ConfigManager.commitBatch` 单次 `SharedPreferences.Editor.commit()`） → 落盘回读验证**；非法 JSON 会在预校验阶段拦截，绝不污染现有配置。

| # | JSON 字段名 | 对应 `ConfigManager` 属性 | 类型 | 默认值 / 迁移说明 |
| :--- | :--- | :--- | :--- | :--- |
| 1 | `enabled` | `enabled` | Boolean | `true` |
| 2 | `provider` | `provider` | String | `"google"` (`google` / `microsoft` / `openai`) |
| 3 | `targetLanguage` | `targetLanguage` | String | `"zh-Hans"` |
| 4 | `skipLanguages` | `skipLanguages` | String | `""` |
| 5 | `subtitleMode` | `subtitleMode` | String | `"bilingual_orig_top"` |
| 6 | `bilingualStyleEnabled` | `bilingualStyleEnabled` | Boolean | `true` |
| 7 | `subtitleCenterAlignEnabled` | `subtitleCenterAlignEnabled` | Boolean | `true` |
| 8 | `watchPageOnlyEnabled` | `watchPageOnlyEnabled` | Boolean | `true` |
| 9 | `requestTimeoutMs` | `requestTimeoutMs` | Int | `15000` |
| 10 | `maxRetries` | `maxRetries` | Int | `1` |
| 11 | `microsoftEndpoint` | `microsoftEndpoint` | String | Microsoft Translator 默认端点 |
| 12 | `microsoftApiKey` | `microsoftApiKey` | String | 安全导出时置空，完整导出时带出 |
| 13 | `microsoftRegion` | `microsoftRegion` | String | `""` |
| 14 | `openAiEndpoint` | `openAiEndpoint` | String | OpenAI 兼容端点 |
| 15 | `openAiApiKey` | `openAiApiKey` | String | 安全导出时置空，完整导出时带出 |
| 16 | `openAiModel` | `openAiModel` | String | 模型名 |
| 17 | `openAiTranslationMode` | `openAiTranslationMode` | String | `"batch_context"` |
| 18 | `probeLines` | `probeLines` | Int | `3` |
| 19 | `debounceMs` | `debounceMs` | Int | `250` |
| 20 | `batchSize` | `batchSize` | Int | `10` |
| 21 | `prefetchChunks` | `prefetchChunks` | Int | `1` |
| 22 | `localCacheEnabled` | `localCacheEnabled` | Boolean | `true` |
| 23 | `debugLogEnabled` | `debugLogEnabled` | Boolean | `false` |
| 24 | `openAiTemperature` | `openAiTemperature` | Float | `0.2f` |
| 25 | `glossaryEnabled` | `glossaryEnabled` | Boolean | `false` |
| 26 | `glossaryText` | `glossaryText` | String | `""` |
| 27 | `dailyTokenBudget` | `dailyTokenBudget` | Int | `0`（不限） |
| 28 | `openAiSystemPrompt` | `openAiSystemPrompt` | String | 默认 System Prompt |
| 29 | `openAiUserPrompt` | `openAiUserPrompt` | String | 默认 User Prompt |
| 30 | `openAiBatchPrompt` | `openAiBatchPrompt` | String | 默认 Batch Prompt |
| 31 | `openAiThinking` | `openAiThinking` | String | `"default"` (`default` / `off` / `on`) |
| 32 | `openAiThinkingOffParams` | `openAiThinkingOffParams` | String | `""` |
| 33 | `openAiThinkingOnParams` | `openAiThinkingOnParams` | String | `""` |
| 34 | `openAiPresets` | `openAiPresets` | JSON Array | 完整保留全部预设（名称/端点/模型/密钥等，安全导出时脱敏预设内密钥） |

---

## 4. 播放器按钮方案与取舍说明

- **实现位置**：`PlayerControlsController`（替代原 `PlayerControlsStub`）。
- **注入策略**：
  1. 定位宿主播放器中的 `player_subtitle_button` / `subtitle_button`（CC 按钮），保留其长按打开 PolyglotYT 设置页的行为。
  2. 检查 CC 按钮的父容器：仅当 `parent instanceof LinearLayout` 且尚未注入同 tag 按钮时，在其左侧相邻位置插入一个使用 `polyglot_outline_translate_24` 矢量图标的 `ImageButton`（继承 CC 按钮的尺寸、边距与内边距，使用 `selectableItemBackgroundBorderless` 水波纹）。
  3. **交互行为**：短按一键开关双语字幕（即时同步 `ConfigManager.enabled`、`TranslationScheduler`、可见字幕样式、按钮亮度/透明度并弹出 Toast）；长按直达 PolyglotYT 设置页。
  4. **降级策略**：若未来 YouTube 播放器顶部栏父容器不再是 `LinearLayout`、或 CC 按钮缺失/图标资源不可用，静默跳过同级按钮注入，自动降级为“长按 CC 按钮进入设置”，保证零崩溃、零布局重叠。
- **取舍考量**：不引入额外播放器布局 XML 或官方 Morphe `player-controls` 共享基类依赖，确保扩展侧 `app/morphe/extension/shared` 类数严格为 `0`，且与官方 Morphe 播放器补丁无控件 ID 冲突。

---

## 5. 设置入口打磨、首次引导与未配 Key 静默保护

- **设置入口行**：`res/xml/settings_fragment_cairo.xml` 与 `res/xml/settings_fragment.xml` 均配置 `android:icon="@drawable/polyglot_outline_translate_24"` 与默认副标题 `@string/polyglot_entry_summary_default`；进入 YouTube 设置页时由 `PlayerControlsController.updateSettingsEntrySubtitle` 动态刷新为当前状态（如 `OpenAI · zh-Hans`、`Disabled` 或 `Not configured`）。
- **首次进入引导**：`PolyglotSettingsScreen` 检查 `onboarding_completed` 标志，仅在首次打开设置页时弹出 3 步简明引导弹窗（含“跳过 / 开始配置 / 导入配置”快捷入口），关闭或操作后持久化标记，不再重复打扰。
- **未配 Key 静默保护**：`TranslationManager.submitTranslationJob` 在发起任何网络请求前检测：当 `provider` 为 `openai` 或 `microsoft` 且对应 API Key 为空时，直接静默短路返回（不发 HTTP、不刷错误日志/弹窗、字幕保持原文显示）。
- **返回键与文件选择兼容**：`PolyglotCaptionPatch` 对 `LicenseActivity` 补充 `onBackPressed()` 与 `onActivityResult(IILandroid/content/Intent;)V` 钩子（无论宿主是否已覆写均确保生效），同时 `PolyglotSettingsScreen` 在 Android 13+（API 33+）注册 `OnBackInvokedCallback`，保障高版本手势预测返回与子页栈一致。

---

## 6. 未实机验证清单（待 OnePlus 13T / YouTube `21.35.448` 真机实测）

以下项目已完成编译、R8 压缩与静态 DEX/资源审计，但**尚未在真机上执行运行期验证**，需在真机安装 `patches-0.4.0.mpp` 双源修补包后逐项勾选：

- [ ] **双源修补与安装**：Morphe Manager 2.13.0 使用官方 Morphe Patches 2.8.0 + `patches-0.4.0.mpp` 同补 YouTube `21.35.448` 无报错，确认 34 个矢量图标与全部 `polyglot_*` 字符串正确合入 APK。
- [ ] **设置入口行视觉**：YouTube 设置页中 PolyglotYT 入口显示 `polyglot_outline_translate_24` 图标，且动态副标题随服务/开关/Key 状态实时刷新。
- [ ] **正式设置页 UI 与暗/亮色切换**：点击入口进入 `PolyglotSettingsScreen`，核对扁平列表、图标着 tint、子页进入/手势返回（Android 17 预测返回）、横竖屏旋转不丢子页栈、所有设置即时生效。
- [ ] **首次引导弹窗**：清数据首次进入设置页弹出 3 步引导，点“跳过”或“开始配置”后再次进入不再弹出；点“导入配置”可直达导入弹窗。
- [ ] **播放器开关按钮**：在观看页播放器控制栏检查 CC 按钮旁是否出现 Polyglot 图标按钮；验证短按开关双语字幕 + 亮度变化 + Toast、长按进设置，且竖屏/横屏下不与原生控件重叠；长按原生 CC 按钮仍可进设置。
- [ ] **0.4.3 JSON 迁移闭环**：分别用粘贴 JSON 与“选择文件”导入一份 0.4.3 导出的真实配置，确认 34 个字段与 OpenAI 预设完整恢复且直接可用；测试非法 JSON 导入失败时不破坏现有配置；测试安全导出不含 Key、完整导出先弹安全警告。
- [ ] **未配 Key 静默保护**：切到 OpenAI 或 Microsoft 且清空 API Key，播放带字幕视频确认仅显示原文字幕、无网络请求、无报错弹窗或日志刷屏。
- [ ] **非破坏性验证**：YouTube 原生“关于 → 开源许可”（`LicenseActivity` 无 `polyglot_settings_intent` 时）仍正常打开，无崩溃或异常拦截。
