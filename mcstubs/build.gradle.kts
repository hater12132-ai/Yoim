plugins {
    id("com.android.library")
}

// Compile-time ONLY stub of Minecraft's classes. It is consumed with
// compileOnly(...) from :app, so it is never packaged into the APK and the
// real classes come from the installed Minecraft at runtime.
android {
    namespace = "com.mojang.stubs"
    compileSdk = 35
    defaultConfig { minSdk = 28 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
