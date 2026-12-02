package com.yoim.launcher

import android.app.Activity
import android.app.AppComponentFactory
import android.app.Application
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

@RequiresApi(Build.VERSION_CODES.P)
class YoimAppComponentFactory : AppComponentFactory() {

    companion object {
        private const val TAG = "YoimFactory"
        private const val MC_MAIN_ACTIVITY = "com.mojang.minecraftpe.MainActivity"
    }

    override fun instantiateApplication(cl: ClassLoader, className: String): Application {
        Log.i(TAG, "instantiateApplication: $className (loader=$cl)")
        return super.instantiateApplication(cl, className)
    }

    override fun instantiateActivity(cl: ClassLoader, className: String, intent: Intent?): Activity {
        Log.i(TAG, "instantiateActivity requested: $className")
        Log.i(TAG, "  system ClassLoader = $cl")

        if (className == MC_MAIN_ACTIVITY || className.endsWith(".MainActivity") && className.contains("minecraftpe")) {
            // Prefer the ClassLoader we prepared in YoimApplication
            var mcLoader = YoimApplication.minecraftClassLoader

            if (mcLoader == null) {
                Log.w(TAG, "minecraftClassLoader is null – trying to create package context now")
                try {
                    // Last chance: create it here (we are already in the :minecraft process)
                    val app = YoimApplication::class.java
                    // We can't easily get Application here, so fall through
                } catch (e: Exception) {
                    Log.e(TAG, "Fallback failed", e)
                }
            }

            if (mcLoader != null) {
                try {
                    Log.i(TAG, "Trying to load $className with Minecraft ClassLoader")
                    val clazz = mcLoader.loadClass(className)
                    Log.i(TAG, "Class found: $clazz")
                    val constructor = clazz.getDeclaredConstructor()
                    constructor.isAccessible = true
                    val activity = constructor.newInstance() as Activity
                    Log.i(TAG, "Successfully created real Minecraft Activity")
                    return activity
                } catch (e: ClassNotFoundException) {
                    Log.e(TAG, "Class not found even with Minecraft ClassLoader", e)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to instantiate Minecraft Activity", e)
                }
            } else {
                Log.e(TAG, "No Minecraft ClassLoader available")
            }
        }

        // Normal path for our own activities
        try {
            return super.instantiateActivity(cl, className, intent)
        } catch (e: ClassNotFoundException) {
            Log.e(TAG, "super.instantiateActivity also failed for $className", e)
            throw e
        }
    }
}
