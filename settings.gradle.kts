pluginManagement {
    // React Native's and Expo's Gradle plugins come from node_modules, so their versions follow rn/package.json.
    fun npm(pkg: String, from: String) = File(providers.exec {
        workingDir(rootDir)
        commandLine("node", "--print", "require.resolve('$pkg/package.json', { paths: [require.resolve('$from/package.json')] })")
    }.standardOutput.asText.get().trim()).parentFile
    includeBuild(npm("@react-native/gradle-plugin", "react-native").absolutePath)   // String on purpose: a File picks Settings.includeBuild, which registers no plugins
    includeBuild(npm("expo-modules-autolinking", "expo").resolve("android/expo-gradle-plugin").absolutePath)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("com.facebook.react.settings")
    id("expo-autolinking-settings")
}

dependencyResolutionManagement {
    // React Native's plugin adds repositories to every project, which FAIL_ON_PROJECT_REPOS refuses.
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories {
        google()
        mavenCentral()
    }
}

expoAutolinking { projectRoot = rootDir.resolve("rn") }
extensions.configure<com.facebook.react.ReactSettingsExtension> {
    autolinkLibrariesFromCommand(expoAutolinking.rnConfigCommand, rootDir.resolve("rn"), files("pnpm-lock.yaml"))
}
expoAutolinking.useExpoModules()
// One NDK for everything native that is built here: the one the speech engine uses.
expoAutolinking.useExpoVersionCatalog { version("ndkVersion", "27.3.13750724") }

rootProject.name = "talkto"
include(":app")
include(":core:data")
include(":core:designsystem")
include(":core:model")
include(":core:speech")
include(":tools:fakecall")
includeBuild(expoAutolinking.reactNativeGradlePlugin)
