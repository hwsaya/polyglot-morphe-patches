# PolyglotYT Morphe Fingerprint Audit Record

基线约束来源：`PolyglotYT` 0.4.3 (`bc4e93d`) `CaptionHook.kt`（DexKit 查询条件 1:1 移植，未做宽松化简化），Phase 0.5 新增设置入口 XML 与 `LicenseActivity` 生命周期守卫断言项；Phase 2 将 `renderText` 字节码钩子升级为回写返回值（`move-result-object p1`）；Phase 3 保持全部字幕指纹约束零变更，将补丁正式更名为 `PolyglotYT Captions`（`PolyglotCaptionPatch.kt`），并补充 34 个矢量图标注入、`android:icon`/`android:summary` 入口属性，以及 `LicenseActivity` 的 `onBackPressed`/`onActivityResult` 钩子。

## 约束清单与断言策略

| 组别 | 逻辑名称 | 匹配类型 | 精确约束 | 断言策略 |
| :--- | :--- | :--- | :--- | :--- |
| 1a | `addLineAnchor` | 单点锚点 | `returnType == void`，参数 `(CharSequence, long, long)`，方法体含 `const-string == "subtitles are not given in non-decreasing start time order"`，排除 framework/extension | 严格 `size == 1`，否则抛出 `PatchException` |
| 1b | `findCaptionTimelineBuildMethod` | 单点组 | 位于 `addLineAnchor` 声明类内，非构造、无参、返回对象类型且返回类含 `>= 3` 个非静态 `java.util.List` 字段 | 严格 `size == 1`，否则抛出 `PatchException` |
| 2 | `findCaptionRenderTextMethods` | 多点组 | 非构造、非静态、`returnType == void`、参数 `(CharSequence)`；声明类继承自 `android.view.View` 且类继承链含可赋值给 `android.text.Editable` 的非静态字段；二级白名单排除 `android.*`/`androidx.*`/`material`/`polyglot`/`morphe`，方法体指令数 `>= 2` | 命中数上限 `1..12`；传入方法名并写回双语 `CharSequence` 至 `p1`（带 `applyingTranslatedText` 防重入锁） |
| 3 | `findCaptionOverlayUpdateMethods` | 多点组 | 非构造、非静态、`returnType == void`、参数 `(java.util.List)`；声明类继承自 `android.view.View` 且类继承链含可赋值给 `android.util.SparseArray` 的非静态字段；二级白名单排除 `android.*`/`androidx.*`/`material`/`polyglot`/`morphe`，方法体指令数 `>= 2` | 命中数上限 `1..12`；桥接层按 `(View, size+firstItem)` 幂等去重 |
| 4a | `findCaptionTrackClassName` | 单点组 | 含无参返回 `boolean` 且方法体含 `const-string == "AUTO_TRANSLATE_CAPTIONS_OPTION"` 的声明类 | 严格 `size == 1`，否则抛出 `PatchException` |
| 4b | `findCaptionTrackStateMethods` | 多点组 | 非构造、非抽象、`returnType == void`、参数 `(<trackClass>)`，方法体含 `const-string == "menu_item_captions"`，指令数 `>= 2` | 命中数上限 `1..8`；桥接层按 `track` 实例幂等去重 |
| 5a | `settingsXmlEntry` | 资源 XML | `res/xml/settings_fragment_cairo.xml`（主）与 `res/xml/settings_fragment.xml`（旧布局）追加 `polyglot_settings_entry`（含 `polyglot_outline_translate_24` 图标与默认副标题） | 断言至少命中其一（`>= 1`） |
| 5b | `licenseActivityLifecycle` | 单点组 + 生命周期守卫 | `Lcom/google/android/libraries/social/licenses/LicenseActivity;->onCreate(Landroid/os/Bundle;)V`、已覆写的 `onSaveInstanceState` 等生命周期方法，以及 `onBackPressed()` / `onActivityResult(IILandroid/content/Intent;)V` | `LicenseActivity` 与 `onCreate`、`onSaveInstanceState(Bundle)` 严格 `size == 1`；`onBackPressed` 与 `onActivityResult` 在未覆写时自动合成方法覆写 |

## 目标 YouTube 版本实测状态

### YouTube `21.35.448`

- **Phase 0 / 0.5 / 1 / 2 实机结果（OnePlus 13T Root 挂载，Morphe Manager 2.13.0，官方 Morphe Patches 2.8.0）**：1a–5b 全部命中，双源同补、四组字幕钩子、`PlayerType` 反射现读、`LicenseActivity` 劫持及旋转生命周期守卫、真实双语字幕翻译与异步刷新闭环（含 DashScope `qwen3.8-27b`）均已实机通过。
- **Phase 3（`0.4.0`）**：字幕指纹约束零变更；新增 34 个矢量图标资源注入与 `onBackPressed`/`onActivityResult` 钩子，待真机实测回填。
