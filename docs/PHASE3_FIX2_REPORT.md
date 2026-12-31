# PolyglotYT Morphe Phase 3 fix2 Report (`v0.4.2`)

## 1. 改动范围与版本校验

本次仅修复两个实机问题，**不碰指纹、生命周期守卫、翻译 Prompt/分块逻辑，兼容目标仍严格锁定 YouTube `21.35.448`（`minSdk = 29`）**。

| 检查项 | 结果 |
| :--- | :--- |
| 版本 | `0.4.2`（`patches-list.json` 已同步重生成） |
| 构建产物 | `patches/build/libs/patches-0.4.2.mpp`（`435,932 bytes`） |
| `.mpp` SHA-256 | `b6b90faae44445713998e5d137021c1d518aaf6c8791445c788e3989e17384d0` |
| 扩展 DEX (`extensions/polyglot.mpe`) | `753,952 bytes`，总类数 `906`（Polyglot `340`、Gson `320`、`PlayerQuickPanel` `13`） |
| **`app/morphe/extension/shared` 类数** | **`0`（静态 DEX 校验通过）** |
| 打包资源 | `34` 个矢量图标 + `values` / `values-zh` / `values-zh-rCN`（新增 `polyglot_quick_menu_open_settings` 与 `polyglot_quick_menu_section_general`） |
| 补丁字节码变更 | 零变更（`:patches:compileKotlin` 命中构建缓存） |

---

## 2. 问题 1：全部文本输入弹窗逐项审计与改法

根因：`SettingsDialogs.kt` 中 `openTextInputDialog`（`multiLine = true`）与 `openImportConfigDialog` 硬编码了 `minLines = 6`、`maxLines = 14`，且弹窗窗口仅设置了 `SOFT_INPUT_STATE_VISIBLE`（缺少 `SOFT_INPUT_ADJUST_RESIZE`），导致 1–3 行短提示词/JSON 下方出现大片空白，且键盘弹出时按钮易被顶出屏幕。

修复：统一抽取 `configureMultilineEditText(input, context, minLineCount)`，按横竖屏动态封顶最大行数与像素高度（竖屏 `maxLines = 10` / 屏高 `34%`，横屏 `maxLines = 5` / 屏高 `28%`），开启内部平滑滚动（`SCROLLBARS_INSIDE_INSET` + 触摸防父容器截断），并为全部文本弹窗窗口追加 `SOFT_INPUT_ADJUST_RESIZE`。

| 弹窗 / 设置项 | 类型 | 改前 | 改后 |
| :--- | :--- | :--- | :--- |
| `openai_system_prompt`（系统提示词） | 多行 | `minLines=6, maxLines=14`，无高度上限 | `minLines=1` 贴合内容自适应；竖屏封顶 `10` 行 / `34%` 屏高、横屏 `5` 行 / `28%` 屏高内部滚动 + `ADJUST_RESIZE` |
| `openai_user_prompt`（单行用户提示词） | 多行 | 同上 | 同上 |
| `openai_batch_prompt`（批量用户提示词） | 多行 | 同上 | 同上 |
| `glossary_entries`（术语表内容） | 多行 | 同上 | 同上 |
| `openai_thinking_off_params`（关闭思考 JSON） | 多行 | 同上 | 同上（单行 JSON 仅占 1 行高度，无空白） |
| `openai_thinking_on_params`（开启思考 JSON） | 多行 | 同上 | 同上 |
| `openImportConfigDialog`（导入 JSON 粘贴框） | 多行 | `minLines=6, maxLines=14`，无 `ADJUST_RESIZE` | `minLines=2` 紧凑留出提示文案，同上动态封顶内部滚动 + `ADJUST_RESIZE` |
| `microsoft_endpoint` | 单行 | `singleLine=true`，无 `ADJUST_RESIZE` | 保持单行紧凑（`maxLines=1`）+ `ADJUST_RESIZE` |
| `microsoft_api_key` | 单行（密码掩码） | 同上 | 同上 |
| `microsoft_region` | 单行 | 同上 | 同上 |
| `openai_endpoint` | 单行 | 同上 | 同上 |
| `openai_api_key` | 单行（密码掩码） | 同上 | 同上 |
| `openai_model` | 单行 | 同上 | 同上 |
| `skip_languages` | 单行 | 同上 | 同上 |
| `openai_temperature` | 单行（小数） | 同上 | 同上 |
| `daily_token_budget` | 单行（整数） | 同上 | 同上 |
| `openAddPresetDialog`（新建预设名） | 单行 | `singleLine=true`，无 `ADJUST_RESIZE` | 保持单行紧凑 + `ADJUST_RESIZE` |
| `openRenamePresetDialog`（重命名预设） | 单行 | `singleLine=true`，无 `ADJUST_RESIZE` | 保持单行紧凑 + `ADJUST_RESIZE` |

