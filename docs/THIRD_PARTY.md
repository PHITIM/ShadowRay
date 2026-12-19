# 第三方组件与源码

**简体中文** | [English](THIRD_PARTY.en.md)

ShadowRay 自有代码使用 [GPL-3.0-only](../LICENSE)。本页记录 v0.3.3 的主要组件。各上游组件的版权和许可证保持不变。

[发布页](https://github.com/PHITIM/ShadowRay/releases/tag/v0.3.3)提供应用源码及 `ShadowRay-upstream-0.3.3.zip`。后者包含以下上游项目的源码快照、完整规则文件、提取脚本及许可。预编译 Android 核心的固定下载地址和 SHA-256 见 [fetch_core.py](../tools/fetch_core.py) 与 [fetch_mihomo.py](../tools/fetch_mihomo.py)。

| 组件 | 上游源码 | 许可及构建说明 |
| --- | --- | --- |
| libXray | [v26.11.9](https://github.com/XTLS/libXray/tree/v26.11.9) | [MIT](../app/src/main/assets/libXray-LICENSE)，按上游 README 在其根目录运行 `python3 build/main.py android` |
| Xray-core | [676eaf66f8f0](https://github.com/XTLS/Xray-core/tree/676eaf66f8f0) | [MPL 2.0](../app/src/main/assets/Xray-core-LICENSE)，由 libXray 的 go.mod 引用 |
| Mihomo | [v1.19.35](https://github.com/MetaCubeX/mihomo/tree/v1.19.35) | [GPL v3](../app/src/main/assets/mihomo-LICENSE)，以独立进程运行。构建参数见上游源码 .github/workflows 中的 Android 矩阵和 with_gvisor 标签 |
| v2ray-rules-dat | [202612112204](https://github.com/Loyalsoldier/v2ray-rules-dat/tree/202612112204) | [GPL v3](../app/src/main/assets/rules-LICENSE)，用 [pack_routes.py](../tools/pack_routes.py) 提取 CN 和 PRIVATE 等所需分组 |

上游压缩包中的 Go 源码附带模块清单，重建时需要下载相应依赖并按上游要求准备 Go 与 Android NDK。重建精简规则时，将归档内的 geoip.dat 和 geosite.dat 放在本项目 work 目录，运行本项目 tools/pack_routes.py。

Android 客户端使用 [Gson 2.11.0](https://github.com/google/gson/tree/gson-parent-2.11.0) 解析更新信息，还使用 [AndroidX / Jetpack Compose](https://android.googlesource.com/platform/frameworks/support/)、[Kotlin](https://github.com/JetBrains/kotlin)、[协程](https://github.com/Kotlin/kotlinx.coroutines)、[ZXing](https://github.com/zxing/zxing) 和 [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded)。具体依赖和版本见 [Gradle 构建配置](../app/build.gradle.kts)，完整依赖树可用 `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` 查看。旧的广告示例位于 extras/ads，公开 APK 不编译这些示例。
