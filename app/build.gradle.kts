// ("java" in this script is the Java extension, so these come in by name.)
import java.net.URI
import java.security.MessageDigest

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "app.falak.player"
    // Google Play requires apps to target Android 16 (API 36) since 31 August 2026.
    compileSdk = 36

    defaultConfig {
        applicationId = "app.falak.player"
        minSdk = 24
        targetSdk = 36
        // CI passes the GitHub run number, so every published build is a newer version.
        versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
        versionName = "10.3"
        buildConfigField("String", "UPDATE_REPO", "\"to0olate2-wq/Project\"")
        // The user counter's address (stats/), passed by CI once it's deployed; empty = no counting.
        val statsUrl = (project.findProperty("statsUrl") as String?).orEmpty().trim()
            .takeIf { Regex("https://[A-Za-z0-9.-]+(/[A-Za-z0-9._/-]*)?").matches(it) }.orEmpty()
        buildConfigField("String", "STATS_URL", "\"$statsUrl\"")
        // TVs and phones are ARM; leaving out x86 keeps the download much smaller now that VLC is built in.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }

    signingConfigs {
        // The released (github) APK's keys, kept out of the repo since 8.66 (the old key and its password were
        // here in the open until 8.65). CI unpacks them from the repository's secrets (RELEASE_KEYS_B64 /
        // RELEASE_KEYS_PASSWORD): "old" = the key every version up to 8.65 was signed with, "new" = the private
        // key. Gradle signs with "old"; CI then signs again with key rotation (see build.yml). Without them
        // (local builds, test builds) the github build gets Android's default debug key and is never published.
        val releaseKeys = System.getenv("RELEASE_KEYS_FILE")?.let { file(it) }?.takeIf { it.exists() }
        if (releaseKeys != null) {
            create("sideload") {
                storeFile = releaseKeys
                storeType = "PKCS12"
                storePassword = System.getenv("RELEASE_KEYS_PASSWORD")
                keyAlias = "old"
                keyPassword = System.getenv("RELEASE_KEYS_PASSWORD")
            }
        }
        // Google Play upload key: kept out of the repo, supplied by CI from the repository's
        // secrets (PLAY_KEYSTORE_B64 / PLAY_KEYSTORE_PASSWORD). Without it the Play bundle is unsigned.
        val uploadStore = System.getenv("PLAY_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
        if (uploadStore != null) {
            create("upload") {
                storeFile = uploadStore
                storePassword = System.getenv("PLAY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("PLAY_KEY_ALIAS") ?: "upload"
                keyPassword = System.getenv("PLAY_KEY_PASSWORD") ?: System.getenv("PLAY_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 optimises the code (Compose runs noticeably smoother) and drops unused parts.
            // Names are kept (see proguard-rules.pro) so crash reports stay readable.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signing is chosen per store below (a build type's key would override the flavours').
        }
        // Device checks in CI (8.54, `[device]` in a commit's first line): the release build, minified the
        // same way, plus a way to hand it a test playlist (src/bench) and x86 code for the emulators.
        // Never published; no user counter (no statsUrl is passed to it).
        create("bench") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            ndk { abiFilters += listOf("x86", "x86_64") }
        }
    }

    // "github" = sideloaded builds with one-tap updates; "play" = Google Play (no self-update allowed).
    flavorDimensions += "store"
    productFlavors {
        create("github") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "true")
            // Stremio-style add-ons (8.12): only in this version, never on Google Play.
            buildConfigField("boolean", "ADDONS", "true")
            // Torrent links from add-ons (8.16): only in this version (the library isn't in the Play one).
            buildConfigField("boolean", "TORRENTS", "true")
            signingConfig = signingConfigs.findByName("sideload") ?: signingConfigs.getByName("debug")
        }
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "SELF_UPDATE", "false")
            buildConfigField("boolean", "ADDONS", "false")
            buildConfigField("boolean", "TORRENTS", "false")
            // Play rejects bundles signed with a debug key: use the upload key when CI has it.
            signingConfig = signingConfigs.findByName("upload")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" }
        // VLC and the FFmpeg audio decoder both bring the C++ runtime.
        jniLibs {
            pickFirsts += "**/libc++_shared.so"
            // sherpa-onnx's C and C++ APIs: only its JNI library (and ONNX Runtime) are used.
            excludes += listOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
            // Compress the native libraries (VLC is large): less than half the download size.
            useLegacyPackaging = true
        }
    }
    // 9.0: Android's code check runs before every release (CI's "lint" job, see .github/workflows/build.yml) and
    // stops it on a new error. The problems already there when this started are listed in lint-baseline.xml and
    // not reported again; fix them over time and the list shrinks. (The release build itself doesn't run it.)
    lint {
        abortOnError = true
        checkReleaseBuilds = false
        baseline = file("lint-baseline.xml")
    }
    // Screenshot tests (app/src/test/.../screens): Robolectric draws the real screens with sample
    // data, so layout changes can be checked without a device. CI publishes them to the
    // "screenshots" branch.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "4g"
                // Compose's frame clock doesn't survive Robolectric's reset between tests: one JVM per test.
                it.forkEvery = 1
                it.systemProperty("screens.dir", layout.buildDirectory.dir("screens").get().asFile.path)
                // Name each test as it starts, so a stuck one shows up in the CI log.
                it.testLogging { events("started", "passed", "failed", "skipped") }
            }
        }
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// Auto captions' speech engine: sherpa-onnx 2.0.0 (Apache 2.0), the project's own Android library
// from its GitHub release (it isn't on Maven Central). Fetched once into app/libs (not committed)
// and checked against its SHA-256 before it's used.
val sherpaOnnxAar: File = file("libs/sherpa-onnx-2.0.0.aar").also { aar ->
    if (!aar.exists()) {
        aar.parentFile.mkdirs()
        val part = File(aar.path + ".part")
        URI("https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.0/sherpa-onnx-2.0.0.aar")
            .toURL().openStream().use { input -> part.outputStream().use { input.copyTo(it) } }
        val sha = MessageDigest.getInstance("SHA-256").digest(part.readBytes())
            .joinToString("") { "%02x".format(it) }
        check(sha == "f0f8716982d27cb4ce695e3934018b1342d9d3d6fdb6ef1f1658fe8bad50b4fc") {
            part.delete()
            "sherpa-onnx-2.0.0.aar didn't match its SHA-256 ($sha)"
        }
        check(part.renameTo(aar)) { "Couldn't save $aar" }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    // (8.83) Already in the app through Compose; named so the smoothness check can ask whether Android compiled it.
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-extractor:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    // Save to gallery (8.36): recordings put in an MP4 as they are.
    implementation("androidx.media3:media3-transformer:$media3")
    implementation("androidx.media3:media3-muxer:$media3") // InAppMuxer (8.37)
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    // Listen mode: play/pause on the lock screen and in the notification.
    implementation("androidx.media3:media3-session:$media3")
    // Auto captions: on-device streaming speech recognition (Apache 2.0); its model is downloaded on demand.
    implementation(files(sherpaOnnxAar))
    // FFmpeg audio decoder (Dolby AC-3/E-AC-3, DTS, MP2, TrueHD…) for devices without hardware decoders.
    // Jellyfin's newest build is for Media3 1.9.0 (none for 1.10/1.11 yet). Media3 1.11.1 still has every
    // class, constructor and method it calls (checked against Media3's sources, 12 Dec 2026); bump it when
    // Jellyfin publishes a 1.11 build.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")
    // VLC engine: plays streams ExoPlayer can't, and shows teletext subtitles.
    implementation("org.videolan.android:libvlc-all:3.6.5")

    // Downloads: carried on in the background, only on Wi-Fi unless chosen, picked up after a restart.
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // Android TV home screen: "Continue watching" / "Play next" row.
    implementation("androidx.tvprovider:tvprovider:1.1.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-dnsoverhttps:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // QR code for "Your devices" (scan with a phone to open the sharing page).
    implementation("com.google.zxing:core:3.5.3")
    // Chromecast (8.28): Google's cast library, and the media router it finds Chromecasts with.
    implementation("com.google.android.gms:play-services-cast-framework:21.5.0")
    implementation("androidx.mediarouter:mediarouter:1.7.0")

    // Torrent links from add-ons (8.16): libtorrent through libtorrent4j (MIT). In the GitHub version only;
    // the Play version compiles against it but ships without it (and never calls it: BuildConfig.TORRENTS).
    // The tests run two engines against each other on the build machine (Linux).
    val torrent = "2.1.0-39"
    "githubImplementation"("org.libtorrent4j:libtorrent4j:$torrent")
    "githubImplementation"("org.libtorrent4j:libtorrent4j-android-arm:$torrent")
    "githubImplementation"("org.libtorrent4j:libtorrent4j-android-arm64:$torrent")
    "playCompileOnly"("org.libtorrent4j:libtorrent4j:$torrent")
    testImplementation("org.libtorrent4j:libtorrent4j:$torrent")
    testRuntimeOnly("org.libtorrent4j:libtorrent4j-linux:$torrent")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    // Remote-control tests (keys pressed on lists), run with Robolectric.
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
