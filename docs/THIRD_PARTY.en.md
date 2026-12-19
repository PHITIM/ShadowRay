# Third-party components and sources

[简体中文](THIRD_PARTY.md) | **English**

[Home](../README.en.md) · [Build guide](BUILD.en.md) · [User guide](USAGE.en.md)

ShadowRay’s own code uses [GPL-3.0-only](../LICENSE). The following components retain their upstream copyrights and licenses.

The [v0.3.3 release](https://github.com/PHITIM/ShadowRay/releases/tag/v0.3.3) includes the app source and `ShadowRay-upstream-0.3.3.zip`. The latter contains snapshots of the projects below, the full rule files, the extraction script, and license texts. See [fetch_core.py](../tools/fetch_core.py) and [fetch_mihomo.py](../tools/fetch_mihomo.py) for pinned Android downloads and SHA-256 digests.

| Component | Source | License and build details |
| --- | --- | --- |
| libXray | [v26.11.9](https://github.com/XTLS/libXray/tree/v26.11.9) | [MIT](../app/src/main/assets/libXray-LICENSE). Follow the upstream README and run `python3 build/main.py android` from the libXray root |
| Xray-core | [676eaf66f8f0](https://github.com/XTLS/Xray-core/tree/676eaf66f8f0) | [MPL 2.0](../app/src/main/assets/Xray-core-LICENSE). Pinned by libXray’s go.mod |
| Mihomo | [v1.19.35](https://github.com/MetaCubeX/mihomo/tree/v1.19.35) | [GPL v3](../app/src/main/assets/mihomo-LICENSE). Runs as a separate process. See the Android matrix and with_gvisor tag in the upstream .github/workflows directory |
| v2ray-rules-dat | [202612112204](https://github.com/Loyalsoldier/v2ray-rules-dat/tree/202612112204) | [GPL v3](../app/src/main/assets/rules-LICENSE). [pack_routes.py](../tools/pack_routes.py) extracts the required CN and PRIVATE groups |

The Go snapshots include module manifests. Rebuilding the cores requires downloading their dependencies and setting up Go and the Android NDK as directed upstream. To recreate the bundled rules, put the archived geoip.dat and geosite.dat in this project’s work directory and run tools/pack_routes.py.

The Android client uses [Gson 2.11.0](https://github.com/google/gson/tree/gson-parent-2.11.0) to parse release metadata. It also uses [AndroidX and Jetpack Compose](https://android.googlesource.com/platform/frameworks/support/), [Kotlin](https://github.com/JetBrains/kotlin), [Kotlin coroutines](https://github.com/Kotlin/kotlinx.coroutines), [ZXing](https://github.com/zxing/zxing), and [ZXing Android Embedded](https://github.com/journeyapps/zxing-android-embedded). See the [Gradle configuration](../app/build.gradle.kts) for versions. Run `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` for the dependency tree. The public build excludes the legacy examples under extras/ads.
