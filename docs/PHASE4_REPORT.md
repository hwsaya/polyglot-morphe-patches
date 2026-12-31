# PolyglotYT-Morphe Phase 4 报告（CI 发布与回归）

本次 Phase 4 完成 Release 工作流 `successCmd` 收尾修复、版本策略梳理与对齐方案、`MORPHE_SIGNING_KEY` 签名链路核验、`README.md` 已验证组合回填与 `docs/REGRESSION_CHECKLIST.md` 回归清单建设。按非目标约束，未触发 GitHub Release、未扩兼容版本、未改动翻译与指纹逻辑。

---

## 1. `successCmd` 收尾失败根因定位与修复

### 根因定位
通过反编译与 `./gradlew :patches:publish --dry-run` 验证 `semantic-release` 生命周期顺序，定位出 3 个导致工作树出现未暂存变更（`cannot rebase: You have unstaged changes`）的来源：
1. **发布期二次覆写 `patches-list.json`**：原 `patches/build.gradle.kts` 中 `publish { dependsOn("generatePatchesList") }` 会在 `publish` 阶段（晚于 `@semantic-release/git` 提交 `patches-list.json` 之后）再次运行 `PatchListGeneratorKt`，用 Gson 格式覆写 `prepareCmd` 经 `jq` 格式化并提交的 `patches-list.json`，导致 `patches-list.json` 变脏。
2. **`chmod +x gradlew` 权限位变更**：当仓库内 `gradlew` 以 `100644` 权限提交时，CI 执行 `chmod +x gradlew` 会产生 `mode change 100644 => 100755` 未暂存变更。
3. **`npm install` 改写锁文件**：原 `release.yml` 使用 `npm install`，在锁文件版本存在微小差异时可能改写 `package-lock.json`。

### 修复内容
- **`patches/build.gradle.kts`**：将 `publish { dependsOn("generatePatchesList") }` 改为 `publish { dependsOn("buildAndroid") }`，保留发布期 `.mpp` 构建与签名，不再二次覆写已提交的 `patches-list.json`。
- **`.github/workflows/release.yml`**：
  - 保持仅 `workflow_dispatch:` 手动触发（移除 `push:`）。
  - 将 `npm install` 改为 `npm ci`，避免改写 `package-lock.json`。
  - 显式保留 `chmod +x gradlew` 步骤（本地源码包内亦已为 `gradlew` 设置可执行位）。
  - 保留 `MORPHE_SIGNING_KEY: ${{ secrets.MORPHE_SIGNING_KEY }}` 环境变量注入；未配置 Secret 时为空字符串，无密钥构建正常通过。
- **`.releaserc`（`successCmd` 兜底隔离）**：
  ```bash
  git reset HEAD -- . \
    && git add -f patches-bundle.json \
    && git checkout -- . \
    && (git diff --cached --quiet || git commit -m "chore: Publish v${nextRelease.version} in patches-bundle.json [skip ci]") \
    && git pull --rebase origin ${branch.name} \
    && git push origin HEAD:${branch.name}
  ```
  先取消意外暂存、仅暂存 `patches-bundle.json`，再以 `git checkout -- .` 还原其余全部受追踪脏文件（含 `gradlew` 权限位或任何构建副产物），确保 `git pull --rebase` 在完全干净的工作树下执行；若 `patches-bundle.json` 无差异则跳过空提交。

### 验证方式（本地裸仓库仿真）
因非目标约束不实际触发 GitHub Release，本次在隔离的本地裸仓库（`origin.git` + `work` + 并发远程提交 `other`）中完整复现并验证了上述 `successCmd`：
- **用例 A（首次新增未追踪 `patches-bundle.json` + 脏 `gradlew`/`patches-list.json`/`package-lock.json` + 远端新增提交触发真实 rebase）**：`git pull --rebase` 成功变基（`Rebasing (1/1)`），`origin/main` 仅收到 `patches-bundle.json` 单文件提交，工作树完全干净。
- **用例 B（已追踪 `patches-bundle.json` 更新 + 脏工作树）**：仅提交 `patches-bundle.json` 变更并成功推送。

---

## 2. 版本策略对齐与首版版本号建议

