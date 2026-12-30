# PolyglotYT Morphe Fingerprint Audit Record

基线约束来源：`PolyglotYT` 0.4.3 (`bc4e93d`) `CaptionHook.kt`（DexKit 查询条件 1:1 移植，未做宽松化简化）。

## 约束清单与断言策略

| 组别 | 逻辑名称 | 匹配类型 | 精确约束（对标 `CaptionHook.kt`） | 断言策略 |
| :--- | :--- | :--- | :--- | :--- |
| 1a | `addLineAnchor` | 单点锚点 | `returnType == void`，参数 `(CharSequence, long, long)`，方法体含 `const-string == "subtitles are not given in non-decreasing start time order"`，排除 framework/extension | 严格 `size == 1`，否则抛出 `PatchException` |
| 1b | `findCaptionTimelineBuildMethod` | 单点组 | 位于 `addLineAnchor` 声明类内，非构造、无参、返回对象类型且返回类含 `>= 3` 个非静态 `java.util.List` 字段 | 严格 `size == 1`，否则抛出 `PatchException` |
| 2 | `findCaptionRenderTextMethods` | 多点组 | 非构造、非静态、`returnType == void`、参数 `(CharSequence)`；声明类继承自 `android.view.View` 且类继承链含可赋值给 `android.text.Editable` 的非静态字段；二级白名单排除 `android.*`/`androidx.*`/`material`/`polyglot`/`morphe`，方法体指令数 `>= 2` | 命中数上限 `1..12`；桥接层按 `(View, text)` 幂等去重 |
| 3 | `findCaptionOverlayUpdateMethods` | 多点组 | 非构造、非静态、`returnType == void`、参数 `(java.util.List)`；声明类继承自 `android.view.View` 且类继承链含可赋值给 `android.util.SparseArray` 的非静态字段；二级白名单排除 `android.*`/`androidx.*`/`material`/`polyglot`/`morphe`，方法体指令数 `>= 2` | 命中数上限 `1..12`；桥接层按 `(View, size+firstItem)` 幂等去重 |
| 4a | `findCaptionTrackClassName` | 单点组 | 含无参返回 `boolean` 且方法体含 `const-string == "AUTO_TRANSLATE_CAPTIONS_OPTION"` 的声明类 | 严格 `size == 1`，否则抛出 `PatchException` |
| 4b | `findCaptionTrackStateMethods` | 多点组 | 非构造、非抽象、`returnType == void`、参数 `(<trackClass>)`，方法体含 `const-string == "menu_item_captions"`，指令数 `>= 2` | 命中数上限 `1..8`；桥接层按 `track` 实例幂等去重 |

## 目标 YouTube 版本实测命中清单

> 以下字段需在本地或实机对官方推荐版 YouTube APK 执行打补丁后，从 patcher 日志 `[PolyglotYT] Phase 0 Fingerprint Audit` 回填。版本升级时以本节作为 diff 基准。

### YouTube `21.35.448`（当前 Morphe 官方推荐版）

- 状态：**待实测**（尚未在真实 YouTube APK 上运行 Morphe Patcher）
- `1a addLineAnchor`：待回填
- `1b timelineBuild`：待回填
- `2 renderTextMethods`：待回填
- `3 overlayUpdateMethods`：待回填
- `4a trackClassDef`：待回填
- `4b trackStateMethods`：待回填
