package com.yoim.launcher

import android.app.Activity
import android.app.AppComponentFactory
import android.app.Application
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * Only logs now. MinecraftActivity is found by the stock loader because
 * MinecraftLoader injected Minecraft's dex into the app ClassLoader.
 */
@RequiresApi(Build.VERSION_CODES.P)
class YoimAppComponentFactory : AppComponentFactory() {

    private companion object {
        const val TAG = "YoimFactory"
    }

    override fun instantiateApplication(cl: ClassLoader, className: String): Application {
        Log.i(TAG, "instantiateApplication: $className")
        return super.instantiateApplication(cl, className)
    }

    override fun instantiateActivity(cl: ClassLoader, className: String, intent: Intent?): Activity {
        Log.i(TAG, "instantiateActivity: $className")
        return super.instantiateActivity(cl, className, intent)
    }
}
