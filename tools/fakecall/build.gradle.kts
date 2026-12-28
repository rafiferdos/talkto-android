// Test tool only, never shipped: a second app that behaves like WhatsApp during a call, so meeting detection and recording can be tested without a real call.
plugins { alias(libs.plugins.android.application); alias(libs.plugins.kotlin.android) }

kotlin { jvmToolchain(17) }

android {
    namespace = "app.talkto.fakecall"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig { applicationId = "app.talkto.fakecall"; minSdk = 31; targetSdk = 36; versionCode = 1; versionName = "1" }
}
