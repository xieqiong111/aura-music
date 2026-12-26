# Aura Music

**专为 Android TV / TCL Q10L Pro 客厅大屏与私有无损音乐库打造的 PrismAura TV 增强分支**

`music.aura.tv` · 基于 [shellvon/prismaura-tv](https://github.com/shellvon/prismaura-tv)（`a9228792`）增量演进  
保留原版播放页、逐字歌词动画、氛围画框、播放队列与局域网手机扫码交互

[核心增强](#核心增强) · [诚实边界](#诚实边界与系统限制) · [构建与验证](#构建与验证) · [发布与上游同步](docs/aura/RELEASE-AND-SYNC.md) · [文档索引](#文档索引)

---

## 4K 电视显示

当电视给应用分配 3840×2160 或更大的窗口时，播放器会自动适配低密度电视的文字、焦点和布局，保留系统字体缩放。播放大图会尝试请求 1024 像素的飞牛封面，失败时回落到 512 像素。在「设置 → 关于」查看实际窗口像素。应用不修改系统输出模式。

## 电视端导航

首页显示最近添加、最近播放、随机精选和常听排行。曲库按专辑、歌曲、艺术家、文件夹和流派浏览。搜索和「我的」使用当前服务器，长按歌曲可插播、加入队列、收藏或添加到歌单。原有扩展入口保留在「设置 → 服务器 → 其他音源与本地音乐」。

## 连接飞牛音乐

打开电视端首页，在同一栏输入服务器地址或飞牛 ID，选择「连接」。已有曲库时可从「设置 → 服务器 → 管理音乐服务器 → 添加服务器」进入。找到服务后，首次登录需要飞牛音乐账号和密码。连接名称可以留空。

- 内网示例 `192.168.1.8` 默认使用 HTTPS 5667。在可信局域网开启「允许局域网 HTTP」可使用 HTTP 5666。端口改过时请在地址后填写端口。
- 域名示例 `nas.example.com` 默认使用 HTTPS 443。完整网址按原协议、端口和路径连接，例如 `https://nas.example.com:8443/proxy`。应用会补齐 `/music/`。
- 飞牛 ID 示例 `mynas01`。先在 NAS 开启 FN Connect，电视端直接填写 ID 即可。无点号的单独主机名可加 `https://` 指定直连。

## 核心增强

- **飞牛音乐（FnMusic）深度适配（TV + 手机 H5 双端同步）**
  - 多服务器独立隔离、Android Keystore AES-GCM 加密凭据持久化、原地编辑连接信息与凭据校验（保留已有缓存与历史密码选项）。
  - FN Connect 中继多节点探测与顺序故障切换（仅限 `.fnos.net` / `.5ddd.com` HTTPS 域）。
  - 幂等读取接口网络抖动/502/503/504 自动退避重试与 401 重登录恢复（绝不自动重放写操作 POST，防重复收藏/加歌单）；音轨流读取器（`FnStreamReader`）支持播放中途断流按 `Range` 自动重连并核验 `ETag`/`Last-Modified` 一致性。
  - 分服务器 bounded LRU + TTL 目录缓存（5 分钟 TTL、每服最多 128 页、跳过随机电台），支持全专辑 / 完整歌单 / 艺术家 / 流派全量收集连播（上限 50 页 / 3000 曲，截断报错不静默残缺）、刷新清缓存以及跨页面收藏/歌单状态实时同步。
- **高精度 Float32 PCM DSP 引擎（Media3 1.11.1）**
  - 通过 `Float32DspAudioSink` + `AuraAudioProcessor` 绕过 Media3 `DefaultAudioSink` 在 `enableFloatOutput=true` 时跳过用户处理器、以及在关闭时将高位深 PCM 降至 16-bit 的限制：8/16/24/32-bit 与 Float32 线性 PCM 直接进入双精度 DSP 运算，并以 `PCM_FLOAT` 送入后端 `AudioTrack`（仅在设备不支持浮点时显式回退 PCM 16-bit 并在诊断页如实标注）。
  - 支持 32 段双精度 RBJ PEQ、10/15/31 段 GEQ、AutoEq / Equalizer APO 导入、≤ 512 KiB RIFF/WAV 零延迟分段卷积 FIR、Track/Album ReplayGain（带 Peak 防削波）、声道矩阵与联动 DRC/限幅器、32 频带谱与电平读数、A/B 区间循环。
- **eARC / Dolby Atmos / TrueHD / DTS-HD / DTS:X 能力检测与 4 层信号诊断**
  - 区分标准 HDMI ARC 与 HDMI eARC 路由，综合 Android API 33+ `AudioManager.getDirectProfilesForAttributes`、`AudioDeviceInfo.audioProfiles` 与低版本 `encodings` 生成能力矩阵。
  - 音频工作台与手机 H5 严格分四层呈现：**【1. 源格式】 → 【2. 解码格式】 → 【3. 应用输出】 → 【4. 终端实际输入】**，绝不将文件名、曲库登记或源码参数伪装成终端 bit-perfect 或功放已激活对象音频。
- **TCL Q10L Pro 大屏遥控焦点与事件驱动路由切换**
  - 为 `AuraLibrary`、`AuraAudioPanel`、`AuraEqEditor` 纵向滚动容器接入单次边缘对齐规格 `rememberEdgeBringIntoViewSpec(12.dp)`，并以 `ChoicePopup` 替代横向多芯片行，避免左右键被横向焦距拦截、杜绝长按上下键抖动回弹。
  - 统一列表返回直达顶部导航菜单、随时直达底部迷你播放条；结合系统 `AudioManager.AudioDeviceCallback`、`AudioTrack.OnRoutingChangedListener` 与 450 ms 防抖状态机 `RouteSwitchCoordinator` 合并 HDMI/eARC/CEC 握手抖动。
- **视觉、体验与双端协同（v0.13.1 – v1.4.0）**
  - **液态玻璃主题（`glass`）与 4K 性能优化**：电视端采用预烘焙极光背景、合并高光玻璃材质与 `drawWithCache` 缓存画笔，播放页 HUD/圆形按钮/菜单同步深度玻璃化；手机遥控端仅在固定顶栏/底栏/弹层启用轻量模糊，滚动卡片采用零模糊渐变玻璃。
  - **Apple Music 风格背景与歌词翻译增强**：电视与手机同步支持随封面色变动的 4 角动态背景、歌词关闭开关、放大沉浸模式、行内翻译识别（按 QQ 音乐样式置于歌词下方）以及开启翻译时的多词源智能优选。
  - **睡眠定时与飞牛曲库排序**：TV 与手机遥控双端同步支持 15/30/45/60 分钟及「播完本首」睡眠定时（到点自动暂停并熄屏）；飞牛曲库支持按默认/歌名/歌手/时长或名称排序。
  - **GitHub 代理与一键测速**：电视与手机均支持 HTTP、SOCKS5 代理及 HTTPS 加速反代前缀，并内置一键连通性与延迟测试（不影响飞牛 NAS，保留 SHA-256 校验）。
  - **独立手机遥控 App（`Aura-Remote.apk`）**：`music.aura.remote` 原生支持 Camera2 扫码连接、mDNS 局域网发现、断线/换 IP 自动重连、通知栏快捷切歌控制（上一首 / 播放暂停 / 下一首）与应用内自更新（含可选 GitHub 代理）。
- **保留原版 PrismAura TV 体验与进程隔离**
  - 完整保留原版播放器 UI、逐字歌词动效、OLED 防烧屏画框、聚会点歌台与三进程架构（UI 主进程、`:player` 播放进程、`:plugins` 插件进程）；纯使用 Android 系统解码器，不捆绑 FFmpeg 或软解库。

---

## 诚实边界与系统限制

- **不承诺端到端 bit-perfect**：Android TV 混音器、厂商音效后处理与电视音频策略位于应用进程之外，应用层无法读取功放/回音壁芯片的实际输入，面板第 4 层始终如实标注为未知。
- **格式识别 ≠ 硬件直通成功**：容器或音轨可被识别并移交系统，但 TrueHD Atmos、DTS:X、多声道 PCM 及 192 kHz 输出是否生效取决于 TCL 固件、HDMI/eARC 线材握手与功放解码能力。
- **不含私有音乐库或转码服务**：仅适配标准公开客户端协议，不捆绑插件、订阅源或音频文件；无真实 TCL TV / AVR / NAS 连接时，任何 JVM 编译、单测或模拟测试均不代表真机硬件验收。

---

## 构建与验证

环境要求：JDK 21（或 JDK 17）、Android SDK Platform 37.0、Build Tools 36.0.0。项目自带 Gradle Wrapper 9.3.1。

```sh
# 1. Pure JVM DSP 14 套件
./tools/aura-dsp/run.sh

# 2. Media3 AudioProcessor 精度与格式适配校验
./tools/aura-dsp/check-media3.sh

# 3. FnMusic 签名 / 协议向量 / 5xx 重试自检
./tools/aura/test-fnwire.sh

# 4. Android 单元测试、Lint 与全量构建
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest

# 5. R8 / ProGuard 缩减与 Release 安全护栏校验
./gradlew --no-daemon :app:verifyReleaseGuardrails :release-smoke:assembleMinified
```

> 若宿主机在 JDK 21 下 TLSv1.3 访问 Google Maven / Maven Central 发生连接重置，可为 `./gradlew` 附加 `-Dhttps.protocols=TLSv1.2 -Djdk.tls.client.protocols=TLSv1.2`。

---

## 文档索引

- [独立发布、签名、更新渠道与上游同步策略](docs/aura/RELEASE-AND-SYNC.md)
- [飞牛音乐接入审查与约束说明](docs/aura/FNMUSIC-AUDIT.md)
- [Aura PCM DSP 工程与测试记录](docs/aura/DSP-ENGINE.md)
- [原生音频链路、能力矩阵与真机验收脚本](docs/aura/NATIVE-AUDIO.md)
- [电视音频工作台使用与边界说明](docs/AURA-TV-AUDIO.md)
- [安装与快速验证指南](docs/aura/INSTALL.zh.md)
- [手机遥控使用说明](docs/PHONE-REMOTE.zh-CN.md)

---

## 许可与致谢

- 主工程沿用上游 [MIT License](LICENSE)，保留原版版权归属与致谢声明（[shellvon/prismaura-tv](https://github.com/shellvon/prismaura-tv)、[MusicFree](https://github.com/maotoumao/MusicFree)、Compose for TV、AndroidX Media3 等）。
- 飞牛音乐签名适配保留 [seasonyuu/FnMusic](https://github.com/seasonyuu/FnMusic) 的 Apache-2.0 署名与许可文件（见 `app/src/main/assets/licenses/FnMusic-Apache-2.0.txt` 与 `FnMusic-NOTICE.txt`）。
- 其他第三方开源许可声明见 `app/src/main/assets/THIRD_PARTY_NOTICES.txt`。
