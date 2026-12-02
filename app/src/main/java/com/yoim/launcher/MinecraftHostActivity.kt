package com.yoim.launcher

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Host that prepares the Minecraft ClassLoader and then asks the system
 * to create the real MainActivity using Instrumentation.
 */
class MinecraftHostActivity : Activity() {

    companion object {
        private const val TAG = "YoimHost"
        private const val MC_MAIN = "com.mojang.minecraftpe.MainActivity"
    }

    private var statusView: TextView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        statusView = TextView(this).apply {
            setPadding(40, 40, 40, 40)
            text = "Preparing Minecraft via Instrumentation..."
        }
        root.addView(statusView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)

        Log.i(TAG, "MinecraftHostActivity.onCreate")
        Log.i(TAG, "minecraftClassLoader = ${YoimApplication.minecraftClassLoader}")
        Log.i(TAG, "minecraftNativeLibDir = ${YoimApplication.minecraftNativeLibDir}")

        Handler(Looper.getMainLooper()).post {
            tryLaunchWithInstrumentation()
        }
    }

    private fun tryLaunchWithInstrumentation() {
        val mcLoader = YoimApplication.minecraftClassLoader
        if (mcLoader == null) {
            showError("Minecraft ClassLoader is null")
            return
        }

        try {
            // Get the current Instrumentation
            val activityThreadClass = Class.forName("android.app.ActivityThread")
            val currentActivityThread = activityThreadClass.getMethod("currentActivityThread").invoke(null)
            val instrumentationField = activityThreadClass.getDeclaredField("mInstrumentation")
            instrumentationField.isAccessible = true
            val instrumentation = instrumentationField.get(currentActivityThread) as Instrumentation

            Log.i(TAG, "Got Instrumentation: $instrumentation")

            // Create the real activity using the Minecraft ClassLoader
            Log.i(TAG, "Calling instrumentation.newActivity() with Minecraft ClassLoader...")
            val realActivity = instrumentation.newActivity(mcLoader, MC_MAIN, intent)
            Log.i(TAG, "newActivity returned: $realActivity")

            // Now let the system call the lifecycle
            Log.i(TAG, "Calling instrumentation.callActivityOnCreate()...")
            instrumentation.callActivityOnCreate(realActivity, null)
            Log.i(TAG, "callActivityOnCreate finished")

            updateStatus(
                "Instrumentation path succeeded!\n\n" +
                "Activity: $realActivity\n\n" +
                "If the game screen does not appear, we still need full window / token attachment.\n" +
                "But native libs and class loading are fully working."
            )
            Toast.makeText(this, "Instrumentation path OK", Toast.LENGTH_LONG).show()

        } catch (e: Exception) {
            Log.e(TAG, "Instrumentation launch failed", e)
            val cause = e.cause
            showError(
                "${e.javaClass.simpleName}: ${e.message}\n\n" +
                "Cause: ${cause?.javaClass?.simpleName}: ${cause?.message}\n\n" +
                e.stackTraceToString().take(900)
            )
        }
    }

    private fun updateStatus(msg: String) {
        runOnUiThread { statusView?.text = msg }
    }

    private fun showError(msg: String) {
        runOnUiThread {
            statusView?.text = "Error:\n\n$msg"
            Toast.makeText(this, "Error - see log", Toast.LENGTH_LONG).show()
        }
    }

    override fun getClassLoader(): ClassLoader {
        return YoimApplication.minecraftClassLoader ?: super.getClassLoader()
    }

    override fun getAssets(): AssetManager {
        return YoimApplication.minecraftContext?.assets ?: super.getAssets()
    }

    override fun getResources(): Resources {
        return YoimApplication.minecraftContext?.resources ?: super.getResources()
    }
}
