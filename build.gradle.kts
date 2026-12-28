// Plugins are declared here (apply false) and applied per module; versions live in gradle/libs.versions.toml.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    id("com.facebook.react") apply false
    id("expo-root-project")
    id("com.facebook.react.rootproject") apply false
}

// Libraries look for React Native in ../node_modules (the usual android/ folder layout); here it is beside the Gradle root. Set before the next line,
// which evaluates every module at once.
extra["REACT_NATIVE_NODE_MODULES_DIR"] = rootDir.resolve("node_modules/react-native").absolutePath
extra["reactNativeAndroidRoot"] = rootDir.resolve("node_modules/react-native")   // the same, for react-native-keyboard-controller
apply(plugin = "com.facebook.react.rootproject")
