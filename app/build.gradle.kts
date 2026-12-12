plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val sampleAdMobAppId = "ca-app-pub-3940256099942544~3347511713"
val sampleNativeAdUnitId = "ca-app-pub-3940256099942544/2247696110"
val adMobAppId = providers.gradleProperty("ADMOB_APP_ID").orNull?.trim().orEmpty()
val nodesAdUnitId = providers.gradleProperty("ADMOB_NODES_NATIVE_UNIT_ID").orNull?.trim().orEmpty()
val connectionAdUnitId = providers.gradleProperty("ADMOB_CONNECTION_NATIVE_UNIT_ID").orNull?.trim().orEmpty()
val realAdsConfigured = adMobAppId.matches(Regex("ca-app-pub-[0-9]{16}~[0-9]{10}")) &&
    adMobAppId != sampleAdMobAppId &&
    listOf(nodesAdUnitId, connectionAdUnitId).all {
        it.matches(Regex("ca-app-pub-[0-9]{16}/[0-9]{10}")) && it != sampleNativeAdUnitId
    } && nodesAdUnitId != connectionAdUnitId

android {
    namespace = "com.kai.shadowray"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.kai.shadowray"
        testInstrumentationRunner = "com.kai.shadowray.CoreSmoke"
        minSdk = 29
        targetSdk = 36
        versionCode = 11
        versionName = "0.2.0"
        manifestPlaceholders["adMobAppId"] = if (realAdsConfigured) adMobAppId else sampleAdMobAppId
        buildConfigField("String", "ADMOB_NODES_UNIT_ID", "\"$nodesAdUnitId\"".takeIf { realAdsConfigured } ?: "\"\"")
        buildConfigField("String", "ADMOB_CONNECTION_UNIT_ID", "\"$connectionAdUnitId\"".takeIf { realAdsConfigured } ?: "\"\"")
    }

    buildTypes.named("debug") {
        manifestPlaceholders["adMobAppId"] = sampleAdMobAppId
        buildConfigField("String", "ADMOB_NODES_UNIT_ID", "\"$sampleNativeAdUnitId\"")
        buildConfigField("String", "ADMOB_CONNECTION_UNIT_ID", "\"$sampleNativeAdUnitId\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.work:work-runtime:2.10.1")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")
    implementation(files("libs/libXray.aar"))
    implementation("com.google.android.gms:play-services-ads:24.9.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.core:core-ktx:1.15.0")
    // AdMob otherwise pulls in Fragment 1.1.0, which predates Activity Result support.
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
