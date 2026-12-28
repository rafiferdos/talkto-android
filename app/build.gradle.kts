import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    id("com.facebook.react")
}

kotlin {
    jvmToolchain(17)
}

// The release key lives outside the repository (keystore.properties is git-ignored); without it the release build is signed with the debug key.
val keystoreProps = Properties().apply { rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }

android {
    namespace = "app.talkto"
    ndkVersion = "27.3.13750724"
    // Current AndroidX (Compose UI 1.13, core-ktx 1.19) requires compileSdk 37.1+; targetSdk stays 36 so runtime behaviour changes are opt-in later.
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "app.talkto"
        minSdk = 29
        targetSdk = 36
        versionCode = 20
        versionName = "2.0.0-p1"
        buildConfigField("String", "REACT_NATIVE_RELEASE_LEVEL", "\"stable\"")
        buildConfigField("boolean", "METRO", project.hasProperty("metro").toString())
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // The speech engine is arm64-only (plan section 1); the x86_64 emulator image runs the app with a fake engine,
        // so debug keeps x86_64 and release is arm64-only.
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) create("release") {
            storeFile = file(keystoreProps.getProperty("storeFile")); storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias"); keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            // -Pperf is for measuring frames on a phone: Android runs a debuggable app many times slower than the one people use. Same id, so the test notes stay.
            if (project.hasProperty("perf")) isDebuggable = false
            // -PminifyDebug runs R8 on the debug build, so the keep rules for the native libraries can be tried with the bench screen on the emulator.
            if (project.hasProperty("minifyDebug")) {
                isMinifyEnabled = true
                proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            }
        }
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // The speech engine only exists for arm64; every phone this app targets is arm64.
            // -PemulatorAbis keeps x86_64 so a minified build can be run on the emulator (never for a published APK).
            // React Native adds its own architectures on top of this filter, so build.ps1 also passes -PreactNativeArchitectures=arm64-v8a.
            if (!project.hasProperty("emulatorAbis")) ndk { abiFilters += "arm64-v8a" }
            // -Pperf: the build people get, but as the test app, so it can be measured on a phone without touching the real one.
            if (project.hasProperty("perf")) { applicationIdSuffix = ".debug"; signingConfig = signingConfigs.getByName("debug") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

extra["REACT_NATIVE_NODE_MODULES_DIR"] = rootProject.extra["REACT_NATIVE_NODE_MODULES_DIR"]

// JavaScript: bundled by the Expo CLI from rn/ into every APK.
val rnDir = rootDir.resolve("rn")
fun node(script: String) = providers.exec { workingDir(rnDir); commandLine("node", "--print", script) }.standardOutput.asText.get().trim()
fun npm(pkg: String, from: String) = File(node("require.resolve('$pkg/package.json', { paths: [require.resolve('$from/package.json')] })")).parentFile
react {
    root = rnDir
    entryFile = File(providers.exec { workingDir(rnDir); commandLine("node", "-e", "require('expo/scripts/resolveAppEntry')", rnDir.absolutePath, "android", "absolute") }.standardOutput.asText.get().trim())
    reactNativeDir = File(node("require.resolve('react-native/package.json')")).parentFile
    codegenDir = npm("@react-native/codegen", "react-native")
    hermesCommand = npm("hermes-compiler", "react-native").absolutePath + "/hermesc/%OS-BIN%/hermesc"
    cliFile = File(node("require.resolve('@expo/cli', { paths: [require.resolve('expo/package.json')] })"))
    debuggableVariants = emptyList()   // every build carries its JavaScript, a -Metro build too
    bundleCommand = "export:embed"
    enableBundleCompression = false
    autolinkLibrariesWithApp()
}

// Hilt 2.61 bundles kotlin-metadata-jvm 2.4.x and fails on Kotlin 2.5 class metadata ("maximum supported version is 2.4.0").
// Force the matching reader onto every configuration, including Hilt's annotation-processor path, until Hilt ships a newer one.
configurations.configureEach {
    resolutionStrategy.eachDependency {
        if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-metadata-jvm") useVersion(libs.versions.kotlin.get())
    }
}

dependencies {
    implementation("com.facebook.react:react-android")
    implementation("com.facebook.react:hermes-android")
    implementation("androidx.appcompat:appcompat:1.7.1")   // ReactActivity is an AppCompat activity
    implementation(project(":core:designsystem"))
    implementation(project(":core:data"))
    implementation(project(":core:speech"))
    // LiteRT-LM drags in Play Asset Delivery and, through it, WorkManager, Room 2.5 and Play services: nothing here uses them, and WorkManager's database
    // crashed the minified release build at start-up. Models are downloaded by ModelStore, not by Play.
    implementation(libs.litertlm.android) {
        exclude(group = "com.google.android.play")
        exclude(group = "androidx.work")
        exclude(group = "androidx.room")
        exclude(group = "com.google.android.gms")
    }
    implementation(libs.rich.editor)
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation.compose)
    ksp(libs.hilt.compiler)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
