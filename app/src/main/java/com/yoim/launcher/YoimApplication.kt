package com.yoim.launcher

import android.app.Application
import android.content.Context
import android.util.Log

/**
 * Reports com.mojang.minecraftpe as the package name (ShinApp pattern) so
 * Xbox / maesdk / PlayFab integrity checks accept the process, while the
 * real applicationId stays com.yoim.launcher for installation.
 *
 * Toggle [useRealPackage] around file/AppOps calls that break under spoof
 * (e.g. saving logs to Downloads).
 */
class YoimApplication : Application() {

    override fun getPackageName(): String =
        if (useRealPackage) REAL_PACKAGE else SPOOF

    override fun getOpPackageName(): String =
        if (useRealPackage) REAL_PACKAGE else SPOOF

    @Suppress("unused")
    fun getBasePackageName(): String =
        if (useRealPackage) REAL_PACKAGE else SPOOF

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        try {
            // Detect Minecraft using real package queries (base context)
            val ai = base.packageManager.getApplicationInfo(SPOOF, 0)
            Log.i(TAG, "Minecraft APK path: ${ai.sourceDir}")
            Log.i(TAG, "Minecraft nativeLibraryDir: ${ai.nativeLibraryDir}")
            val pe = java.io.File(ai.nativeLibraryDir, "libminecraftpe.so")
            Log.i(TAG, "libminecraftpe.so exists: ${pe.exists()}")
            minecraftClassLoader = MinecraftLoader.inject(this, SPOOF)
            try {
                val cls = Class.forName("com.mojang.minecraftpe.MainActivity", false, classLoader)
                val chain = StringBuilder()
                var c: Class<*>? = cls
                while (c != null) {
                    chain.append(c.name).append(" <- ")
                    c = c.superclass
                }
                Log.i(TAG, "Minecraft MainActivity chain: $chain")
            } catch (t: Throwable) {
                Log.w(TAG, "MainActivity probe: ${t.message}")
            }
            lastError = null
            Log.i(TAG, "Minecraft loader ready (v0.6.16-maesdk-stub-redirect)")
        } catch (t: Throwable) {
            Log.e(TAG, "MinecraftLoader failed", t)
            lastError = t
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.i(TAG, "YoimApplication onCreate ready=${lastError == null} err=${lastError?.message}")
    }

    fun isMinecraftReady(): Boolean = lastError == null && minecraftClassLoader != null

    companion object {
        private const val TAG = "Yoim"
        const val SPOOF = "com.mojang.minecraftpe"
        const val REAL_PACKAGE = "com.yoim.launcher"

        /** When true, getPackageName returns the real app id (for log/file ops). */
        @JvmField
        @Volatile
        var useRealPackage: Boolean = false

        /** Log header flag (spoof is the default game mode). */
        @JvmField
        var spoofPackageName: Boolean = true

        @JvmStatic
        var instance: YoimApplication? = null
            private set

        @JvmStatic
        var lastError: Throwable? = null

        @JvmStatic
        var minecraftClassLoader: ClassLoader? = null

        @JvmStatic
        fun realPackageName(): String = REAL_PACKAGE

        /** Run [block] with real package name so AppOps / Downloads work. */
        @JvmStatic
        inline fun <T> withRealPackage(block: () -> T): T {
            val prev = useRealPackage
            useRealPackage = true
            try {
                return block()
            } finally {
                useRealPackage = prev
            }
        }
    }
}
