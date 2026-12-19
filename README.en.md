<img src="docs/shadowray-icon.png" alt="ShadowRay" width="96" height="96">

# ShadowRay · Android

[简体中文](README.md) | **English**

**[Download the Android APK](https://github.com/PHITIM/ShadowRay/releases/download/v0.3.4/ShadowRay-0.3.4.apk)** · [Releases and checksums](https://github.com/PHITIM/ShadowRay/releases) · [User guide](docs/USAGE.en.md) · [Build guide](docs/BUILD.en.md) · [Source ZIP](https://github.com/PHITIM/ShadowRay/archive/refs/tags/v0.3.4.zip)

ShadowRay is a multi-protocol VPN client for Android 10–16. Bring your own trusted server or subscription. Download **ShadowRay-0.3.4.apk** to install on arm64-v8a, armeabi-v7a, x86, or x86_64. The app interface is in Chinese. The [user guide](docs/USAGE.en.md) pairs English instructions with the labels on screen.

## Screenshots

| Overview | Nodes | Settings |
| :---: | :---: | :---: |
| [![Overview](docs/screenshots/overview.png)](docs/screenshots/overview.png) | [![Nodes](docs/screenshots/nodes.png)](docs/screenshots/nodes.png) | [![Settings](docs/screenshots/settings.png)](docs/screenshots/settings.png) |

Captured on Android with sample nodes, simulated connection status, and illustrative traffic and latency data. Select an image to enlarge it.

> **Moving from a debug build?** Save your original links, keys, and manual edits first. The release uses a different signing certificate. Uninstalling the old app deletes its local data. See [Upgrades and migration](docs/USAGE.en.md#upgrades-and-migration).

ShadowRay uses Kotlin and Jetpack Compose. Android’s VpnService creates a TUN interface and passes traffic to Xray.

| Setting | Value |
| --- | --- |
| Release | 0.3.4, versionCode 16 |
| Application ID | `com.kai.shadowray` |
| SDK | Minimum API 29, compile and target API 36 |
| Defaults | Rule-based routing, IPv4 only, encrypted DNS |
| Core | [libXray v26.11.9](https://github.com/XTLS/libXray/releases/tag/v26.11.9), [Xray-core 676eaf66f8f0](https://github.com/XTLS/Xray-core/tree/676eaf66f8f0) |

## Build from source

Install JDK 17, Python 3, Android SDK Platform 36, Build Tools 36.0.0, and Platform Tools. Set `JAVA_HOME` and `ANDROID_HOME`. From the repository root on Linux or macOS, run the following commands.

```sh
python3 tools/fetch_core.py
python3 tools/fetch_mihomo.py
chmod +x gradlew
./gradlew --max-workers=2 :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The scripts verify the pinned downloads. The debug APK is in `app/build/outputs/apk/debug/`. See the [build guide](docs/BUILD.en.md) for Windows, WSL2, Android Studio, release signing, and troubleshooting. The project pins Gradle 8.11.1, Android Gradle Plugin 8.10.1, and Kotlin 2.1.21.

## Changes in 0.3.4

- New adaptive launcher icon, monochrome themed icon for Android 13 and later, and VPN notification icon. Screenshots above show 0.3.2 and some controls have moved.
- On the official 0.3.3 build, go to Settings → Software update (软件更新) → Check now (立即检查). On 0.3.2, download and install this APK manually. Installation interrupts the VPN.

## First connection

1. Open **Nodes (节点)**. Scan a QR code, select an image, or paste a share link, Base64 list, or HTTPS subscription. The scanner follows system rotation. Scanning a code, picking an image, or tapping Clipboard (剪贴板) imports immediately and may contact a subscription URL. Only use trusted sources.
2. Select a node and tap **Test (待测速)**. ShadowRay sends an HTTPS HEAD request to `https://example.com/` through that node. This measures reachability to that site at that moment.
3. In **Overview (概览)**, tap **Connect (连接)** and grant Android VPN permission. **Connected (已连接)** means the local tunnel is running. Verify access in your browser.
4. Disconnect before switching, editing, or deleting nodes. Changes to credentials, transports, and TLS or REALITY settings affect only the local copy.

The overview masks IP addresses by default. Tap the name or eye to toggle visibility. Leaving the overview or putting the app in the background hides the address again. The arrow opens the node list. The timer shows session duration. The graphs show the last 24 samples of the app’s traffic, roughly one per second, and reset on disconnect.

## Protocols and imports

| Protocol | Import format and limits |
| --- | --- |
| VLESS, VMess AEAD, Trojan, Shadowsocks | Share links, including legacy Base64 VMess JSON |
| Hysteria2 | `hy2://` or `hysteria2://` |
| TUIC | `tuic://` with a v4 token or v5 UUID and password. Edit SNI, ALPN, congestion control, and UDP relay mode |
| WireGuard | `wg://`, `wireguard://`, or a single-peer .conf up to 64 KB. Include Address, PrivateKey, PublicKey, Endpoint, and AllowedIPs. The app uses its own DNS and ignores configuration scripts |
| SOCKS5 | `socks5://`, `socks5h://`, or `socks://`, with optional credentials |
| HTTP and HTTPS | TCP CONNECT. Include the HTTP port. For HTTPS, enable **作为 HTTPS 代理** or use `https-proxy://` |
| ShadowsocksR | `ssr://` with a Base64 configuration. Supported combinations depend on the helper core |

TUIC and SSR use a separate [Mihomo v1.19.35](https://github.com/MetaCubeX/mihomo/tree/v1.19.35) process. Xray handles TUN, DNS, and routing. The helper receives configuration through standard input, listens on a random loopback port with temporary credentials, and exits after the test or session.

Percent-encode special characters in URI credentials, including `/`, `+`, `@`, and `#`. Each import accepts up to 500 entries and merges duplicates. Subscription requests do not follow redirects. Refresh subscriptions manually.

## Routing and DNS

| Mode | Behavior |
| --- | --- |
| Rule-based routing (default) | Mainland China domains and IPs, .cn, .lan, .local, and private IPs connect directly. Other traffic uses the proxy |
| Global proxy | Routes traffic captured by the VPN through the selected node |
| IPv4 only (default per node) | Configures IPv4 and requests IPv4 DNS answers. Disable for dual stack |

Disconnect before changing settings. Routing mode applies to all nodes. The app excludes its own UID from the VPN to prevent loops. Direct connections use the device’s network. Domain matching uses visible HTTP, TLS, and QUIC metadata. Encrypted handshakes, shared CDNs, and stale rules can affect matching.

Xray handles port 53 queries to 1.1.1.1 and 8.8.8.8. In rule mode, `geosite:cn` uses Alibaba encrypted DNS first. Other queries use Cloudflare or Google DNS over HTTPS through the proxy. Apps with built-in resolvers and Android strict Private DNS may take different paths.

## Rule updates

Open **Settings (设置) → 分流规则库** to see the current version, check status, or update manually.

- WorkManager schedules a check every 24 hours by default. Android may defer it. Both manual and automatic checks default to Wi-Fi only.
- Versions and hashes come from [GitHub Releases](https://github.com/Loyalsoldier/v2ray-rules-dat/releases), with jsDelivr as a fallback. A full download is about 28 MB. Failed verification leaves the previous rules in place.
- After verifying both files, ShadowRay retains the required CN and PRIVATE entries. Updates take effect on the next routed connection. Previous or bundled rules support rollback.
- To recreate the [bundled snapshot](https://github.com/Loyalsoldier/v2ray-rules-dat/releases/tag/202612112204), run `python3 tools/pack_routes.py`. Full files are cached in the ignored `work/` directory.

## Tests and troubleshooting

Disconnect the VPN on a test device first. The debug install requires a compatible signing key. Run these commands from the repository root.

```sh
./gradlew :app:installDebug :app:installDebugAndroidTest
adb shell am instrument -w com.kai.shadowray.test/com.kai.shadowray.CoreSmoke
```

[CoreSmoke](app/src/androidTest/java/com/kai/shadowray/CoreSmoke.kt) uses QR fixtures, loopback servers, and a simulated TUN to check import, editing, core startup, HTTP, SOCKS5 and SSR round trips, rule updates and rollback, routing, TCP, and UDP. The default suite uses no remote nodes. Add `-e checkSelected true` before the runner name to test the selected node online, or `-e tunnelTest true` to start an authorized system VPN for about 36 seconds.

| Symptom | What to check |
| --- | --- |
| Latency test passes but pages fail | Check the destination, Private DNS, and IPv6 connectivity. Try IPv4 only |
| Editing is disabled | Disconnect and wait for imports or tests to finish |
| Rule update is pending | Check Wi-Fi restrictions and background scheduling |

The project targets Android 10–16. Development testing included an Android 17 device. Testing has not covered every Android version or every protocol combination against remote servers.

## Project and privacy

[App source](app/src/main/java/com/kai/shadowray/) · [Bundled assets](app/src/main/assets/) · [Build tools](tools/)

Credentials are stored in app-private preferences without additional encryption. Keep real nodes, subscription tokens, signing keys, screenshots, and logs out of public reports. The public build excludes the legacy ad examples in `extras/ads/` and the AdMob and UMP SDKs.

## License

Copyright © 2026 PHITIM. ShadowRay’s own code is available under [GPL-3.0-only](LICENSE), without warranty. See [third-party sources and licenses](docs/THIRD_PARTY.en.md) for upstream terms. Each release tag identifies the corresponding source.
