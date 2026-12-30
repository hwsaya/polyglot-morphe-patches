# PolyglotYT Patches for Morphe

面向 YouTube 的 AI 双语字幕独立 Morphe 补丁源（`.mpp`），基于 `MorpheApp/morphe-patches-template` 构建。当前处于 **Phase 0.5 设置入口验证** 阶段，仅验证补丁层、双源同补、独立 Context 初始化、YouTube 设置页入口 + `LicenseActivity` 非破坏性承载与 `PlayerType` 反射现读，不包含核心翻译业务与正式设置 UI。

> **冲突提示**：本补丁源与 Morphe 官方 `Captions` 补丁内置的双语字幕功能存在冲突。使用双源同补时，请在官方 `Captions` 补丁设置中关闭双语字幕，或取消勾选官方 `Captions` 补丁。

## 专家模式双源同补说明

Morphe 官方默认单 App 使用单个补丁源，多源叠加属于专家模式。需使用内置 `morphe-patcher` `2.9.2+` 的 Morphe Manager（如 `2.13.0`）。

### 已验证组合

| YouTube 版本 | 官方 Morphe 源版本 | PolyglotYT 源版本 | 挂载/安装方式 | 可用顺序 | 状态 |
| :--- | :--- | :--- | :--- | :--- | :--- |
| `21.35.448` | `2.8.0` | `0.1.0` | Root 挂载 | 官方 + Polyglot | Phase 0 核心链路通过（设置页因 manifest 未注册失败） |
| `21.35.448` | `2.8.0` | `0.1.1` | Root 挂载 | 双顺序待实测 | Phase 0.5 待实测 |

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

## Phase 0.5 实机日志验证

安装打好补丁的 YouTube 后，通过 `adb` 观察验证日志：

```bash
adb logcat -s PolyglotMorphe
```

重点检查项：
- YouTube 设置页内同时显示官方 Morphe 与 PolyglotYT 入口，互不干扰
- 点击设置页 PolyglotYT 入口与长按播放器 CC 按钮均触发 `[Phase0.5][SettingsHost] Intercepted LicenseActivity (data=polyglot_settings_intent, ...)` 并挂载纯 View 壳
- YouTube 原生开源许可页输出 `Passthrough LicenseActivity` 且正常显示
- 设置壳内输入文本并横竖屏旋转时，页面重建不崩溃且输入框内容保留
- 四组字幕指纹与 `PlayerType` 反射读值保持 Phase 0 正常行为，无回归
