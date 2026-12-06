# Aura Music：安装与快速验证

这是 PrismAura TV 的派生客户端，包名为 `music.aura.tv`（与原版 `tv.prism` 可并存）。不会改动 NAS 的音乐库目录，也不会在服务器安装插件。保留原版授权、致谢、Compose 播放页和歌词动画。

1. 将交付 APK 放入 U 盘，使用 Android TV 文件管理器安装；或者已授权的 ADB 连接使用 `adb install -r Aura-Music.apk`。只对选择的安装器临时允许“安装未知应用”，完成后关闭。
2. 启动 **Aura Music → 飞牛 → 音乐服务器**。填写连接名称、服务地址、飞牛音乐账号和密码。优先使用受设备信任的 HTTPS；局域网明文 HTTP 默认关闭，不推荐日常使用。代理应正确转发音乐服务路径和 Range 请求。不要关闭证书校验。
3. 点击登录后，打开“专辑”“艺术家”“音乐文件夹”等分类。“搜索私有音乐库”只搜索当前服务器。切换服务器不会把不同服务器的歌曲 ID 混为一体。可在连接列表原地编辑并重新校验连接信息；收藏或修改服务器歌单会同步到服务器且双端实时刷新，请只在自己的账户操作。移除连接只移除本机条目。
4. 点击歌曲使用原版队列与播放服务播放；长按歌曲可收藏/取消收藏或加入/移出服务器歌单。进入专辑、歌单或艺术家曲目列表后，可使用「播放整张专辑」「播放完整歌单」「播放全部分类」收集全部分页曲目连播（上限 50 页 / 3000 曲）。“音频链路 · DSP”打开专业面板。
5. Pure Direct 不插入应用层 DSP，但 Android/电视系统可能重采样。Surround 模式优先尝试可用的系统路径，不代表必定输出对象音频；启用均衡时需要主动切换 DSP。把音量调低后再试高增益预设，先用 Flat 比较。手机端用电视的配对入口，不要把配对链接或二维码公开。
6. 诊断时记录源音轨、解码器、实际渲染路径、Android 路由及功放屏显。文件名出现 Atmos/DTS:X 或电视“全景声”音效开关不算直通证据。ARC、eARC 及 USB DAC 应分开测试。请以交付开发日志为准；未做的真机或登录测试应标记为未验证。

## 编译

使用 JDK 17、Gradle Wrapper 9.3.1、Android SDK Platform 37.0、Build Tools 36.0.0；通过 `ANDROID_HOME` 或本地 `local.properties` 指定 SDK。执行 `./gradlew :app:assembleDebug`。不要向代码或 Git 提交 NAS 凭据、签名密钥、local.properties 或实际服务地址。开发/测试签名 APK 与后续正式发布签名不承诺可覆盖安装。没有配置 Aura 自己的更新仓库时，应用内不会安装原版 PrismAura 的 APK。

## 上游合并

保留上游 remote `https://github.com/shellvon/prismaura-tv.git`。本次基线为 `a92287927dffdef371df92812c8de789dcad0a48`。新代码按 fn、audio/dsp、audio/signal、ui/aura 及 remote 分离；完整的独立签名、更新通道与上游同步规则见 [RELEASE-AND-SYNC.md](RELEASE-AND-SYNC.md)。
