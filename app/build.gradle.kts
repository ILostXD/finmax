plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.finmax"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.finmax"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.6.4"
        // GitHub repo whose latest release is the app update (see update/Updater.kt).
        // TV boxes are ARM; the emulator ABIs would double the APK (mpv and FFmpeg are native).
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
        buildConfigField("String", "UPDATE_REPO", "\"ILostXD/finmax\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { jvmToolchain(17) }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1,INDEX.LIST,versions/9/previous-compilation-data.bin}" }
}

dependencies {
    implementation(project(":core"))
    val composeBom = platform("androidx.compose:compose-bom:2025.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material:material-icons-extended")
    // Lucide line icons (vector drawables), wrapped as ImageVectors in ui/components/Icons.kt.
    implementation("com.composables:icons-lucide-android:2.2.1")
    implementation("androidx.tv:tv-material:1.0.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")

    val media3 = "1.9.3"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    // Software AC3/E-AC3/DTS decoding: the Chromecast has no decoder for them, so previews were silent.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1")
    // mpv, the second engine: real ASS/SSA subtitle rendering (styles, positions, embedded fonts).
    implementation("dev.jdtech.mpv:libmpv:1.0.0")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-session:$media3")

    implementation("org.jellyfin.sdk:jellyfin-core:1.7.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.3.0")
    implementation("io.coil-kt.coil3:coil-svg:3.3.0")

    testImplementation("junit:junit:4.13.2")

    // Design screenshots (opt-in, see below): renders real screens with fake library data on the JVM.
    testImplementation(composeBom)
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.78.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.78.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0") // fake server responses
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// `./gradlew :app:testDebugUnitTest -Pscreenshots` writes PNGs to app/build/screenshots/.
// Skipped by default: they download a Robolectric Android runtime and take a few minutes.
tasks.withType<Test>().configureEach {
    if (project.hasProperty("screenshots")) {
        systemProperty("roborazzi.test.record", "true")
        maxHeapSize = "3g"
        maxParallelForks = 2 // the TV and touch walks run side by side
    } else {
        exclude("**/screenshots/**")
    }
}
