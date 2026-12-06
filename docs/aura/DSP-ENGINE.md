# Aura PCM DSP: 工程与验收记录

## 模块边界
包 `tv.prism.audio.dsp` 是 **PCM 后处理**，不解析音乐容器，不解码 Dolby/DTS、FLAC 或 DSD，不启动转码。UI、远端与服务必须通过同 UID 的受控消息同步；不要将 UI 进程的静态变量当作播放进程状态。只把 `AuraAudioProcessor` 装入 DSP 路径，纯直通模式不经过本模块。系统、输出设备以及音轨实际结果应由路由层观测，代码不推测 DAC 的位深或端到端 bit-perfect。

## 能力与限制
- PEQ 32 段上限，七种 RBJ 双二阶类型；20 Hz–20 kHz、±24 dB、Q 0.1–20，实际中心限制在 0.49 Fs 以下；Preamp -30..+12 dB。内部系数、滤波状态及累计计算均为 double。曲线由复数传递函数的幅值求得，合成响应包含前级。建议前级是 2048 点对数扫频加中心/边界检查的估算，不等于保证真峰值不会削波。
- GEQ 10/15/31 个标准中心频率，可编辑的 Flat、Pop、Rock、Jazz、Classical、Vocal、ACG、J-Pop、Bass Boost。PEQ/GEQ 都产生一份替代预设，不隐式叠加。
- `DspPreset.parseApo` 支持 AutoEq ParametricEQ/Equalizer APO 中的 Preamp 和 ON/OFF PK、LSC、HSC、LPQ、HPQ、NO、BP 行，或 `frequency,gain,q` 的三列文本表。拒绝脚本、Include、未知命令以及超过 32 段的文件。不导入 AutoEq 整库，不支持 APO 的所有 DSP 指令。`DspJson` 使用有版本的有限 JSON schema，拒绝未知键、不支持的版本及非数值。
- `WavImpulse.read` 只接受标准未压缩 RIFF/WAVE PCM16/24/32、IEEE float32，1/2 声道、8–384 kHz、最多 1 MiB/32768 源帧。**这只用于校正脉冲**，不是音乐软件解码器。单声道 IR 可应用到立体声，两声道 IR 独立处理 L/R；多声道布局拒绝 FIR。声道映射/极性/独立电平可用于最多 32 声道 PCM，立体声平衡、合成单声道和 Crossfeed 不改多声道内容。
- FIR 为 128 taps 时域头 + 256 点 FFT 的分块尾部，没有额外的块等待延时；IR 本身的相位/延时仍存在。可显式 trim 源帧补偿已知延时；不盲猜群延时。IR 与音频采样率不同时仅对 IR 做有界窗化 sinc 转换；音乐 PCM 采样率不变。48 kHz 默认 8192 taps 上限，高采样率下按预算缩短允许的上限（不会静默截断 IR）。已有 FIR 在格式切换时不支持的原因通过 `meters().firReason` 返回；当前路由过载时连续三个约 250 ms 窗 >70% PCM 时间预算才平滑淡出 FIR，其余处理保留。没有向正常文件尾后添加混响尾音。
- Track/Album ReplayGain：读取已有元数据，不做响度扫描，不将缺失的 album tag 默认为逐曲校正。存在合法 peak tag 时，防削波限制 ReplayGain 增益；后续 EQ/IR 仍会改变幅度。可选独立前级、声道平衡/极性/交换/增益、Crossfeed、零前瞻联动峰值限幅、带 attack/release 的联动压缩。默认不启用任何增强。
- 实时配置交叉淡化 20 ms，音频回调不做文件/网络访问、每样本不分配对象；准备好新参数后原子交接，不在控制线程上突变滤波系数。通过 `Float32DspAudioSink` + `AuraAudioProcessor` 接收系统解码出的 8/16/24/32-bit（含 BE）与 Float32 PCM，在 double 域运算后以 `PCM_FLOAT` 送至支持浮点输出的 `DefaultAudioSink`/`AudioTrack`（`AudioProcessingPipeline` 内置 `TrimmingAudioProcessor` 避免二次裁剪；仅在设备 `AudioSink` 明确拒绝 `PCM_FLOAT` 时回退 `PCM 16-bit` 并在诊断里诚实标示）。
- `meters()` 返回 `pcmEncoding`（DSP 输入）与 `outputPcmEncoding`（DSP 输出），`peak`/`RMS` 为最近一个 PCM 缓冲的采样读数，不是 true peak；超限样本计数自 flush 起累计。可按需调用 `spectrumDb(8..64)` 获第一声道 2048 帧 Hann 窗对数频带（dBFS，未就绪返回空）；不是麦克风声压。启动/暂停/布局切换应区别“无信号”与真实输出已测。
- 其中某设置是否在 TV/手机入口以及真实系统音轨上生效，须以最终集成报告为准；库里的方法不自动等同于遥控或硬件功能。

## 可复现验证
使用 JDK 17：
1. `./tools/aura-dsp/run.sh`：纯 JVM 的 14 组数学及格式检验，包括 168 个正弦传递函数比对和 9 种长度的直接卷积对照。
2. Gradle 已缓存应用依赖后设置 `ANDROID_HOME`、`GRADLE_USER_HOME` 并执行 `./tools/aura-dsp/check-media3.sh`；也可提供 `MEDIA3_AAR`、`ANDROID_JAR`、`GUAVA_JAR`。它用真正的 Media3 1.11.1 BaseAudioProcessor 执行内存 PCM（非 AudioTrack）：65536 个 PCM16 码值、20ms 参数渐变、格式切换、float 防削波及 AC-3 输入拒绝。控制台证据见 DSP-TESTS.txt。
3. 设备测试 `tv.prism.audio.dsp.DspAndroidTest` 覆盖 Android org.json 和媒体处理器切换。没有设备运行结果时必须标记待验证。桌面 JVM 测试不代表 TCL 电视声音质量、Dolby 授权、eARC、USB DAC 采样率或长时间无爆音。
4. 建议 TCL 真机以 -18 dBFS 正弦扫频加外接分析仪，检查导入 PEQ、ARC/eARC 重协商、路径切换与短时间响应；在真实 IR、4K 歌词和大曲库并行时统计 underrun/CPU。

## 依据与来源
- [Android Media3 AudioProcessor](https://developer.android.com/reference/androidx/media3/common/audio/BaseAudioProcessor)，1.11.1 Google Maven artifact 实测。
- [W3C Audio EQ Cookbook](https://www.w3.org/TR/audio-eq-cookbook/)，根据公开传递函数独立实现并作数值验算。
- [AutoEq](https://github.com/jaakkopasanen/AutoEq) 只作为文本格式参考；2026-12-05 核实公开 HEAD `7ae0f56d53074872b028649617a22bbb4232feb7`，MIT，GitHub API 未设 latest release。不包含该仓库软件实现、耳机曲线或第三方测量数据。
