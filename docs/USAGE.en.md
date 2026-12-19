# ShadowRay user guide

[简体中文](USAGE.md) | **English**

[Home](../README.en.md) · [Latest release](https://github.com/PHITIM/ShadowRay/releases/latest) · [Build from source](BUILD.en.md)

## Installation

1. Open the release page on your phone. Under **Assets**, download the file ending in `.apk`. One APK covers all four supported CPU architectures. You do not need root access or a separate proxy core.
2. Compare the download with `SHA256SUMS.txt` from the same release. In PowerShell, run `Get-FileHash .\ShadowRay-0.3.4.apk -Algorithm SHA256`. On Linux, run `sha256sum ShadowRay-0.3.4.apk`. Stop if the hashes differ.
3. Open the APK. If prompted, temporarily allow the browser or file manager you used to install unknown apps. Revoke that permission afterward. The package ID is `com.kai.shadowray`.
4. To verify the signer, use Android SDK Build Tools and run `apksigner verify --print-certs ShadowRay-0.3.4.apk`. The release certificate SHA-256 fingerprint is `f15b80ec6828ae869bbfe266fe971b7b691d0adb6c0a8f45c71ca5b1be7687fb`.

## Upgrades and migration

- Install a newer official APK over an existing release signed with the same key. Keep a copy of your original configuration.
- Debug and third-party builds may use different keys. Locate your subscription, original share links, WireGuard keys, and manual edits first. The app has no full profile export. **Do not uninstall without a backup.**
- If the signatures differ, disconnect the VPN, verify the backup, uninstall the old build, install the new one, and import your profiles again. Uninstalling deletes local profiles and preferences. While disconnected, your device uses its regular network.

## First connection

1. Open **Nodes (节点)**. Choose **Scan (扫码)** or **Image (图片)** for a QR code. Scanning, choosing an image, or tapping **Clipboard (剪贴板)** imports immediately and may fetch a subscription. Clipboard access occurs only on tap. Only use sources you trust.
2. Use **Manual (手动)** to select a single-peer WireGuard configuration or paste a link. For an HTTPS address, enable **Use as HTTPS proxy (作为 HTTPS 代理)** for a proxy or leave it off for a subscription. Confirming a subscription causes the app to contact that URL.
3. Select a node and tap **Test (待测速)** to measure a request to example.com. If it fails, check the server, port, credentials, certificate hostname, and device clock.
4. Return to **Overview (概览)**, tap the power button, and approve Android’s VPN prompt. Once **Connected (已连接)** appears, open your destination in a browser. Tap the power button again to disconnect.
5. Tap the masked name or eye to show or hide the IP. Tap the arrow to open the node list. The node list, editor, and system notification may still display identifying information.

## Software updates and download tests

- Install 0.3.4 manually over the official 0.3.2 build. For subsequent releases, open **Settings → Software update (软件更新)** to check, view release notes, pause, or resume. A dot on Settings indicates an update.
- By default the app checks stable GitHub Releases every 24 hours and downloads automatically only on unmetered Wi-Fi. You can disable either option or opt into previews. Manual downloads may use mobile data.
- Official builds check the file digest, signing certificate, package name, and version. Debug and differently signed builds cannot install official updates in place. If prompted, grant installation permission and tap Install again. Installation interrupts the VPN.
- With the VPN disconnected, tap **测带宽** to download up to 5 MiB of sample data from Cloudflare through that node. Network overhead is extra. The result measures one connection and depends on the path and server. You can cancel the test.

## Routing and privacy

- **Rule-based routing (规则分流)** sends local traffic and matching mainland China destinations directly. **Global proxy (全局代理)** applies to traffic captured by the VPN. Disconnect before changing mode or editing nodes. The IPv4 preference is saved separately for each node.
- By default, rule checks run every 24 hours on Wi-Fi. In **Settings (设置)**, disable automatic checks or tap **Update now (立即更新)**. Updating routing rules does not refresh subscriptions. See [routing and DNS](../README.en.md#routing-and-dns) and [protocol limits](../README.en.md#protocols-and-imports).
- ShadowRay does not provide servers. Server operators and DNS providers may see connection metadata. Credentials are stored in app-private storage without additional encryption. Masking the IP changes its appearance only.
- When reporting a problem, include your Android version, app version, protocol, and a redacted error. Never post complete configurations, subscription URLs, QR codes, or screenshots containing credentials.
