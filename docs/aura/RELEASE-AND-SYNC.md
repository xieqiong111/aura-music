# Aura Music 发布、签名、更新与上游同步策略

本文档说明独立 fork 仓库 `xieqiong111/aura-music`（默认分支 `aura/development`，包名 `music.aura.tv`）的版本管理、应用签名、CI/CD 发布流水线以及与上游 `shellvon/prismaura-tv` 的增量同步规范。

## 1. 应用标识与独立共存

- **包名**：`music.aura.tv`（区别于上游 `tv.prism`，可在同一台电视并存安装）
- **产物名称**：`Aura-Music.apk`
- **默认更新源**：`xieqiong111/aura-music` GitHub Releases（若仅本地使用并禁用应用内检查更新，可在构建时附加 `-PauraDisableUpdates=true`）
- **应用内更新校验**：`app/src/main/java/tv/prism/updates/AppUpdates.kt` 校验 HTTPS 下载地址、ZIP/APK Magic、以及与已安装版本一致的签名摘要后交由系统安装器。

## 2. 版本管理规范

版本定义位于 [gradle.properties](../../gradle.properties)：

- `appVersionCode`：单调递增整数（当前基线 `13`）
- `appVersionName`：语义化版本号（如 `0.13.0`；发布候选或自定义构建可配合 tag 如 `v0.13.0-aura.1`）

建议流程：
1. 在 `aura/development` 完成模块开发并通过全量 CI 门禁。
2. 提升 `appVersionCode` 与 `appVersionName`，更新 [CHANGELOG.md](../../CHANGELOG.md)。
3. 打 `v<version>` tag 推送或手动在 GitHub Actions 触发 `release.yml`（先跑 `dry_run=true` 验证构建与签名，再设为 `dry_run=false` 正式发版）。

## 3. 应用签名与 Secrets 配置

[app/build.gradle.kts](../../app/build.gradle.kts) 与 [.github/workflows/release.yml](../../.github/workflows/release.yml) 优先读取 Aura 独立签名 Secrets，仅在缺失时回退历史 `PRISM_*` 变量：

| GitHub Secret / 环境变量 | 说明 |
|---|---|
| `AURA_KEYSTORE_BASE64` | PKCS12 / JKS Keystore 文件的 Base64 编码 |
| `AURA_KEYSTORE_PASSWORD` | Keystore 密码 |
| `AURA_KEY_ALIAS` | 签名密钥别名 |
| `AURA_KEY_PASSWORD` | 私钥密码 |

> [!CAUTION]
> **签名一旦首次正式发布即需长期沿用**，切勿丢失 Keystore 或将密钥文件、密码提交至仓库或放在 `local.properties` 之外的可追踪目录；不同签名 APK 无法覆盖升级。

本地发布验证构建可使用：
```sh
base64 -i aura-release.jks | pbcopy
```
将内容存入仓库 Settings → Secrets and variables → Actions。若未提供签名 Secrets，Release 工作流仍可构建并检验 `latest.json`、`SHA256SUMS.txt` 与 R8 mapping，但生成的为未签名产物（`signed=false`），不会用于覆盖升级。

## 4. GitHub Actions 工作流矩阵

- **[.github/workflows/ci.yml](../../.github/workflows/ci.yml)**：在 `push` / `pull_request` 命中 `aura/development` 或 `main` 时自动执行：
  1. `./tools/aura-dsp/run.sh`（14 组纯 JVM DSP 测试）
  2. `./tools/aura-dsp/check-media3.sh`（Media3 1.11.1 适配器与 24-bit Float32 精度检验）
  3. `./tools/aura/test-fnwire.sh`（飞牛协议签名 / Range / 5xx 重试向量）
  4. `:app:testDebugUnitTest`、`:app:lintDebug`、`:app:assembleDebug`、`:app:assembleDebugAndroidTest`、`:app:verifyReleaseGuardrails`、`:release-smoke:assembleMinified`
  5. 上传 Debug APK、AndroidTest APK、R8 Smoke APK 及单测/Lint 报告 Artifact
- **[.github/workflows/release.yml](../../.github/workflows/release.yml)**：响应 `v*` Tag 推送或 `workflow_dispatch`（支持 `dry_run` 与自定义 `release_tag`），全门禁通过后产出 `Aura-Music.apk`、`latest.json`、`mapping.txt.gz`、`SHA256SUMS.txt`。
- **[.github/workflows/pages.yml](../../.github/workflows/pages.yml)**：同步跟踪 `aura/development` 与 `main` 分支文档站点构建。

## 5. 上游同步策略（`shellvon/prismaura-tv`）

1. **Remote 约定**：
   - `origin`：`https://github.com/xieqiong111/aura-music.git`（主开发/发版仓库）
   - `upstream`：`https://github.com/shellvon/prismaura-tv.git`（只读上游参考）
2. **代码边界隔离**：
   - Aura 新增与增强能力集中在 `tv/prism/fn/*`、`tv/prism/audio/dsp/*`、`tv/prism/audio/signal/*`、`tv/prism/ui/aura/*`、`tv/prism/remote/AuraPhone.kt` 及 `docs/aura/*`。
   - 对上游共享文件（如 `MainActivity.kt`、`PlaybackService.kt`、`PrismApp.kt`、`AppUpdates.kt`、`phone_remote.html`、`app/build.gradle.kts`）采取最小侵入挂点原则，不重写原版播放器/歌词动画/队列主体逻辑。
3. **标准同步步骤**：
   ```sh
   git fetch upstream
   git checkout -b sync/upstream-$(date +%Y%m%d) aura/development
   git merge --no-ff upstream/main
   ```
   合并冲突时务必核查以下 6 项不可被上游覆盖的定制配置：
   - `app/build.gradle.kts` 中 `applicationId = "music.aura.tv"`、`updateRepository = "xieqiong111/aura-music"`、`AURA_KEYSTORE_*`、`APK_NAME`
   - `.github/workflows/{ci,release,pages}.yml` 中分支触发器与包名产物名
   - `PlaybackService.kt` 中 `AuraSignalEngine` 与 `RouteSwitchCoordinator` 生命周期及 `AudioDeviceCallback`
   - `MainActivity.kt` 中 `toggleFavorite` 与 30s 飞牛播放记录上报
   - `PrismApp.kt` 中「飞牛」顶部导航入口
   - `phone_remote.html` 中 `#aura-card` 面板脚本及 issue 反馈链接
4. 解决冲突后运行全套 JVM / Media3 / JS / Gradle 单测与 R8 Guardrails 验证无误后再合并回 `aura/development`。
