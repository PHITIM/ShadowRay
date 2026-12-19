plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.kai.shadowray"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    // 最低支持 Android 10，版本号也用于判断能否覆盖安装。
    defaultConfig {
        applicationId = "com.kai.shadowray"
        testInstrumentationRunner = "com.kai.shadowray.CoreSmoke"
        minSdk = 29
        targetSdk = 36
        versionCode = 15
        versionName = "0.3.3"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // 辅助进程从原生库目录启动，需要安装时解压并保留可执行文件。
        jniLibs.useLegacyPackaging = true
        jniLibs.keepDebugSymbols += "**/libmihomo.so"
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }
}

// 构建前检查四种架构的辅助核心，避免生成部分机型无法使用 TUIC 或 SSR 的安装包。
val verifyProtocolHelpers by tasks.registering {
    val libs = layout.projectDirectory.dir("src/main/jniLibs")
    doLast {
        for (abi in listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")) {
            check(libs.file("$abi/libmihomo.so").asFile.length() > 0) {
                "Missing Mihomo for $abi. Run python3 tools/fetch_mihomo.py"
            }
        }
    }
}
tasks.named("preBuild").configure { dependsOn(verifyProtocolHelpers) }

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("androidx.work:work-runtime:2.10.1")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation(files("libs/libXray.aar"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.fragment:fragment:1.8.9")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
