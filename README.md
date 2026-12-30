# PolyglotYT Patches for Morphe

面向 YouTube 的 AI 双语字幕独立 Morphe 补丁源（`.mpp`），基于 `MorpheApp/morphe-patches-template` 构建。当前处于 **Phase 0 尖峰验证** 阶段，仅验证补丁层、双源同补、独立 Context 初始化、Manifest Activity 注入与 `PlayerType` 反射现读，不包含核心翻译业务与正式设置 UI。

> **冲突提示**：本补丁源与 Morphe 官方 `Captions` 补丁内置的双语字幕功能存在冲突。使用双源同补时，请在官方 `Captions` 补丁设置中关闭双语字幕，或取消勾选官方 `Captions` 补丁。

## 专家模式双源同补说明

Morphe 官方默认单 App 使用单个补丁源，多源叠加属于专家模式。在 Morphe Manager 中启用多源后，需同时添加官方 `MorpheApp/morphe-patches` 源与本仓 `.mpp` 源，并分别实测两种叠加顺序：

1. 顺序 A：先官方 Morphe 源，后 PolyglotYT 源
2. 顺序 B：先 PolyglotYT 源，后官方 Morphe 源

### 已验证组合（待实测回填）

| YouTube 版本 | 官方 Morphe 源版本 | PolyglotYT 源版本 | 可用顺序 | 官方 Captions 开/关表现 | 状态 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `21.35.448` | 待填写 | `0.1.0` | 待实测 | 待实测 | 待实测 |

## 本地构建与签名

1. 生成签名密钥（仅本地执行，私钥**严禁**提交到 Git）：
   ```bash
   ./gradlew generateSigningKey
   ```
   将生成的 `morphe-signing.key` 内容配置到 GitHub Actions Secret `MORPHE_SIGNING_KEY`，公钥 `morphe-signing.pub` 可提交进仓库。
2. 编译 Android 补丁包（`.mpp`）并运行 API 26 兼容性校验：
   ```bash
   ./gradlew :patches:buildAndroid
   ```
   产物路径：`patches/build/libs/patches-<version>.mpp`
3. 生成补丁清单：
   ```bash
   ./gradlew generatePatchesList
   ```

## Phase 0 实机日志验证

安装打好补丁的 YouTube 后，通过 `adb` 观察验证日志：

```bash
adb logcat -s PolyglotMorphe
```

重点检查项：
- 启动日志出现 `PolyglotRuntime initialized from ...` 且无重复类冲突
- 播放带字幕视频时输出 `[Phase0][Timeline#...]`、`[Phase0][RenderText#...]`、`[Phase0][OverlayUpdate#...]`、`[Phase0][TrackState#...]`
- 切换正式观看页 / 小窗 / 信息流 / 全屏时，`RenderText` 日志中的 `player=MORPHE_REFLECTION:...` 状态与实际一致（无官方源单补时应降级为 `FALLBACK_VIEW_TREE:...` 且不崩溃）
- 长按播放器字幕按钮（`player_subtitle_button`）可打开 `PolyglotSettingsActivity`，输入法弹起与横竖屏旋转不崩溃
