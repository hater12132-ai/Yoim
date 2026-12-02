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
        Log.i(TAG, "instantiateApplication: $className")
        return super.instantiateApplication(cl, className)
    }

    override fun instantiateActivity(cl: ClassLoader, className: String, intent: Intent?): Activity {
        Log.i(TAG, "instantiateActivity requested: $className")

        // When Android asks for Minecraft's MainActivity, load the real one
        // from the installed Minecraft package instead of looking in our APK.
        if (className == MC_MAIN_ACTIVITY) {
            val mcLoader = YoimApplication.minecraftClassLoader
            if (mcLoader != null) {
                try {
                    Log.i(TAG, "Loading real Minecraft MainActivity via Minecraft ClassLoader")
                    val clazz = mcLoader.loadClass(MC_MAIN_ACTIVITY)
                    val activity = clazz.getDeclaredConstructor().newInstance() as Activity
                    Log.i(TAG, "Successfully created real Minecraft Activity instance")
                    return activity
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to instantiate real Minecraft MainActivity", e)
                }
            } else {
                Log.e(TAG, "Minecraft ClassLoader is null – is Minecraft installed?")
            }
        }

        // Fallback to normal behaviour for our own activities
        return super.instantiateActivity(cl, className, intent)
    }
}
