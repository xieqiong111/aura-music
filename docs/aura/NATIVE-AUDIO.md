# 原生音频链路、兼容矩阵和验收记录
基线：PrismAura TV a92287927dffdef371df92812c8de789dcad0a48；AndroidX Media3 1.11.1。以下为**软件路径与待测范围**，不是 TCL Q10L Pro 的已认证规格表。

## 运行时信号从哪儿来
- 私有库的 size、bitDepth、sampleRate、channel 来自服务端条目（若返回）；播放器显示的轨道 MIME、容器、采样率、声道、平均码率来自 Media3 选中音轨的 Format。两组不互相替代。使用原始播放接口，不等于已证明服务端字节与源文件逐字节一致。
- 系统解码器：记录 AnalyticsListener 的实际音频解码器初始化/释放与 `AudioTrack` 初始化/释放事件；Android 10+ 按系统 MediaCodecList 的 HW/SW/vendor 标记分类。低版本不根据 c2/OMX 等名字猜测。
- 解码后的 PCM：只在配置实际 AudioSink 时记录其输入与 DSP 输出精度，不把源轨标志猜成解码输出。监视 Media3 创建的真实 AudioTrack（弱引用）与 `AudioTrack.OnRoutingChangedListener`，读取 `routedDevice`；未播放或系统不报告的值标成未知。AudioTrack 编码、采样率、声道掩码及 `AudioRouteCapabilities`（结合 API 33+ `getDirectProfilesForAttributes`、`AudioDeviceInfo.audioProfiles` 与低版本 `encodings` 区分标准 ARC 与 eARC）均仅代表应用与系统声明层能力，不是物理 DAC / 功放实测输入。
- 仅对选中音轨、实际路由查询 Media3 AudioCapabilities；声明可直通 ≠ 正在直通。压缩 Offload ≠ HDMI 码流。普通 PCM 不显示 Atmos/DTS:X。媒体对象标志和最终终端显示严格按【1. 源格式】【2. 解码格式】【3. 应用输出】【4. 终端实际输入】四层分开呈现。直通/平台选择可能退到核心音轨或 PCM，最终以功放输入信息和实测为准。
- 路由发生变化时，结合 `AudioManager.AudioDeviceCallback`、`OnRoutingChangedListener` 与 450 ms 防抖 `RouteSwitchCoordinator` 合并 HDMI/eARC/CEC 握手脉冲后恢复对应设备配置（并保留低频兜底轮询）；设备标识在应用沙盒内散列，不展示地址。开机先用 Pure，直到确认实际路由；切换模式会短暂重建播放器，在可 Seek 时恢复位置，不保证无声切换。厂商 EQ、HDMI 握手和最终混音超出普通应用可观察范围。
- 可选模式：Pure：无自定义 PCM 处理器，优先高位深浮点路径与系统允许且支持 gapless 的 offload；非 bit-perfect 承诺。Surround：不安装应用 DSP，关闭压缩 offload 优先尝试系统的码流或原生解码；不会强制电视输出不支持的格式。Hi-Fi DSP：拒绝所有编码直通/Offload，要求系统输出 PCM；通过 `Float32DspAudioSink` 请求并接收系统解码出的高分辨率 PCM（含 24/32-bit/Float32），在内部双精度 DSP 后以 `PCM_FLOAT` 输出给 `DefaultAudioSink`（仅在设备不支持浮点时显式回退 PCM 16-bit）。打开 EQ 必须显式切换；退出时保留预设，不应用到直通。
- 同 UID MediaSession 读写协议；UI/遥控端不接触底层 Codec 或音频线程。原有播放与界面进程隔离未取消。FIR 仅支持有界本地 RIFF/WAV；SHA-256 重新校验，不支持网络链接/任意本地路径。A/B 循环限同一首可 Seek 曲目，约 100ms 粒度，不做 sample-accurate 声明。

