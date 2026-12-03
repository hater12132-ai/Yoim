package com.yoim.launcher

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log
import java.io.File

class YoimApplication : Application() {

    companion object {
        private const val TAG = "Yoim"
        const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"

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

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        instance = this
        try {
            prepareMinecraftContext()
        } catch (t: Throwable) {
            lastError = t.toString()
            Log.e(TAG, "prepareMinecraftContext failed in attachBaseContext", t)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "YoimApplication onCreate process=${currentProcessName()} ready=${isMinecraftReady()} err=$lastError")
    }

    private fun currentProcessName(): String {
        return try {
            Application.getProcessName()
        } catch (e: Exception) {
            "unknown"
        }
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

        val libDir = File(appInfo.nativeLibraryDir)
        if (libDir.exists()) {
            val mcpe = File(libDir, "libminecraftpe.so")
            Log.i(TAG, "libminecraftpe.so exists: ${mcpe.exists()}  path=${mcpe.absolutePath}")
        }

        minecraftContext = createPackageContext(MINECRAFT_PACKAGE, CONTEXT_IGNORE_SECURITY)
        minecraftClassLoader = MinecraftLoader.inject(this, MINECRAFT_PACKAGE)

        val chain = StringBuilder()
        var c: Class<*>? = Class.forName("com.mojang.minecraftpe.MainActivity", false, minecraftClassLoader)
        while (c != null) {
            chain.append(c.name).append(" <- ")
            c = c.superclass
        }
        Log.i(TAG, "Minecraft MainActivity chain: $chain")

        // Only in the game process: load Minecraft's libc++_shared.so so the
        // restricted linker namespace does not fall back to /system_ext.
        // Do NOT preload libmaesdk / PlayFab / fmod — they SIGSEGV early.
        if (currentProcessName().endsWith(":minecraft")) {
            MinecraftLoader.preloadCxxRuntime(minecraftNativeLibDir)
        }

        Log.i(TAG, "Minecraft loader ready (v0.5.3)")
    }

    fun isMinecraftReady(): Boolean {
        return minecraftContext != null &&
                minecraftClassLoader != null &&
                minecraftNativeLibDir != null
    }
}
