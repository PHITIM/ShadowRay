# ShadowRay 构建指南

**简体中文** | [English](BUILD.en.md)

[项目首页](../README.md) · [直接下载安装](https://github.com/PHITIM/ShadowRay/releases/latest) · [第三方源码](THIRD_PARTY.md)

## 1. 环境

- Git、Python 3.10 或更新版本、JDK 17。Python 脚本仅使用标准库。
- 安装 Android Studio，打开 SDK Manager，安装 Android SDK Platform 36、Build Tools 36.0.0、Platform Tools。也可使用 Android Command-line Tools 执行 `sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"`，按提示查看并接受所需许可。
- 设置 `JAVA_HOME` 为 JDK 17 目录，`ANDROID_HOME` 为 Android SDK 目录，或通过本机 `local.properties` 设置 `sdk.dir`。Android Studio 的 Gradle JDK 也选择 17。
- 项目包含 Gradle Wrapper 8.11.1，固定 AGP 8.10.1 和 Kotlin 2.1.21。构建使用预编译核心，无需单独安装 Gradle、Go 或 NDK。首次构建需要访问 GitHub Releases、Gradle、Google Maven 和 Maven Central。
- Windows 可直接使用 PowerShell 和 Windows SDK。若用 WSL2 的 Python 下载依赖，请在同一项目目录执行，编译仍用 Windows 的 Gradle 和 SDK。仅在 Linux 内构建时使用 Linux 版 JDK 和 Android SDK。

## 2. 获取源码

```sh
git clone --branch v0.3.2 --depth 1 https://github.com/PHITIM/ShadowRay.git
cd ShadowRay
```

也可解压 [v0.3.2 源码 ZIP](https://github.com/PHITIM/ShadowRay/archive/refs/tags/v0.3.2.zip)，在包含 `settings.gradle.kts` 的目录打开终端。要开发最新代码可克隆默认分支。

## 3. 下载核心并构建

**Windows PowerShell**

```powershell
java -version
py -3 tools/fetch_core.py
py -3 tools/fetch_mihomo.py
.\gradlew.bat --max-workers=2 :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat --max-workers=2 :app:assembleRelease
```

若只在 WSL2 安装了 Python，将两条 `py -3` 命令的前缀换为 `wsl -d Ubuntu-24.04 --exec python3`。可选的 `tools/setup-wsl.sh` 会用 apt 安装基础开发工具，不含 Android SDK。

**Linux / macOS**

```sh
java -version
python3 tools/fetch_core.py
python3 tools/fetch_mihomo.py
chmod +x gradlew
./gradlew --max-workers=2 :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew --max-workers=2 :app:assembleRelease
```

下载脚本校验 SHA-256，分别生成 `app/libs/libXray.aar` 和四个 `app/src/main/jniLibs/<ABI>/libmihomo.so`。内置规则已入库。使用 Android Studio 时，先完成这两次下载，再打开根目录同步 Gradle，选择 app 模块运行。

| 产物 | 路径 |
| --- | --- |
| 本机调试签名，可安装 | `app/build/outputs/apk/debug/app-debug.apk` |
| 未签名发布包，签名后安装 | `app/build/outputs/apk/release/app-release-unsigned.apk` |

## 4. 用自己的密钥签名

在 Android Studio 中打开 **Build → Generate Signed Bundle / APK → APK**，选择 app 模块，创建或选择自己的密钥库，选择 release。请把密钥库和密码安全保存到仓库以外，后续更新使用同一把密钥。项目不包含官方私钥。

也可将 JDK 的 bin 和 Android SDK 的 build-tools/36.0.0 加入 PATH，在终端执行以下命令。第一条仅在没有自己的密钥时执行一次，在提示时输入密码。示例把密钥库放在项目上级目录。

```sh
keytool -genkeypair -keystore ../my-release.p12 -storetype PKCS12 -alias mykey -keyalg RSA -keysize 4096 -validity 15000
apksigner sign --ks ../my-release.p12 --ks-key-alias mykey --out my-release.apk app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose --print-certs my-release.apk
zipalign -c -P 16 4 my-release.apk
```

只安装自己信任的包。不同签名无法覆盖同包名应用，详见[迁移说明](USAGE.md#升级与迁移)。不同构建环境、签名和时间戳可能导致 APK 摘要不同。

## 5. 验证和排错

- 安装到已授权的测试机可用 `adb install -r app/build/outputs/apk/debug/app-debug.apk`。运行真机测试前先断开 VPN，参见[测试与排查](../README.md#测试与排查)。
- 运行 `python3 tools/pack_routes.py` 可下载完整规则并重建内置快照，再执行单元测试即可覆盖快照对比用例。未下载完整规则时该用例会跳过。
- 找不到 SDK 请检查平台版本和 SDK 路径。缺少 Mihomo 请确认四种架构均下载成功。校验不符时核对来源和版本，勿跳过摘要验证。若打包阶段内存不足，可单独执行 `:app:assembleRelease` 并限制并发数。
- 本次发布使用 Windows、JDK 17 和 Android SDK 36 构建，其他平台命令供参考。