### 为什么此前出现 `1.0.0` 与 `0.4.3` 不一致
`semantic-release` **不读取** `gradle.properties` 或 `patches-list.json` 来计算下一版本号，而是严格基于 `main` 分支上可达的 **Git Tag（`v*`）** 计算：
- 当 `main` 分支上没有任何 `v*` tag 时，`semantic-release` 首个版本默认固定从 **`1.0.0`** 起跳（即此前 `chore: Release v1.0.0` 的来源）。
- 若远端 `main` 上仍存在 `v1.0.0` tag，下次包含 `fix:` / `perf:` / `bump:` 提交的发版会自动跳到 **`1.0.1`**，包含 `feat:` 则跳到 **`1.1.0`**，不会回落到 `0.4.3`。
- 仓库内 `gradle.properties` 与 `patches-list.json` 当前均已对齐为 `0.4.3`。

### 首个正式 Release 版本号对比（由 saya 拍板）

| 方案 | 优点 | 缺点 / 注意事项 | 实操步骤 |
| --- | --- | --- | --- |
| **方案 A：`0.4.3`（推荐）** | 与 PolyglotYT Xposed `0.4.3` 基线功能一一对应，用户从 Xposed 迁移心智清晰；保留 `0.x` 阶段用于后续多 YouTube 版本适配与 Batch 3 重构，成熟后再升 `1.0.0`。 | 需先清理远端误生成的 `v1.0.0` tag/Release（如仍存在），并在发版前打基线 tag 引导 `semantic-release` 留在 `0.4.x`。 | 1. 删除远端误生成的 `v1.0.0` Release 与 tag：`git push origin :refs/tags/v1.0.0`。<br>2. 在发布提交的前一个提交上打轻量基线 tag `v0.4.2`（`git tag v0.4.2 <prev_commit> && git push origin v0.4.2`），并确保最新提交含 `fix:` 或 `perf:`，手动触发 `Release` 工作流即可产出 `v0.4.3`（或直接手工创建 `v0.4.3` tag 后让后续提交从 `0.4.4` 起步）。 |
| **方案 B：`1.0.0`** | 符合 `semantic-release` 零干预默认行为，若远端仍保留 `chore: Release v1.0.0` 历史无需回退 tag；作为 Morphe 版首个公开稳定版辨识度高。 | 与上游 Xposed `0.4.3` 版本号脱节，用户可能误以为功能大幅领先 Xposed 版；若远端已有 `v1.0.0` tag，需删除旧 `v1.0.0` 后重发，否则下次会直接跳到 `1.0.1`。 | 1. 若远端已有旧 `v1.0.0` Release/tag 且未对外公开，先删除旧 Release 与 `v1.0.0` tag。<br>2. 确保 `main` 上无任何 `v*` tag 且存在至少一条 `feat:`/`fix:` 提交，手动触发 `Release` 工作流即产出 `v1.0.0` 并自动把 `gradle.properties`、`patches-list.json` 同步为 `1.0.0`。 |

### 触发方式建议
- **建议保持 `workflow_dispatch` 手动触发**（当前配置），待首次正式发版流程全绿、签名稳定且确认版本基线后，仍推荐对 `main` 保持手动触发（或仅对 `dev` 预发布开启 push 自动触发），避免日常 `fix:`/`docs:` 合并到 `main` 时未经真机回归就自动对外发版。

---

## 3. 签名接入说明（`MORPHE_SIGNING_KEY`）

### 底层机制核验（`software.morphe.patches:2.3.1`）
通过反编译 `app.morphe.patches.gradle.BundleSigning` 确认：
- **算法与格式**：Base64 编码的 **Ed25519** 密钥对；签名结果（`MorpheSig1` + SHA-256）直接写入 `.mpp` 的 ZIP EOCD Comment，不生成额外 `.asc` 文件。
- **读取优先级**：优先读取环境变量 `MORPHE_SIGNING_KEY`，其次读取仓库根目录 `morphe-signing.key`（已在 `.gitignore` 忽略）。
- **无密钥降级**：两者均未提供时，`sign()` 返回 `false` 并正常产出未签名 `.mpp`，构建不报错。
- **公钥一致性校验**：仓库根目录存在 `morphe-signing.pub` 时，签名阶段会自动校验私钥派生公钥是否匹配，不匹配则直接报错中断；`@MorpheApp/changelog` 会读取 `.releaserc` 指定的 `morphe-signing.pub` 写入 `patches-bundle.json`。

