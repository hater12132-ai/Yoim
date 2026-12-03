package com.yoim.launcher

import android.app.Activity
import android.app.AppComponentFactory
import android.app.Application
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import dalvik.system.PathClassLoader

@RequiresApi(Build.VERSION_CODES.P)
class YoimAppComponentFactory : AppComponentFactory() {

    companion object {
        private const val TAG = "YoimFactory"
        private const val MC_MAIN_ACTIVITY = "com.mojang.minecraftpe.MainActivity"
        private const val OUR_MC_ACTIVITY = "com.yoim.launcher.MinecraftActivity"

        @Volatile
        private var childLoader: ClassLoader? = null

        /**
         * ClassLoader that can see BOTH Minecraft's classes (parent) and our
         * MinecraftActivity (own APK). Parent-first, so MinecraftActivity is not
         * found in Minecraft's loader and is defined here, with its superclass
         * com.mojang.minecraftpe.MainActivity resolved through the parent.
         */
        @Synchronized
        private fun getChildLoader(): ClassLoader? {
            childLoader?.let { return it }
            val mcLoader = YoimApplication.minecraftClassLoader ?: return null
            val apk = YoimApplication.ownApkPath ?: return null
            val loader = PathClassLoader(apk, YoimApplication.ownNativeLibDir, mcLoader)
            childLoader = loader
            return loader
        }
    }

    override fun instantiateApplication(cl: ClassLoader, className: String): Application {
        Log.i(TAG, "instantiateApplication: $className")
        return super.instantiateApplication(cl, className)
    }

    /** Fallback for Minecraft's own components declared in our manifest. */
    private fun loadFromMc(className: String): Class<*>? =
        try { getChildLoader()?.loadClass(className) } catch (e: Throwable) {
            Log.e(TAG, "MC component not loadable: $className", e); null
        }

    override fun instantiateService(cl: ClassLoader, className: String, intent: Intent?): Service =
        try { super.instantiateService(cl, className, intent) } catch (e: ClassNotFoundException) {
            (loadFromMc(className)?.getDeclaredConstructor()?.newInstance() as? Service) ?: throw e
        }

    override fun instantiateReceiver(cl: ClassLoader, className: String, intent: Intent?): BroadcastReceiver =
        try { super.instantiateReceiver(cl, className, intent) } catch (e: ClassNotFoundException) {
            (loadFromMc(className)?.getDeclaredConstructor()?.newInstance() as? BroadcastReceiver) ?: throw e
        }

    override fun instantiateProvider(cl: ClassLoader, className: String): ContentProvider =
        try { super.instantiateProvider(cl, className) } catch (e: ClassNotFoundException) {
            (loadFromMc(className)?.getDeclaredConstructor()?.newInstance() as? ContentProvider) ?: throw e
        }

    override fun instantiateActivity(cl: ClassLoader, className: String, intent: Intent?): Activity {
        Log.i(TAG, "instantiateActivity requested: $className")

        if (className == OUR_MC_ACTIVITY) {
            val loader = getChildLoader()
            if (loader != null) {
                try {
                    // Diagnostics: shows whether the game uses NativeActivity or GameActivity.
                    val chain = StringBuilder()
                    var c: Class<*>? = loader.loadClass(MC_MAIN_ACTIVITY)
                    while (c != null) { chain.append(c.name).append(" <- "); c = c.superclass }
                    Log.i(TAG, "Minecraft MainActivity chain: $chain")

                    val clazz = loader.loadClass(className)
                    Log.i(TAG, "$className defined by ${clazz.classLoader}, super=${clazz.superclass?.name}")
                    val ctor = clazz.getDeclaredConstructor()
                    ctor.isAccessible = true
                    return ctor.newInstance() as Activity
                } catch (e: Throwable) {
                    Log.e(TAG, "Failed to create MinecraftActivity", e)
                }
            } else {
                Log.e(TAG, "Minecraft loader / own APK path not ready")
            }
        }

        return try {
            super.instantiateActivity(cl, className, intent)
        } catch (e: ClassNotFoundException) {
            // other Minecraft activities (sign-in, file picker, ...)
            (loadFromMc(className)?.getDeclaredConstructor()?.newInstance() as? Activity) ?: throw e
        }
    }
}
