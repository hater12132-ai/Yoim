package com.yoim.launcher

import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.util.Log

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

        // Keep a static reference so the factory in any process can reach it
        @Volatile
        var instance: YoimApplication? = null
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.i(TAG, "YoimApplication onCreate (process=${getProcessName()})")
        prepareMinecraftContext()
    }

    private fun getProcessName(): String {
        return try {
            android.app.Application.getProcessName()
        } catch (e: Exception) {
            "unknown"
        }
    }

    private fun prepareMinecraftContext() {
        try {
            val ctx = createPackageContext(
                MINECRAFT_PACKAGE,
                CONTEXT_INCLUDE_CODE or CONTEXT_IGNORE_SECURITY
            )
            minecraftContext = ctx
            minecraftClassLoader = ctx.classLoader
            Log.i(TAG, "Minecraft package context ready")
            Log.i(TAG, "Minecraft ClassLoader = ${ctx.classLoader}")
        } catch (e: PackageManager.NameNotFoundException) {
            Log.e(TAG, "Minecraft is not installed", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create Minecraft package context", e)
        }
    }

    fun isMinecraftReady(): Boolean {
        return minecraftContext != null && minecraftClassLoader != null
    }
}