### 本地验证结果
- **无密钥构建**：`unset MORPHE_SIGNING_KEY` 执行 `./gradlew clean :patches:buildAndroid :patches:generatePatchesList --no-daemon`，`BUILD SUCCESSFUL`，产出 `.mpp` 的 ZIP Comment 长度为 `0`。
- **临时密钥签名验证**：在 `/tmp` 隔离目录生成一次性 Ed25519 密钥对，删除私钥文件后仅通过环境变量 `MORPHE_SIGNING_KEY` 调用 `BundleSigning.sign` 验证，返回 `SIGN_OK=true` 且 ZIP Comment 长度 `144` 字节；测试完毕立即销毁临时目录，无任何密钥进入仓库或交付物。

### saya 侧配置步骤
1. **本地生成密钥对**（在仓库根目录执行，切勿提交 `morphe-signing.key`）：
   ```bash
   ./gradlew :patches:generateSigningKey
   ```
   将在仓库根目录生成 `morphe-signing.key`（私钥，已由 `.gitignore` 忽略）与 `morphe-signing.pub`（公钥）。
2. **配置 GitHub Secrets**：
   - 打开 `hwsaya/polyglot-morphe-patches` → **Settings → Secrets and variables → Actions → New repository secret**。
   - Name 填 `MORPHE_SIGNING_KEY`，Value 粘贴 `morphe-signing.key` 中的完整 Base64 字符串（去除多余换行）。
   - 将私钥离线妥善备份后，可按需删除本地 `morphe-signing.key`（CI 将全程通过 Secret 签名）。
3. **提交公钥**：
   - 将 `morphe-signing.pub` 提交到仓库根目录（与 `.releaserc` 中 `"publicKeyPath": "morphe-signing.pub"` 一致）。
   - `README.md` 已写入公钥位置与校验说明，Morphe Manager 会通过 `patches-bundle.json` 自动校验签名。

---

## 4. 构建产物与 DEX 核验（v0.4.3）

- **构建命令**：`./gradlew clean :patches:buildAndroid :patches:generatePatchesList --no-daemon`（无 `MORPHE_SIGNING_KEY`，`BUILD SUCCESSFUL`）
- **`patches-0.4.3.mpp`**：
  - 大小：`439,142` 字节（`428.8 KB`）
  - SHA-256：`9b2ea6ad466d599b674ecf22ba735125b604b72fa3c6542848f5f7f08133c83c`
  - ZIP Comment 长度：`0`（未签名）
- **`extensions/polyglot.mpe`**：
  - 大小：`762,956` 字节（`745.1 KB`）
  - DEX 总类数：`918`
  - `icu/nullptr/polyglot/*` 类数：`352`
  - **`app/morphe/extension/shared` 类数：`0`**
- **资源与清单**：34 个 `polyglot_*.xml` 矢量图标、3 套多语言 `strings.xml`、`patches-list.json` 版本 `0.4.3`、仅声明兼容 YouTube `21.35.448`（`minSdk = 29`）。

---

## 5. 未实测项说明

以下项目受限于非目标约束（不实际发布 GitHub Release）与沙盒环境，尚未在真实 GitHub Actions 环境实测：
1. **GitHub Actions 实跑 `Release` 工作流**：未在 `hwsaya/polyglot-morphe-patches` 远端实际点击 `workflow_dispatch` 触发 `cycjimmy/semantic-release-action@v8`、`actions/attest-build-provenance@v4` 与 `backmerge`（`main -> dev`）任务。
2. **正式密钥签名发版与 Morphe Manager 验签**：尚未用 saya 正式生成的 `MORPHE_SIGNING_KEY` 与根目录 `morphe-signing.pub` 产出签名版 `.mpp` 并在 Morphe Manager `2.13.0` 中实测验签安装。
3. **版本标签清理与首次正式打标**：待 saya 拍板首版选 `0.4.3` 还是 `1.0.0` 后，由 saya 在 GitHub 侧执行 tag 对齐并手动触发首次发版。
