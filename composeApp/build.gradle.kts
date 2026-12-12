import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

// Release signing is optional: without keystore.properties the project still builds.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) {
        file.inputStream().use { load(it) }
    }
}

val sherpaOnnxVersion = "2.0.3"
val sherpaOnnxAar = file("libs/sherpa-onnx-$sherpaOnnxVersion.aar")
if (!sherpaOnnxAar.exists()) {
    logger.warn(
        "sherpa-onnx AAR is missing (${sherpaOnnxAar.path}). " +
            "Run scripts/fetch-sherpa-onnx.sh; without it the Android target will not compile.",
    )
}

/**
 * The desktop ASR SDK is two JARs: the API (`sherpa-onnx-jvm`) and one native bundle per
 * OS/arch (`sherpa-onnx-native-lib-<os>-<arch>`, ~10 MB). Like the FFmpeg natives below, only
 * the host's bundle is pulled in; other platforms build their own installer.
 */
val sherpaOnnxDesktopPlatform: String? = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    val arm = arch.contains("aarch64") || arch.contains("arm64")
    when {
        os.contains("mac") && arm -> "osx-aarch64"
        os.contains("mac") -> "osx-x64"
        os.contains("win") && arm -> "win-arm64"
        os.contains("win") -> "win-x64"
        os.contains("linux") && arm -> "linux-aarch64"
        os.contains("linux") -> "linux-x64"
        else -> null
    }
}
val sherpaOnnxJvmJar = file("libs/sherpa-onnx-jvm-$sherpaOnnxVersion.jar")
val sherpaOnnxNativeJar = sherpaOnnxDesktopPlatform?.let {
    file("libs/sherpa-onnx-native-lib-$it-$sherpaOnnxVersion.jar")
}
if (!sherpaOnnxJvmJar.exists() || sherpaOnnxNativeJar?.exists() == false) {
    logger.warn(
        "sherpa-onnx desktop JARs are missing. Run scripts/fetch-sherpa-onnx-desktop.sh; " +
            "without them the desktop target will not compile or run subtitles.",
    )
}

val releaseStoreFile = keystoreProperties.getProperty("storeFile")?.let { rootProject.file(it) }
val hasReleaseSigning = releaseStoreFile != null && releaseStoreFile.exists()

/**
 * JavaCV ships one native FFmpeg build per OS/arch (~20 MB each). Only the bundle for the
 * machine doing the build is pulled in; unknown hosts simply get no natives and the desktop
 * player reports a friendly "audio backend unavailable" state instead of crashing.
 */
val ffmpegNativePlatform: String? = run {
    val os = System.getProperty("os.name").lowercase()
    val arch = System.getProperty("os.arch").lowercase()
    when {
        os.contains("mac") && (arch.contains("aarch64") || arch.contains("arm64")) -> "macosx-arm64"
        os.contains("mac") -> "macosx-x86_64"
        os.contains("win") -> "windows-x86_64"
        os.contains("linux") && (arch.contains("aarch64") || arch.contains("arm64")) -> "linux-arm64"
        os.contains("linux") -> "linux-x86_64"
        else -> null
    }
}