## 格式矩阵
所有“可尝试”都要求**容器解析成功 + 音轨匹配系统解码或直通 + 当前输出链支持**。本轮未接入实际 TCL／AVR／USB DAC，以下 TCL 真机结果一律待测。无内置 FFmpeg、软 Dolby、软 DTS，没有 B 播放失败后自动转码的承诺。本项目不替代杜比认证。
| 格式或组合 | 软件入口和限制 |
|---|---|
| MP3、AAC | Media3 MP3、ADTS 或 MP4 等提取→系统解码；VBR/无索引文件的 seek 精度受源限制。 |
| FLAC、24-bit/192 kHz、多声道 FLAC | 原生 FLAC 容器解析；交给系统 FLAC 解码，不增加 libFLAC/FFmpeg 解码回退。24/192 和 6ch 附带自主生成的测试素材；未取得硬件输出证据。 |
| Ogg Vorbis、Opus | Ogg 或受支持容器→系统解码；AAC/Opus 蓝牙链接本身不代表应用直接输出相同编码。 |
| ALAC | M4A/MP4 alac 或 MKV A_ALAC 可被解析；需要平台实际暴露并可用的解码器。 |
| WAV/PCM，24-bit/32-bit，88.2/96/176.4/192/384 kHz | WAVE 解析器、PCM 宽度和声道格式、AudioTrack/当前路由限制均独立；高采样率文件能播放不等于未重采样。 |
| APE、WavPack | 不含对应的独立解码器；当前未新增独立 APE/WV 解封装路径，不作为可播放格式交付。 |
| DSF/DFF，DSD64/128/256 | 未实现专用 DSD/DoP 传输或 DSF/DFF 解析；不宣称 DSD 支持；无静默 DSD→PCM。 |
| AC-3 / E-AC-3 | 兼容容器中交给系统解码/当前路由的 Media3 直通检测；能否输出压缩码流必须看已初始化 AudioTrack + 终端。 |
| E-AC-3 JOC Atmos | 仅解析器音轨标记（audio/eac3-joc 或 ec+3 编码标记）才显示 JOC，不用扩展名判断；电视处理、ARC 实际携带位流分别验收。 |
| Dolby TrueHD / TrueHD Atmos | MKV A_TRUEHD、MP4 兼容 sample entry 可识别 TrueHD；通用 TrueHD MIME 不证明有 Atmos 对象，通常需兼容 eARC/AVR；对象终端状态待验。 |
| AC-4 | Media3 有 AC-4 elementary / MP4 入口，系统/路由支持决定播放；不以识别成功代替解码成功。 |
| DTS、DTS-HD HRA/MA | MKV/MP4 对应标志可交给系统；仅 DTS-HD MIME 不能确认 HRA/MA，或保证 DTS-HD 而非 core 输出。 |
| DTS:X | 支持识别解析器声明的 DTS-UHD P2 类型；常见 DTS-HD MA 内嵌 DTS:X 不能依据扩展名或通用 DTS-HD MIME 验出；不宣称已实现全类型对象识别。 |

## 验收脚本
1. 在飞牛私库导入有播放权且已知原始编码的样本；记录文件哈希、容器和源规格、电视固件、系统输出/直通设置、ARC/eARC 模式与 AVR 型号。先用电视较低音量。
2. 三个无需网络或账号的 Android instrumentation 测试在 app/src/androidTest/java/tv/prism/audio/signal/NativeSignalDeviceTest.kt。测试 APK 随带 48 kHz/16-bit 双声道 WAV、192 kHz/24-bit 双声道 FLAC、48 kHz/24-bit 六声道 FLAC。生成命令见 tools/aura/make_signal_fixtures.py，FFmpeg 仅在开发机生成自制测试素材，不进入播放器或发行 APK。
   `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=tv.prism.audio.signal.NativeSignalDeviceTest`
3. 每次播放记录：是否选中预期音轨、是否听到声音、服务解码器名称、媒体信息/已初始化 AudioTrack 编码、采样率、通道、路由、AVR 面板输入标志。192 kHz 文件若进入 48 kHz mixer 仍能正常播，但判定为已重采样或最终未知，不通过原采样率输出项。
4. AAC/FLAC 分别做 LAN 与 HTTPS Range seek、中断重连；用可信服务器日志确认 Range/Content-Range、是否转码；避免导出任何签名 URL/凭据。大库和断网另测。
5. 在内置扬声器、ARC、eARC、AVR、回音壁、USB DAC、蓝牙上分别试 Pure/DSP/Surround，切换 HDMI 热插拔。切换到 DSP 观察输出是否 PCM，切回 Surround 验证 EQ 旁路，不接受仅 DSP 开关界面截图。高规格轨道无法通过系统解码时应报错；不安装替代解码器“通过”测试。
6. 真机歌词同步、无缝曲间、30 分钟/8 小时播放和音频 underrun/CPU/掉帧需实测。实测不能由编译、模拟器或样本属性替代。可复制记录列：日期 / 固件 / 文件哈希 / 路由 / 模式 / 来源 / 解码器 / AudioTrack / 终端显示 / 听感（断音等）/ 结果。

## 技术依据
- [Android TV 音频能力与实际路由](https://developer.android.com/training/tv/playback/audio-capabilities)；[Media3 支持的基本格式和容器](https://developer.android.com/media/media3/exoplayer/supported-formats)。
- [Media3 1.11.1 DefaultExtractorsFactory](https://github.com/androidx/media/blob/1.11.1/libraries/extractor/src/main/java/androidx/media3/extractor/DefaultExtractorsFactory.java)、[Matroska 音轨映射](https://github.com/androidx/media/blob/1.11.1/libraries/extractor/src/main/java/androidx/media3/extractor/mkv/MatroskaExtractor.java)、[MP4 sample-entry 映射](https://github.com/androidx/media/blob/1.11.1/libraries/extractor/src/main/java/androidx/media3/extractor/mp4/BoxParser.java)。
- [AudioCapabilities](https://developer.android.com/reference/androidx/media3/exoplayer/audio/AudioCapabilities)、[Media3 AudioSink 配置](https://developer.android.com/reference/androidx/media3/exoplayer/audio/AudioSink.AudioTrackConfig) 和 [1.11.1 DefaultAudioSink](https://github.com/androidx/media/blob/1.11.1/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/audio/DefaultAudioSink.java)。
- [Android USB preferred mixer attributes/bit-perfect 限制](https://source.android.com/docs/core/audio/preferred-mixer-attr)，[Dolby 家庭 Atmos 技术说明](https://professional.dolby.com/siteassets/tv/home/dolby-atmos/dolby-atmos-for-home-theater.pdf)。
