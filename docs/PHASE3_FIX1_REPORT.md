# PolyglotYT Morphe Phase 3 fix1 Report (`v0.4.1`)

## 1. 现象与根因定位

- **实机现象**（2026-12-31，YouTube `21.35.448` + `patches-0.4.0.mpp`，台繁系统 `zh-Hant-TW`）：设置页、首次引导弹窗、入口副标题全部回退英文，但核心配置与统计功能正常。
- **根因**：
  1. `v0.4.0` 仅打包了 `polyglot/values-zh-rCN/strings.xml`，且 `PolyglotCaptionPatch.kt` 仅向宿主 `res/values-zh-rCN/strings.xml` 注入中文词条。
  2. 在 Android（API 24+ `AssetManager2` / `LocaleData`）资源匹配规则中，`zh-Hant-TW` 属于 `Hant` 书写系统，不仅不会命中 `values-zh-rCN`（`zh-Hans-CN`），而且在宿主 APK 仅存在 `values-zh-rTW` / `values-zh-rHK` 或默认 `values-zh` 被隐式归入 `Hans` 书写系统时，若 `values-zh-rTW` 等台繁目录未注入对应词条，也会因书写系统不匹配回退至默认 `values`（英文）。

---

## 2. 本次改动清单（其余逻辑零改动）

| 文件 / 目录 | 改动说明 |
| :--- | :--- |
| `patches/src/main/resources/polyglot/values-zh/strings.xml` | **新增**通用中文资源目录，内容与现有 `values-zh-rCN/strings.xml` 完全一致（全部 186 个词条，简体文案）。 |
| `patches/src/main/resources/polyglot/values-zh-rCN/strings.xml` | **保留不动**，确保大陆简体系统（`zh-Hans-CN`）行为零变化。 |
| `patches/src/main/kotlin/icu/nullptr/polyglot/patches/youtube/PolyglotCaptionPatch.kt` | 仅修改 `injectPolyglotStrings` 与相关常量：保留 `values` 与 `values-zh-rCN` 注入不变；新增从 `polyglot/values-zh/strings.xml` 注入宿主 `res/values-zh/strings.xml`（若宿主不存在该文件则通过 `resourceFile` 创建），并同步追加写入宿主 APK 中实际存在的中文变体目录（`values-zh-rTW`、`values-zh-rHK`、`values-b+zh+Hant`、`values-b+zh+Hant+TW`、`values-b+zh+Hant+HK`、`values-b+zh+Hans`），确保台繁 / 港繁 / 澳繁 / 新加坡简中等所有 `zh` 变体均命中中文。指纹、生命周期守卫、播放器控制、翻译逻辑零改动。 |
| `gradle.properties` / `patches-list.json` | 版本号升至 `0.4.1`，`patches-list.json` 同步重新生成。 |

---

## 3. `PolyglotResources` 与文案覆盖面核查结论

- **`PolyglotResources.kt` 核查**：经逐行检查，`PolyglotResources.getString(name, vararg args)` **不包含任何 locale 白名单或语言分支判断**。它直接通过 `context.resources.getIdentifier("polyglot_$name", "string", packageName)` 与 `context.getString(resId)` 读取宿主当前配置语言对应的字符串，仅在资源 ID 为 `0` 或读取异常时才回退到 `PolyglotStringsFallback.defaults`（英文）。因此无需修改扩展层代码（本次编译 `:extensions:polyglot:compileReleaseKotlin` 与 `:extensions:polyglot:minifyReleaseWithR8` 均直接命中构建缓存）。
- **覆盖面核查**：`values-zh/strings.xml` 与 `values-zh-rCN/strings.xml` 包含全部 186 个词条（相对 `values/strings.xml` 仅不含品牌名 `polyglot_app_name = PolyglotYT`），覆盖：
  - 设置页全部节点标题、摘要、分组与子页
  - 首次引导弹窗（`polyglot_onboarding_*`）
  - 设置入口默认副标题与动态状态（`polyglot_entry_summary_default`、`polyglot_entry_status_disabled`、`polyglot_entry_status_unconfigured`）
  - 播放器快捷开关按钮无障碍描述与 Toast（`polyglot_player_toggle_*`）
  - 导入导出弹窗、文件选择器按钮与含密钥导出二次警告（`polyglot_import_from_file`、`polyglot_export_secret_*`）

---

## 4. 产物校验数据

| 检查项 | 结果 |
| :--- | :--- |
| 构建产物 | `patches/build/libs/patches-0.4.1.mpp`（`430,654 bytes`） |
| `.mpp` SHA-256 | `2dfd81988ae09b2ce7bc64b413d5cf2ec30be093e460b87ac2eb8eafa18ac452` |
| 兼容目标 | 仅 `com.google.android.youtube` `21.35.448`（`minSdk = 29`） |
| 打包字符串目录 | `polyglot/values/strings.xml`、`polyglot/values-zh/strings.xml`、`polyglot/values-zh-rCN/strings.xml` |
| 打包矢量图标数 | `34`（全部保留） |
| `extensions/polyglot.mpe` DEX | `740,336 bytes`，总类数 `890`（Polyglot `324`，Gson `320`） |
| **`app/morphe/extension/shared` 类数** | **`0`（静态 DEX 校验通过）** |

---

## 5. 未实测项（待真机验收）

本次改动仅完成了本地 Gradle 编译、R8 校验与 `.mpp` / DEX 静态审计，以下项目**尚未在真机实测**：

- [ ] 台繁系统（`zh-Hant-TW`）下设置页全部节点、首次引导弹窗（清数据或重置 onboarding 后）、入口动态副标题、播放器按钮 Toast、导入导出弹窗与含密钥警告文案全部显示中文。
- [ ] 切换大陆简体系统仍正常显示中文；切换英文系统正常回退英文。
- [ ] 双语字幕翻译渲染、播放器快捷开关按钮、JSON 导入导出回归无异常。