kotlin {
    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    listOf(
        iosX64(),
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    // Creates the shared `iosMain` intermediate source set eagerly, so the
    // `val iosMain by getting` accessor below resolves during configuration.
    applyDefaultHierarchyTemplate()

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.materialIconsExtended)
                implementation(compose.ui)
                implementation(compose.animation)
                implementation(compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.serialization.kotlinx.json)
                implementation(libs.coil.compose)
                implementation(libs.coil.network.ktor3)
            }
        }

        val commonTest by getting {
            dependencies {
                implementation(kotlin("test"))
            }
        }

        val androidMain by getting {
            dependencies {
                implementation(compose.preview)
                implementation(libs.androidx.activity.compose)
                implementation(libs.kotlinx.coroutines.android)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.media3.exoplayer)
                implementation(libs.media3.exoplayer.hls)
                implementation(libs.media3.session)
                implementation(libs.media3.common)
                // sherpa-onnx ships a prebuilt AAR: Kotlin API + JNI + ONNX Runtime for 4 ABIs.
                implementation(files(sherpaOnnxAar))
                // Only needed to unpack the .tar.bz2 model archive (no bzip2 in the JDK).
                implementation(libs.commons.compress)
            }
        }

        val desktopMain by getting {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
                implementation(libs.ktor.client.cio)
                // JavaCV drives FFmpeg for network radio playback on the JVM.
                implementation(libs.javacv)
                ffmpegNativePlatform?.let { platform ->
                    implementation("org.bytedeco:ffmpeg:${libs.versions.ffmpeg.get()}:$platform")
                }
                // Desktop subtitles: sherpa-onnx API plus the single host-native bundle, and
                // Commons Compress to unpack the .tar.bz2 model archive.
                implementation(files(sherpaOnnxJvmJar))
                sherpaOnnxNativeJar?.takeIf { it.exists() }?.let { implementation(files(it)) }
                implementation(libs.commons.compress)
            }
        }

        val iosMain by getting {
            dependencies {
                implementation(libs.ktor.client.darwin)
            }
        }
    }
}

// The `bundled` flavour needs the archive on disk; fail early with an actionable message
// instead of producing an APK that silently falls back to downloading.
val modelArchive = file(
    "models-asset/asr/" +
        "sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05.tar.bz2",
)
tasks.matching { it.name.contains("Bundled") && it.name.startsWith("merge") && it.name.endsWith("Assets") }
    .configureEach {
        doFirst {
            require(modelArchive.exists()) {
                "The bundled flavour needs ${modelArchive.path}. Run scripts/fetch-model.sh first."
            }
        }
    }

android {
    namespace = "com.netradio.app"
    compileSdk = 36

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "com.netradio.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
    }

    /**
     * Two ways to ship the same app:
     *
     *  - `online`  — small APK, the ~168 MB recognizer is downloaded on first use (default);
     *  - `bundled` — the model archive rides along in assets and is unpacked on first use,
     *                so the user never waits on a 128 MB download (APK grows accordingly).
     *
     * Everything else in the app is identical; only BuildConfig.BUNDLED_MODEL differs.
     */
    flavorDimensions += "model"
    productFlavors {
        create("online") {
            dimension = "model"
            buildConfigField("boolean", "BUNDLED_MODEL", "false")
        }
        create("bundled") {
            dimension = "model"
            buildConfigField("boolean", "BUNDLED_MODEL", "true")
        }
    }

    /**
     * One APK per ABI. The native decoder stack (ONNX Runtime + sherpa-onnx) is ~31 MB on
     * arm64 and is pure dead weight on every other architecture, so a universal APK is
     * roughly twice the necessary size.
     */
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
        }
        getByName("release") {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    sourceSets.getByName("bundled").assets.srcDir("models-asset")
}

dependencies {
    debugImplementation(compose.uiTooling)
}


compose.desktop {
    application {
        mainClass = "com.netradio.app.MainKt"

        // Skiko unpacks its native libraries into ~/.skiko by default. On locked-down machines
        // (CI, sandboxes) that directory is not writable and the app dies before its window
        // appears. scripts/run-desktop.sh passes a checkout-local path for `run`; packaging is
        // unaffected because the property is only set there.
        providers.gradleProperty("netradio.skikoDataPath").orNull?.let { path ->
            jvmArgs("-Dskiko.data.path=$path")
        }

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "NetRadio"
            packageVersion = "1.0.0"

            // Launcher/installer artwork shared with the Android icon; regenerate the whole
            // set with `python3 scripts/build-icon.py`.
            macOS {
                iconFile.set(rootProject.file("icons/netradio.icns"))
            }
            windows {
                iconFile.set(rootProject.file("icons/netradio.ico"))
            }
            linux {
                iconFile.set(rootProject.file("icons/netradio.png"))
            }
        }
    }
}
