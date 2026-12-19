<img src="docs/shadowray-icon.png" alt="ShadowRay" width="96" height="96">

# ShadowRay · Android

**简体中文** | [English](README.en.md)

**[下载 Android 安装包](https://github.com/PHITIM/ShadowRay/releases/download/v0.3.4/ShadowRay-0.3.4.apk)** · [所有版本及校验文件](https://github.com/PHITIM/ShadowRay/releases) · [安装与使用](docs/USAGE.md) · [环境与打包](docs/BUILD.md) · [下载 v0.3.4 源码](https://github.com/PHITIM/ShadowRay/archive/refs/tags/v0.3.4.zip)

适用于 Android 10–16 的多协议客户端。请自备可信节点或订阅。普通用户下载 **ShadowRay-0.3.4.apk** 即可，支持 arm64-v8a、armeabi-v7a、x86 和 x86_64。源码压缩包供开发者使用。

## 产品截图

| 连接概览 | 节点管理 | 分流设置 |
| :---: | :---: | :---: |
| [![连接概览](docs/screenshots/overview.png)](docs/screenshots/overview.png) | [![节点管理](docs/screenshots/nodes.png)](docs/screenshots/nodes.png) | [![分流设置](docs/screenshots/settings.png)](docs/screenshots/settings.png) |

安卓真机截图，节点、连接状态、流量和延迟均为演示数据。点击图片可查看大图。

> 已安装早期调试版的用户请先保存节点原始链接或配置。正式版签名不同，不能直接覆盖调试版。卸载会清除本地数据，详见[迁移说明](docs/USAGE.md#升级与迁移)。

ShadowRay 是基于 Xray-core 的 Android VPN 客户端。界面使用 Kotlin 和 Jetpack Compose，系统 VPN 由 Android VpnService 建立，流量通过 TUN 交给 Xray 转发。

| 项目 | 当前配置 |
| --- | --- |
| 版本 | 0.3.4（versionCode 16，签名发布版） |
| 应用 ID | `com.kai.shadowray` |
| 兼容目标 | Android 10–16，最低 API 29，编译和目标 API 36 |
| 默认网络设置 | 规则分流、仅 IPv4、加密 DNS |
| 核心 | [libXray v26.11.9](https://github.com/XTLS/libXray/releases/tag/v26.11.9)，[Xray-core 676eaf66f8f0](https://github.com/XTLS/Xray-core/tree/676eaf66f8f0) |

## 从源码构建

详细步骤见[环境与打包指南](docs/BUILD.md)，包含 Windows、WSL2、Linux、macOS 及独立签名。

Windows 负责 Android Studio、Compose 预览、Gradle 构建和 ADB 调试。WSL2 Ubuntu 24.04 可用于下载依赖、处理规则和开发 Go 代码。使用预编译核心时无需安装 Go 或 NDK。

1. 安装 JDK 17 和 Android SDK，在 SDK Manager 中安装 Android 36 平台、Build Tools 36.0.0 和 Platform Tools。
2. 在仓库根目录执行以下命令。下载脚本依赖 Python 3 标准库，会校验发行压缩包和 AAR 的 SHA-256。辅助核心脚本会重新下载四种架构的压缩包，校验失败会停止。
3. 用 Android Studio 打开仓库根目录，选择 JDK 17 同步 Gradle。命令行构建时确保 `JAVA_HOME` 指向 JDK 17，`ANDROID_HOME` 指向 SDK，或由 Android Studio 生成本机的 `local.properties`。

```powershell
# 在 Windows PowerShell 里使用 WSL2 的 Python
wsl -d Ubuntu-24.04 --exec python3 tools/fetch_core.py
wsl -d Ubuntu-24.04 --exec python3 tools/fetch_mihomo.py

# 已在 Windows 安装 Python 3 时也可以用 py -3 分别执行上面两个脚本
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

调试包位于 `app/build/outputs/apk/debug/app-debug.apk`。连接已授权的测试手机后，可用 `adb install -r app/build/outputs/apk/debug/app-debug.apk` 安装。不同电脑生成的调试签名可能不同，覆盖安装前请确认签名一致并备份节点。

Gradle Wrapper 8.11.1、Android Gradle Plugin 8.10.1 和 Kotlin 2.1.21 已在仓库中固定。若需准备 WSL2 开发工具，可在 Ubuntu 中运行 [tools/setup-wsl.sh](tools/setup-wsl.sh)。该脚本使用 apt 安装基础工具，可能需要 sudo。

## 界面与连接状态

概览、节点和设置使用统一的深蓝色半透明面板与悬浮导航。界面通过 Compose 渐变、矢量路径和描边模拟玻璃反光，不依赖系统背景模糊。首页右上角可以进入路由设置。概览的当前节点名称默认用星号隐藏 IP，点名称或眼睛图标可切换显示，点右侧箭头打开节点列表。离开概览或应用进入后台后自动恢复隐藏。

连接期间显示本次隧道开启时长。两条速率曲线使用应用 UID 最近 24 次采样，约每秒更新一次，各自按峰值缩放，断开后清零。它们包含 ShadowRay 自身的网络流量，不代表全机流量。

## 0.3.4 更新

- 新增自适应桌面图标、Android 13 及以上的单色主题图标和 VPN 通知栏图标。上方截图来自 0.3.2，部分控件位置已有调整。
- 0.3.3 正式版可在「设置 → 软件更新 → 立即检查」升级。0.3.2 正式版请直接下载安装本版。安装会中断 VPN。

## 首次连接

1. 在「节点」页扫码、选择二维码图片，或粘贴分享链接、Base64 内容或 HTTPS 订阅地址。扫码、相册识别和点击「剪贴板」均会直接导入，订阅地址会被立即访问，请只使用可信来源。
2. 选择节点，点击「待测速」。客户端通过该节点发起到 `https://example.com/` 的 HTTPS HEAD 请求，仅显示耗时和简化错误。测试结果只代表该站点当时的可达性。
3. 在「概览」页点击「连接」，按系统提示授权 VPN。显示「已连接」代表本地核心已启动，仍需用目标应用验证实际访问。
4. 断开 VPN 后可切换、编辑或删除节点。点「编辑」可更改名称、服务器、端口、凭据、传输协议和 TLS / REALITY 参数。编辑只修改本机副本，不会写回订阅源。

### 协议与导入格式

| 节点类型 | 导入方式与限制 |
| --- | --- |
| VLESS、VMess AEAD、Trojan、Shadowsocks | 原分享链接，兼容旧版 Base64 VMess JSON |
| Hysteria2 | `hy2://` 或 `hysteria2://`，使用 libXray 解析 |
| TUIC | `tuic://`，v4 使用令牌，v5 使用 UUID 和密码。支持编辑 SNI、ALPN、拥塞控制和 UDP 转发模式 |
| WireGuard | `wg://`、`wireguard://` 或单对端配置。在「节点 → 手动」选择 64 KB 以内的 .conf，或粘贴以 `[Interface]` 开头的配置。需要 Address、PrivateKey、PublicKey、Endpoint 和 AllowedIPs。沿用应用 DNS，不执行配置内的脚本 |
| SOCKS5 | `socks5://`、`socks5h://`、`socks://`，支持用户名和密码 |
| HTTP、HTTPS 代理 | 支持 TCP CONNECT。HTTP 需写明端口。单条 HTTPS 地址请确认打开「作为 HTTPS 代理」，也可使用 `https-proxy://` 明确指定代理 |
| ShadowsocksR | `ssr://` 加 Base64 编码配置，算法、协议和混淆组合受辅助核心支持范围限制 |

TUIC 和 SSR 使用 [Mihomo v1.19.35](https://github.com/MetaCubeX/mihomo/tree/v1.19.35) 独立进程。Xray 继续处理 TUN、DNS 和分流，通过本机随机端口和临时认证连接该进程。辅助核心配置经标准输入传递，测速或连接结束后关闭进程。APK 包含 [Mihomo 许可证](app/src/main/assets/mihomo-LICENSE)。

URI 中的密码和密钥应进行百分号编码，尤其是 `/`、`+`、`@` 和 `#`。单次导入最多 500 条，重复配置会合并。HTTPS 订阅不跟随重定向，暂不定时刷新订阅。

## 路由与 DNS

| 设置 | 行为 |
| --- | --- |
| 规则分流（默认） | 中国大陆域名、.cn、.lan、.local、中国大陆 IP 和私有 IP 直连，其他流量走代理 |
| 全局代理 | 纳入 VPN 的流量通过所选节点转发 |
| 当前节点仅用 IPv4（默认开启） | VPN 仅配置 IPv4，DNS 只查询 IPv4 地址。关闭后恢复双栈 |

路由模式对所有节点生效，IPv4 开关按节点保存。两项设置均需先断开 VPN。应用自身 UID 排除在 VPN 外，避免核心的出站连接回到隧道。速率显示使用应用 UID 的流量计数。

分流会根据 HTTP、TLS 和 QUIC 中可识别的域名匹配规则，保留原始连接目的地址。加密握手、共享 CDN 和规则库时效会影响分类。直连流量使用设备的本地网络出口。

Xray 处理系统发往 1.1.1.1 和 8.8.8.8 的 53 端口查询。分流模式下，命中 `geosite:cn` 的域名优先使用阿里加密 DNS。其他查询经代理发往 Cloudflare 或 Google 的 DNS over HTTPS。应用自带 DNS 和 Android 严格私人 DNS 可能采用其他路径。

## 规则库更新

在「设置 → 分流规则库」查看版本、检查时间和更新状态，也可点击「立即更新」。

- 默认由 WorkManager 每 24 小时检查一次，实际时间取决于系统电量和网络调度。手动与自动更新默认都仅使用 Wi-Fi。
- 版本和校验摘要来自 [GitHub Releases](https://github.com/Loyalsoldier/v2ray-rules-dat/releases)，jsDelivr 提供备用版本查询和文件下载。下载新版约需 28 MB。若无法获得对应版本的可信摘要，继续使用旧规则。
- 两个文件都通过 SHA-256 校验后才发布新版本。应用保留所需的 CN 和 PRIVATE 条目，新规则在下次分流连接时加载，加载失败可回退至历史版本或内置版本。
- 内置快照为 [202612112204](https://github.com/Loyalsoldier/v2ray-rules-dat/releases/tag/202612112204)。如需复现精简过程，在仓库根目录运行 `python3 tools/pack_routes.py`，完整源文件会缓存到被 Git 忽略的 `work/` 目录。

## 测试与排查

运行单元测试前可先运行规则提取脚本。若没有完整的上游文件，比较原始规则和内置规则的集成用例会跳过。

```powershell
.\gradlew.bat :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w com.kai.shadowray.test/com.kai.shadowray.CoreSmoke
```

[CoreSmoke](app/src/androidTest/java/com/kai/shadowray/CoreSmoke.kt) 使用本地二维码、回环测试服务和模拟 TUN 验证协议导入、新增协议的核心启动、SOCKS5 / HTTP / SSR 本地数据往返、节点编辑、规则发布与回退、分流选择以及 TCP / UDP 往返。请在已断开 VPN 的测试机上运行。默认用例不访问外部节点。额外参数 `-e checkSelected true` 会通过当前节点联网，`-e tunnelTest true` 会在已授权的手机上启动约 36 秒系统 VPN。

| 症状 | 建议检查 |
| --- | --- |
| 节点可测速，网页仍打不开 | 检查实际目标域名、私人 DNS 和 IPv6 连通性。双栈下握手失败时先尝试仅 IPv4 |
| 节点编辑按钮不可用 | 先断开 VPN 并等待导入或测速结束 |
| 规则更新等待中 | 检查 Wi-Fi 限制和系统后台任务设置。更新规则不会刷新节点订阅 |

已在 Android 17 真机上进行调试。Android 10–16 为构建兼容目标，尚未完成逐版本实机测试。导入和本地测试不代表所有节点组合均已完成外网互通验证。

## 仓库结构与隐私

- [应用代码](app/src/main/java/com/kai/shadowray/) 包含 UI、节点存储、VPN 服务、核心桥接和更新任务。
- [内置资源](app/src/main/assets/) 包含精简规则及 libXray、Xray-core 和规则库的许可证。
- [工具脚本](tools/) 用于下载核心、生成规则和准备 WSL2 环境。

节点凭据保存在应用私有偏好中，未额外加密。请勿提交真实节点、订阅令牌、签名密钥、设备截图或调试日志。本仓库不包含本机 SDK 设置、预编译 AAR、APK 或用户节点。公开版不包含 AdMob 或 UMP SDK，旧广告示例移至 `extras/ads/`，不参与构建。

## 许可证与源码

Copyright © 2026 PHITIM。ShadowRay 自有代码采用 [GPL-3.0-only](LICENSE)，不提供担保。第三方组件保留各自许可，参见[组件来源与许可证](docs/THIRD_PARTY.md)。每个发布版本的源码可通过对应标签获取。
