# PolyglotYT Morphe Fingerprint Audit Record

基线约束来源：`PolyglotYT` 0.4.3 (`bc4e93d`) `CaptionHook.kt`（DexKit 查询条件 1:1 移植，未做宽松化简化），Phase 0.5 新增设置入口 XML 与 `LicenseActivity.onCreate` 断言项。

## 约束清单与断言策略

| 组别 | 逻辑名称 | 匹配类型 | 精确约束 | 断言策略 |
| :--- | :--- | :--- | :--- | :--- |
| 1a | `addLineAnchor` | 单点锚点 | `returnType == void`，参数 `(CharSequence, long, long)`，方法体含 `const-string == "subtitles are not given in non-decreasing start time order"`，排除 framework/extension | 严格 `size == 1`，否则抛出 `PatchException` |
| 1b | `findCaptionTimelineBuildMethod` | 单点组 | 位于 `addLineAnchor` 声明类内，非构造、无参、返回对象类型且返回类含 `>= 3` 个非静态 `java.util.List` 字段 | 严格 `size == 1`，否则抛出 `PatchException` |
| 2 | `findCaptionRenderTextMethods` | 多点组 | 非构造、非静态、`returnType == void`、参数 `(CharSequence)`；声明类继承自 `android.view.View` 且类继承链含可赋值给 `android.text.Editable` 的非静态字段；二级白名单排除 `android.*`/`androidx.*`/`material`/`polyglot`/`morphe`，方法体指令数 `>= 2` | 命中数上限 `1..12`；桥接层按 `(View, text)` 幂等去重 |
| 3 | `findCaptionOverlayUpdateMethods` | 多点组 | 非构造、非静态、`returnType == void`、参数 `(java.util.List)`；声明类继承自 `android.view.View` 且类继承链含可赋值给 `android.util.SparseArray` 的非静态字段；二级白名单排除 `android.*`/`androidx.*`/`material`/`polyglot`/`morphe`，方法体指令数 `>= 2` | 命中数上限 `1..12`；桥接层按 `(View, size+firstItem)` 幂等去重 |
| 4a | `findCaptionTrackClassName` | 单点组 | 含无参返回 `boolean` 且方法体含 `const-string == "AUTO_TRANSLATE_CAPTIONS_OPTION"` 的声明类 | 严格 `size == 1`，否则抛出 `PatchException` |
| 4b | `findCaptionTrackStateMethods` | 多点组 | 非构造、非抽象、`returnType == void`、参数 `(<trackClass>)`，方法体含 `const-string == "menu_item_captions"`，指令数 `>= 2` | 命中数上限 `1..8`；桥接层按 `track` 实例幂等去重 |
| 5a | `settingsXmlEntry` | 资源 XML | `res/xml/settings_fragment_cairo.xml`（主）与 `res/xml/settings_fragment.xml`（旧布局）追加 `polyglot_settings_entry` | 断言至少命中其一（`>= 1`） |
| 5b | `licenseActivityOnCreate` | 单点组 | `Lcom/google/android/libraries/social/licenses/LicenseActivity;->onCreate(Landroid/os/Bundle;)V`，非抽象有方法体 | 严格 `size == 1`，否则抛出 `PatchException` |

## 目标 YouTube 版本实测状态

### YouTube `21.35.448`

- **Phase 0 实机结果（2026-12-31，OnePlus 13T，Root 挂载）**：1a–4b 四组字幕指纹在官方 Morphe 2.8.0 + Polyglot 0.1.0 双源同补下全部命中并真实触发（Timeline 78 条、RenderText / OverlayUpdate / TrackState 均正常输出）。具体混淆签名待从 patcher 日志回填。
- **Phase 0.5 新增项（5a / 5b）**：待在真实 `21.35.448` APK 与实机上回填命中结果。
