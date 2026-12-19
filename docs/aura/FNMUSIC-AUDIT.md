# 飞牛音乐接入审查与交接（2026-12-05 UTC）

## 实际来源与许可

已克隆并检查以下仓库；SHA 是本次检出快照；发行版本来自 GitHub release API，而非推断自分支。代码可读不等于允许直接复制。没有安装或调用真实 NAS，也未将任何私有曲库、域名、密钥或账号写入测试。

| 项目 | 本次 checkout | 当日 Latest Release | 适用范围与本次处理 |
|---|---|---|---|
| [PrismAura TV](https://github.com/shellvon/prismaura-tv/tree/a92287927dffdef371df92812c8de789dcad0a48) | a922879 | v0.12.0 | MIT。以该提交二次开发，保留上游版权，原播放器/歌词/队列/扫码遥控不替换。 |
| [seasonyuu/FnMusic](https://github.com/seasonyuu/FnMusic/tree/a5758c395ef89df28e8c9bf9bb98476d7161f536) | a5758c3 | v0.4.1 | Apache-2.0；仅其作者有权授权的内容，见 LICENSE-SCOPE.md。FnSign.kt 适配了 Authx.kt 的兼容性签名，保留署名及 Apache 许可，未引入第三方图标/字体/商标/演示封面。 |
| [回声台](https://github.com/QiaoKes/fn-music-tv/tree/f25f1aceb5617bf20e94f97190a0b6229083a5c1) | f25f1ac | v1.1.2 | GPL-3.0，独立参考 TrimMusicApi.kt 对 list/stream 的实际调用；未复制代码。 |
| [FeiNiuMusic](https://github.com/kuilei0926/FeiNiuMusic/tree/cbb20d018597d07a076f90dd61c029d698c60da6) | cbb20d0 | v1.7.1 | 根目录未见主 LICENSE；README 指向 NagoMusic 上游，部分代码另有许可。仅核对公共端点、流派检索和云盘临时跳转行为；不复制实现或资源。 |
| [FnMusicEnhance](https://github.com/kuilei0926/FnMusicEnhance/tree/481058cc6a1d4429cc825f27ffd4d977b826bdd2) | 481058c | v2.0.3 | 服务端扩展，含外部搜索及导入，不等同于原生音乐库 API；无清晰主项目许可，仅检查清单与入口，未捆绑、部署或请求它。 |
| [fn-music-bridge](https://github.com/qianlipp/fn-music-bridge/tree/ad9ce203cbb7fdb54f9404a7abb2df605893f388) | ad9ce20 | 3-修复端口识别，支持手动调整 | AGPL-3.0。检查其协议桥和播放记录映射作为旁证；不复制或运行桥接服务。 |

私有协议的主要证据是 [FnMusic/api.md](https://github.com/seasonyuu/FnMusic/blob/a5758c395ef89df28e8c9bf9bb98476d7161f536/api.md) 和该提交的 core/network DTO/请求。上游作者的实服验证≠本 APK 在你的 NAS 上验证。没有稳定官方公开 ABI；不同飞牛音乐版本或反代可能返回不同字段，接入错误不会标成“成功”。

## 工作方式

电视新增和编辑共用连接页。输入时只做本地解析，点「连接」才发起请求。直连先匿名检查音乐首页，必要时检查未登录的 `user/me` 响应。飞牛 ID 复用 FN Connect 中继激活结果。登录时使用上一步选定的地址，在返回令牌且 `user/me` 校验成功后写入本机。编辑连接时只有同一音乐服务地址可以留空沿用原密码，改域名、端口、协议、路径或飞牛 ID 需要重新输入。未更改手机遥控协议，账号在电视端输入。

简写内网 IP 按[飞牛默认端口](https://help.fnnas.com/articles/v1/settings/port-customization)处理。明确填写完整 URL 时按其协议和端口执行，证书失败不会降级。公网和域名只接受 HTTPS。飞牛 ID 采用项目已有的 6–64 位字母、数字、下划线及短横线校验。

- 「飞牛音乐」连接飞牛音乐应用账号；可保存多个地址/账号，组合 ID 区分同一 GUID 在不同库的歌曲，并支持在设置中原地编辑并重验连接信息（保留缓存配额与可选原密码）。优先使用 HTTPS；局域网 HTTP 需明确启用，仅接受具体内网 IP。未提供跳过证书校验选项。反代须正确转发 /music/（或子路径 /prefix/music/）。普通 fnOS 网页 SSO 与音乐应用密码登录并非相同协议，未证明能直接用只支持网页 SSO 的账号。
- FN Connect 实现 fnos.net/FNID/music/ 定位、仅可信域名后缀（`.fnos.net` / `.5ddd.com`）的 HTTPS relay 多节点按序故障切换及旧版 mode cookie；未在用户网络与真实中继做 E2E。无 token refresh 契约，401 或中继短暂不可达时使用保存的密码摘要重新登录并重探测节点，只读 GET/查询接口支持有限次数网络抖动与 408/429/502/503/504 自动退避重试；非幂等 POST 写操作绝不自动重放，避免重复写入。密码摘要等同敏感凭据，连同 token、地址、用户标识用 Android Keystore AES-GCM 存入 noBackupFilesDir，运行日志不输出密码、URL 签名、Cookie、原始服务器错误消息。
- 曲目、专辑、艺术家、曲风、收藏、歌单、历史、最近添加、文件夹等使用已知接口；目录列表接入分服务器 bounded LRU + TTL 元数据缓存（5 分钟 / 每服 128 页，跳过 RANDOM，支持手动“刷新（清缓存）”）。专辑艺术家从分页的专辑 artists 派生，不能证明服务器完整独立提供该索引；展示服务端 GUID，保留合辑/多碟/多艺术家，不按同名合并专辑。提供全专辑/完整歌单/全分类 `collectAllTracks` 收集连播（最多 50 页 / 3000 曲，截断明确报错）；播放次数仅使用服务端提供的数值，超过上限不默默截断。
- 默认请求 track/stream 而非 track/transcode，从不偷偷降采样。源规格来自 API 曲目/metadata，和实际输出区分；没有证据不称位完美，不把服务器请求的“原始”当作传输字节证明。MediaItem、历史和队列仅保存本机可解释的不可路由占位 URL，不含用户名/密码/令牌。压缩流从响应字节交给现有系统播放链路。HTTPS 公网临时媒体跳转剥离 NAS 认证，只读跟随有限次数，拒绝 HTTPS 降级或 DNS 指向本机/内网；其他不受支持的跳转会报错。
- Range 请求验证 206 和 Content-Range；非零位置收到 200 明确报错而不播放错误的字节。`FnStreamReader` 在音频流中途发生网络异常或提前 EOF 时按当前字节偏移自动执行最多 2 次 `Range` 重连，并严格校验 `ETag`/`Last-Modified` 与总长度未变化（内容变更则立即中断并提示重新打开）；精确拖动仍取决于原始文件/容器索引及解封装器，断网时不宣称可离线播放。
- 音频缓存默认关；每服务器可选 64/256/512 MiB Media3 LRU。每次打开先核验已认证的字节 0：必须具备强 ETag 或 Last-Modified 并有完整大小，否则旁路。缓存键含随机账号 ID、曲目 ID 与版本标识的哈希。私有缓存不含凭据，关闭或删除账号后清理；使用中的缓存延至最后读者关闭，异常退出在下次启动清理。不缓存长期离线解锁，不承诺服务器物理文件永远不变。
- 使用飞牛选定的本地歌词、原封面；LRC、增强逐字/TTML、翻译和注音保留 PrismAura 的解析与动画。逐字、翻译、注音取决于服务端返回，不能从逐行歌词虚构逐字时间。在线歌词来源只有设置允许才后备。可修改歌单/收藏并按真实播放满 30 秒记录，未调用磁盘文件删除、服务器重扫、管理用户或转码接口。

## 验证与跟进

1. 实际 JVM HTTP mock / 签名测试记录见 FN-WIRE-TESTS.txt；tools/aura/test-fnwire.sh 可复现。请求真实穿过本机 loopback，未使用 NAS 凭据。覆盖签名、编码、Cookie、401/业务错误、Range、有限同源媒体跳转、拒绝跨源明文地址。
2. app/src/androidTest/java/tv/prism/fn/FnSessionDeviceTest.kt 是独立 Android 测试入口，使用虚构账号、进程内 MockWebServer、真实 Android Keystore 与 Media3。是否实际执行以总报告为准；只有测试源码不能算用例通过。
3. 真机验收：在电视新增**音乐应用账户**→浏览两张同名不同 GUID 专辑→播放真实原始 FLAC→跨长文件定位→切到下一首→本地 LRC 优先→核实收藏/临时歌单/播放记录服务端变化→切换账号/断网重连、重新登录与对方库隔离。需用户自己的网络/设备；没有在生产 NAS 自动写歌单或安装 APK。
4. 不支持或无法确认的响应（网页 SSO、历史登录凭据失效、无可用范围、未授权文件夹、错误重定向、缺少流派端点等）报告清楚，不转到第三方下载。FN Connect 老/新中继、客户端版本兼容、实际采样与无缝、唱片混合目录、网络恢复后端状态、真机热插拔待测。
