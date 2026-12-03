package com.yoim.launcher

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import java.io.File

/**
 * Spoofs package name to com.mojang.minecraftpe so integrity libs (maesdk)
 * accept us — same approach as PE Launcher ShinApp.
 */
class YoimApplication : Application() {

    companion object {
        private const val TAG = "Yoim"
        const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"
        /** Reported to Xbox/MAE/PlayFab as the running package. */
        const val SPOOF_PACKAGE = "com.mojang.minecraftpe"

        @Volatile var minecraftContext: Context? = null
            private set
        @Volatile var minecraftClassLoader: ClassLoader? = null
            private set
        @Volatile var minecraftNativeLibDir: String? = null
            private set
        @Volatile var minecraftApkPath: String? = null
            private set
        @Volatile var lastError: String? = null
            private set
        @Volatile var instance: YoimApplication? = null
            private set
    }

    override fun getPackageName(): String = SPOOF_PACKAGE

    override fun getOpPackageName(): String = SPOOF_PACKAGE

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        instance = this
        try {
            prepareMinecraftContext()
        } catch (t: Throwable) {
            lastError = t.toString()
            Log.e(TAG, "prepareMinecraftContext failed", t)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "YoimApplication onCreate pkg=${packageName} ready=${isMinecraftReady()} err=$lastError")
    }

    private fun prepareMinecraftContext() {
        val pm = packageManager
        val appInfo: ApplicationInfo = try {
            pm.getApplicationInfo(MINECRAFT_PACKAGE, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            lastError = "Minecraft is not installed"
            Log.e(TAG, lastError!!)
            return
        }

        minecraftApkPath = appInfo.sourceDir
        minecraftNativeLibDir = appInfo.nativeLibraryDir
        Log.i(TAG, "Minecraft APK path: $minecraftApkPath")
        Log.i(TAG, "Minecraft nativeLibraryDir: $minecraftNativeLibDir")
        Log.i(TAG, "libminecraftpe.so exists: ${File(appInfo.nativeLibraryDir, "libminecraftpe.so").exists()}")

        // createPackageContext must use real installed package
        minecraftContext = createPackageContext(MINECRAFT_PACKAGE, CONTEXT_IGNORE_SECURITY)
        minecraftClassLoader = MinecraftLoader.inject(this, MINECRAFT_PACKAGE)

        val chain = StringBuilder()
        var c: Class<*>? = Class.forName("com.mojang.minecraftpe.MainActivity", false, minecraftClassLoader)
        while (c != null) {
            chain.append(c.name).append(" <- ")
            c = c.superclass
        }
        Log.i(TAG, "Minecraft MainActivity chain: $chain")
        Log.i(TAG, "Minecraft loader ready (v0.6.0-spoof-pkg)")
    }

    fun isMinecraftReady(): Boolean {
        return minecraftContext != null &&
                minecraftClassLoader != null &&
                minecraftNativeLibDir != null
    }
}
