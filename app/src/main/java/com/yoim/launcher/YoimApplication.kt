package com.yoim.launcher

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.Log

/**
 * Reports com.mojang.minecraftpe as the package name (ShinApp pattern) so
 * Xbox / maesdk / PlayFab integrity checks accept the process, while the
 * real applicationId stays com.yoim.launcher for installation.
 */
class YoimApplication : Application() {

    override fun getPackageName(): String = SPOOF

    override fun getOpPackageName(): String = SPOOF

    @Suppress("unused")
    fun getBasePackageName(): String = SPOOF

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        try {
            MinecraftLoader.init(this)
            Log.i(TAG, "Minecraft loader ready (v0.6.8-shin-spoof)")
        } catch (t: Throwable) {
            Log.e(TAG, "MinecraftLoader.init failed", t)
            loaderError = t
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.i(TAG, "YoimApplication onCreate ready=${loaderError == null} err=${loaderError?.message}")
    }

    companion object {
        private const val TAG = "Yoim"
        const val SPOOF = "com.mojang.minecraftpe"

        @JvmStatic
        var instance: YoimApplication? = null
            private set

        @JvmStatic
        var loaderError: Throwable? = null
            private set

        @JvmStatic
        fun getMinecraftClassLoader(): ClassLoader? =
            MinecraftLoader.minecraftClassLoader

        /** Real installed package for file I/O / logs (never spoofed). */
        @JvmStatic
        fun realPackageName(): String = "com.yoim.launcher"
    }
}
