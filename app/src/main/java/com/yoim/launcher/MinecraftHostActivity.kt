package com.yoim.launcher

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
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
 * Host activity that loads the real Minecraft MainActivity
 * and tries to run it inside our process.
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
            text = "Preparing Minecraft..."
        }
        root.addView(statusView, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)

        Log.i(TAG, "MinecraftHostActivity.onCreate")
        Log.i(TAG, "minecraftClassLoader = ${YoimApplication.minecraftClassLoader}")
        Log.i(TAG, "minecraftNativeLibDir = ${YoimApplication.minecraftNativeLibDir}")

        // Run the heavy work after the window is ready
        Handler(Looper.getMainLooper()).post {
            tryLaunchMinecraft()
        }
    }

    private fun tryLaunchMinecraft() {
        val mcLoader = YoimApplication.minecraftClassLoader
        val mcContext = YoimApplication.minecraftContext

        if (mcLoader == null || mcContext == null) {
            showError("Minecraft context not ready")
            return
        }

        try {
            Log.i(TAG, "Loading class $MC_MAIN ...")
            val clazz = mcLoader.loadClass(MC_MAIN)
            Log.i(TAG, "Class loaded: $clazz")

            // Create the real instance
            val constructor = clazz.getDeclaredConstructor()
            constructor.isAccessible = true
            val realActivity = constructor.newInstance() as Activity
            Log.i(TAG, "Instance created: $realActivity")

            // Try the classic "attach" approach used by many loaders
            attachRealActivity(realActivity)

            // Call onCreate on the real activity
            Log.i(TAG, "Calling realActivity.onCreate()...")
            val onCreate = Activity::class.java.getDeclaredMethod("onCreate", Bundle::class.java)
            onCreate.isAccessible = true
            onCreate.invoke(realActivity, null)

            Log.i(TAG, "realActivity.onCreate() finished")
            updateStatus("Minecraft onCreate() called successfully!\n\nIf the game does not appear, we still need full window attachment.")

            Toast.makeText(this, "Minecraft onCreate called", Toast.LENGTH_LONG).show()

        } catch (e: Exception) {
            Log.e(TAG, "Launch failed", e)
            showError("${e.javaClass.simpleName}:\n${e.message}\n\n${e.stackTraceToString().take(800)}")
        }
    }

    /**
     * Attempts to attach the real Activity instance to the system.
     * This is the critical step many clients do via reflection.
     */
    private fun attachRealActivity(realActivity: Activity) {
        try {
            Log.i(TAG, "Attempting to attach real Activity...")

            // Set the base context
            val attachBaseContext = Context::class.java.getDeclaredMethod(
                "attachBaseContext", Context::class.java
            )
            // ContextWrapper.attachBaseContext is protected
            val method = Activity::class.java.superclass
                .getDeclaredMethod("attachBaseContext", Context::class.java)
            method.isAccessible = true
            method.invoke(realActivity, this)
            Log.i(TAG, "attachBaseContext done")

        } catch (e: Exception) {
            Log.w(TAG, "attachBaseContext failed (expected on some versions): ${e.message}")
        }

        try {
            // Try to set mApplication
            val appField = Activity::class.java.getDeclaredField("mApplication")
            appField.isAccessible = true
            appField.set(realActivity, application)
            Log.i(TAG, "mApplication set")
        } catch (e: Exception) {
            Log.w(TAG, "Could not set mApplication: ${e.message}")
        }

        try {
            // Try to set mWindow
            val windowField = Activity::class.java.getDeclaredField("mWindow")
            windowField.isAccessible = true
            windowField.set(realActivity, window)
            Log.i(TAG, "mWindow set")
        } catch (e: Exception) {
            Log.w(TAG, "Could not set mWindow: ${e.message}")
        }
    }

    private fun updateStatus(msg: String) {
        runOnUiThread {
            statusView?.text = msg
        }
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
