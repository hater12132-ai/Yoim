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

        /** Our own APK + native dir, used to build the child ClassLoader. */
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

            // Create package context (gives us ClassLoader + resources)
            val ctx = createPackageContext(
                MINECRAFT_PACKAGE,
                CONTEXT_INCLUDE_CODE or CONTEXT_IGNORE_SECURITY
            )
            minecraftContext = ctx
            minecraftClassLoader = ctx.classLoader

            Log.i(TAG, "Minecraft package context ready (v0.4.0)")
            Log.i(TAG, "Minecraft ClassLoader = ${ctx.classLoader}")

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
