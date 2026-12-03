package com.yoim.launcher

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.File

class YoimApplication : Application() {

    companion object {
        private const val TAG = "Yoim"
        const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"

        @Volatile
        var minecraftContext: Context? = null
            private set

        @Volatile
        var minecraftClassLoader: ClassLoader? = null
            private set

        @Volatile
        var minecraftNativeLibDir: String? = null
            private set

        @Volatile
        var minecraftApkPath: String? = null
            private set

        @Volatile
        var ownApkPath: String? = null
            private set

        @Volatile
        var ownNativeLibDir: String? = null
            private set

        @Volatile
        var instance: YoimApplication? = null
            private set
    }

    // Content providers are instantiated BEFORE onCreate(), so Minecraft's loader
    // must already exist by the time attachBaseContext() returns.
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        instance = this
        ownApkPath = applicationInfo.sourceDir
        ownNativeLibDir = applicationInfo.nativeLibraryDir
        prepareMinecraftContext()
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "YoimApplication onCreate (process=${currentProcessName()}) ready=${isMinecraftReady()}")
        logInstrumentation()
    }

    /** Diagnostic: Instrumentation.mThread == null makes the system ignore our AppComponentFactory. */
    private fun logInstrumentation() {
        try {
            val at = Class.forName("android.app.ActivityThread")
            val thread = at.getMethod("currentActivityThread").invoke(null)
            val f = at.getDeclaredField("mInstrumentation").apply { isAccessible = true }
            val inst = f.get(thread)
            val t = android.app.Instrumentation::class.java.getDeclaredField("mThread").apply { isAccessible = true }
            Log.i(TAG, "Instrumentation=${inst?.javaClass?.name} mThread=${t.get(inst)}")
        } catch (e: Throwable) {
            Log.w(TAG, "Instrumentation diag failed: $e")
        }
    }

    private fun currentProcessName(): String {
        return try {
            Application.getProcessName()
        } catch (e: Exception) {
            "unknown"
        }
    }

    private fun prepareMinecraftContext() {
        try {
            val pm = packageManager
            val appInfo: ApplicationInfo = pm.getApplicationInfo(MINECRAFT_PACKAGE, 0)

            // Path to the installed Minecraft APK(s)
            minecraftApkPath = appInfo.sourceDir
            Log.i(TAG, "Minecraft APK path: $minecraftApkPath")

            // Native library directory of the installed Minecraft
            // On modern Android this is usually something like:
            // /data/app/.../com.mojang.minecraftpe-.../lib/arm64
            minecraftNativeLibDir = appInfo.nativeLibraryDir
            Log.i(TAG, "Minecraft nativeLibraryDir: $minecraftNativeLibDir")

            // Also try to find libminecraftpe.so explicitly
            val libDir = File(appInfo.nativeLibraryDir)
            if (libDir.exists()) {
                val mcpe = File(libDir, "libminecraftpe.so")
                Log.i(TAG, "libminecraftpe.so exists: ${mcpe.exists()}  path=${mcpe.absolutePath}")
            }

            // Resources/assets only: NO CONTEXT_INCLUDE_CODE. Including code instantiates
            // Minecraft's own AppComponentFactory (pairip), which loads libpairipcore and
            // is the prime suspect for the broken Instrumentation seen in the v0.4.0 log.
            minecraftContext = createPackageContext(MINECRAFT_PACKAGE, CONTEXT_IGNORE_SECURITY)

            // Make Minecraft's classes + native libs visible to our own app ClassLoader.
            minecraftClassLoader = MinecraftLoader.inject(this, MINECRAFT_PACKAGE)

            // Load (don't initialise) the game's MainActivity just to prove resolution works.
            val chain = StringBuilder()
            var c: Class<*>? = Class.forName("com.mojang.minecraftpe.MainActivity", false, minecraftClassLoader)
            while (c != null) { chain.append(c.name).append(" <- "); c = c.superclass }
            Log.i(TAG, "Minecraft MainActivity chain: $chain")
            Log.i(TAG, "Minecraft loader ready (v0.5.0)")

        } catch (e: PackageManager.NameNotFoundException) {
            Log.e(TAG, "Minecraft is not installed", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare Minecraft context", e)
        }
    }

    fun isMinecraftReady(): Boolean {
        return minecraftContext != null &&
                minecraftClassLoader != null &&
                minecraftNativeLibDir != null
    }
}
