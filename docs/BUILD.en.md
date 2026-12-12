# Building ShadowRay

[简体中文](BUILD.md) | **English**

[Home](../README.en.md) · [Download the APK](https://github.com/PHITIM/ShadowRay/releases/latest) · [Third-party sources](THIRD_PARTY.en.md)

## 1. Set up the environment

- Install Git, Python 3.10 or later, and JDK 17. The Python scripts use only the standard library.
- In Android Studio’s SDK Manager, install Android SDK Platform 36, Build Tools 36.0.0, and Platform Tools. Alternatively, use Android Command-line Tools to run `sdkmanager "platforms;android-36" "build-tools;36.0.0" "platform-tools"` and review the license prompts.
- Set `JAVA_HOME` to JDK 17. Set `ANDROID_HOME` to your Android SDK directory or define `sdk.dir` in a local `local.properties`. In Android Studio, select JDK 17 for Gradle.
- The project includes Gradle Wrapper 8.11.1 and pins AGP 8.10.1 and Kotlin 2.1.21. Prebuilt cores let you build without installing Gradle, Go, or the NDK separately. The first build needs access to GitHub Releases, Gradle, Google Maven, and Maven Central.
- On Windows, you can use PowerShell and the Windows SDK. If you use WSL2 Python for downloads, run it from the same project directory and keep using Windows Gradle and the Windows SDK for compilation. A Linux-only build needs a Linux JDK and SDK.

## 2. Get the source

```sh
git clone --branch v0.3.2 --depth 1 https://github.com/PHITIM/ShadowRay.git
cd ShadowRay
```

Alternatively, extract the [v0.3.2 ZIP](https://github.com/PHITIM/ShadowRay/archive/refs/tags/v0.3.2.zip) and open a terminal in the directory containing `settings.gradle.kts`. For active development, clone the default branch instead of a release tag.

## 3. Download the cores and build

**Windows PowerShell**

```powershell
java -version
py -3 tools/fetch_core.py
py -3 tools/fetch_mihomo.py
.\gradlew.bat --max-workers=2 :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
.\gradlew.bat --max-workers=2 :app:assembleRelease
```

If Python is available only in WSL2, replace `py -3` in both download commands with `wsl -d Ubuntu-24.04 --exec python3`. The optional `tools/setup-wsl.sh` script uses apt to install basic development tools. Install the Android SDK separately.

**Linux and macOS**

```sh
java -version
python3 tools/fetch_core.py
python3 tools/fetch_mihomo.py
chmod +x gradlew
./gradlew --max-workers=2 :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
./gradlew --max-workers=2 :app:assembleRelease
```

The scripts verify SHA-256 digests and create `app/libs/libXray.aar` and `app/src/main/jniLibs/<ABI>/libmihomo.so` for all four ABIs. Routing rules are bundled. In Android Studio, run both download scripts before opening the project root and syncing Gradle. Select the app module to run it.

| Output | Path |
| --- | --- |
| Installable APK signed with your debug key | `app/build/outputs/apk/debug/app-debug.apk` |
| Release APK requiring a signature | `app/build/outputs/apk/release/app-release-unsigned.apk` |

## 4. Sign your own release

In Android Studio, choose **Build → Generate Signed Bundle / APK → APK**, select the app module, create or select a keystore, and choose release. Store your key and password securely outside the repository. Use the same key for future updates. The official private key is excluded from the project.

For the command line, add the JDK bin directory and Android SDK build-tools/36.0.0 to PATH. Run the first command only once if you need a new key. Enter passwords at the prompts. The example stores the keystore in the parent directory.

```sh
keytool -genkeypair -keystore ../my-release.p12 -storetype PKCS12 -alias mykey -keyalg RSA -keysize 4096 -validity 15000
apksigner sign --ks ../my-release.p12 --ks-key-alias mykey --out my-release.apk app/build/outputs/apk/release/app-release-unsigned.apk
apksigner verify --verbose --print-certs my-release.apk
zipalign -c -P 16 4 my-release.apk
```

Only install packages you trust. Android rejects updates signed with a different key. See [migration instructions](USAGE.en.md#upgrades-and-migration). Build environments, signatures, and timestamps can change APK hashes.

## 5. Verification and troubleshooting

- Install a debug build on an authorized device with `adb install -r app/build/outputs/apk/debug/app-debug.apk`. Disconnect the VPN before [device tests](../README.en.md#tests-and-troubleshooting).
- Run `python3 tools/pack_routes.py` to download the full rules and recreate the bundled snapshot. The snapshot comparison test skips when the full input files are missing.
- If the SDK cannot be found, check its location and installed platform version. If Mihomo is missing, check all four downloads. Verify the source and version when a digest fails. Do not bypass verification. If packaging runs out of memory, run `:app:assembleRelease` separately with fewer workers.
- The published build used Windows, JDK 17, and Android SDK 36. Commands for other platforms are provided for reference.