---

## 3. 问题 2：播放器长按快捷面板与 0.4.3 逐项对照表

新增 `extensions/polyglot/src/main/kotlin/icu/nullptr/polyglot/settings/PlayerQuickPanel.kt`，并在 `PlayerControlsController.java` 中将**注入 Polyglot 按钮长按**与**原生 CC 按钮长按**统一接入 `PlayerQuickPanel.show(context, fallback)`（短按开关双语行为零改动；面板构建失败时自动降级回 `openSettingsHost`，零崩溃）。

面板样式采用 YouTube 播放器深色圆角扁平风格（`#F2181818` 背景 + `16dp` 圆角 + `1dp` 细描边 + `0.45` 轻度遮罩），内置 `MaxHeightScrollView` 按横竖屏动态限高（竖屏 `60%` / 横屏 `56%` 屏高、宽上限 `380dp`），支持点外与返回键直接关闭且不暂停播放。

| 功能项 | 0.4.3 `PlayerControlsHook.openQuickMenu` | Phase 3 fix2 `PlayerQuickPanel` | 即时生效路径 |
| :--- | :--- | :--- | :--- |
| 标题与摘要头 | `quick_menu_title` + `quick_menu_header_summary`（当前模型/服务 + 今日 Token 用量） | **1:1 移植** | 实时读取 `ConfigManager` + `TokenUsageTracker` |
| 启用 / 停用双语字幕 | 短按按钮切换，面板内无单独行 | **新增**（Brief 要求）：`enable_module` 行，实时切换并刷新副标题与按钮亮度 | `config.enabled` → `TranslationScheduler.onEnabledChanged` → `CaptionPipeline.reapplyVisibleStyle` → `PlayerControlsController.refreshToggleVisuals` |
| 目标语言切换 | 面板内无单独行 | **新增**（Brief 要求）：`target_language` 行，点击弹深色单选列表 | `config.targetLanguage` → `TranslationScheduler.onConfigChanged` |
| 字幕显示模式（全部选项 + `[当前]` 高亮） | `quick_menu_section_subtitle_mode` | **1:1 移植** | `config.subtitleMode` → `CaptionPipeline.reapplyVisibleStyle` |
| 双语样式开关（仅译文模式下自动隐藏） | `quick_menu_section_appearance` → `bilingual_style_enabled` | **1:1 移植** | `config.bilingualStyleEnabled` → `CaptionPipeline.reapplyVisibleStyle` |
| 字幕居中对齐开关 | `quick_menu_section_appearance` → `subtitle_center_align_enabled` | **1:1 移植** | `config.subtitleCenterAlignEnabled` → `CaptionPipeline.reapplyVisibleStyle` |
| OpenAI 预设切换（`provider == openai` 且非空时显示，`[当前]` 高亮） | `quick_menu_section_presets` | **1:1 移植** | `ConfigTransfer.applyPreset(id)`（落盘 `ConfigManager` 并触发 `TranslationScheduler.onConfigChanged`，下次翻译请求立即使用新预设） |
| 进入完整设置页入口 | 无 | **新增**（Brief 要求）：底栏「打开完整设置」按钮 | 关闭面板并启动 `PolyglotSettingsHost` |
| 关闭按钮 / 点外关闭 / 返回键关闭 | `quick_menu_close` | **1:1 移植** + 显式 `setCanceledOnTouchOutside(true)` / `setCancelable(true)` | 不暂停视频播放 |
| 异常降级 | 仅打日志 | 捕获异常并自动回退打开完整设置页 | 零崩溃 |

---

## 4. 未实测项（待真机验收）

本次改动仅完成本地 Gradle 编译、R8 压缩与静态 DEX/资源校验，**尚未在真机上运行验证**；需在 OnePlus 13T / YouTube `21.35.448` 上实测以下项目：

- [ ] 系统/用户/批量提示词、术语表、Thinking JSON 与导入 JSON 弹窗在短内容下紧凑无大空白，长内容可平滑滚动编辑，键盘弹出时确定/取消按钮可达（竖屏与横屏）。
- [ ] 播放中长按 Polyglot 按钮及长按原生 CC 按钮均正常弹出深色圆角快捷面板；竖屏与全屏横屏均不裁切溢出，点面板外或返回键关闭且不中断播放。
- [ ] 面板内切换启用/停用、目标语言、字幕显示模式、双语样式/居中对齐、OpenAI 预设均即时生效（切预设后下一次翻译请求走新预设），点击「打开完整设置」正常进入设置页。
- [ ] 短按开关双语、设置页全项、中文多变体、导入导出、双语字幕渲染及横竖屏旋转回归无异常。
