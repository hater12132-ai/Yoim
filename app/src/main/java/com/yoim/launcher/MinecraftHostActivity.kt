package com.yoim.launcher

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.Context
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import android.widget.Toast
import java.lang.reflect.Method

/**
 * Proxy activity that runs inside our process.
 * Tries to load the real Minecraft MainActivity using Minecraft's ClassLoader
 * and Minecraft's resources/assets.
 */
class MinecraftHostActivity : Activity() {

    companion object {
        private const val TAG = "YoimHost"
        private const val MC_MAIN = "com.mojang.minecraftpe.MainActivity"
    }

    private var realActivity: Activity? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Log.i(TAG, "MinecraftHostActivity.onCreate")
        Log.i(TAG, "minecraftClassLoader = ${YoimApplication.minecraftClassLoader}")
        Log.i(TAG, "minecraftNativeLibDir = ${YoimApplication.minecraftNativeLibDir}")
        Log.i(TAG, "minecraftApkPath = ${YoimApplication.minecraftApkPath}")

        val mcLoader = YoimApplication.minecraftClassLoader
        val mcContext = YoimApplication.minecraftContext

        if (mcLoader == null || mcContext == null) {
            showError("Minecraft context not ready")
            return
        }

        try {
            Log.i(TAG, "Loading class $MC_MAIN ...")
            val clazz = mcLoader.loadClass(MC_MAIN)
            Log.i(TAG, "Class loaded successfully: $clazz")

            // Try to create an instance
            val constructor = clazz.getDeclaredConstructor()
            constructor.isAccessible = true
            val instance = constructor.newInstance() as Activity
            realActivity = instance
            Log.i(TAG, "Real Minecraft Activity instance created")

            // Try to give it a base context (this is the hard part)
            try {
                val attachMethod: Method = Activity::class.java.getDeclaredMethod(
                    "attach",
                    Context::class.java,
                    Class.forName("android.app.ActivityThread"),
                    android.app.Instrumentation::class.java,
                    android.os.IBinder::class.java,
                    Int::class.javaPrimitiveType,
                    Application::class.java,
                    Intent::class.java,
                    android.content.pm.ActivityInfo::class.java,
                    CharSequence::class.java,
                    Activity::class.java,
                    String::class.java,
                    android.app.Activity.NonConfigurationInstances::class.java,
                    android.content.res.Configuration::class.java,
                    String::class.java,
                    android.view.Window::class.java,
                    android.view.WindowManager::class.java,
                    Boolean::class.javaPrimitiveType,
                    Boolean::class.javaPrimitiveType
                )
                // Too complex / version dependent – just log for now
                Log.w(TAG, "Full Activity.attach is complex, skipping full attach for now")
            } catch (e: Exception) {
                Log.w(TAG, "Could not reflect attach method: ${e.message}")
            }

            // At least prove we got the class and can create it
            val tv = TextView(this)
            tv.text = "Successfully loaded Minecraft MainActivity class!\n\n" +
                    "Class: $clazz\n\n" +
                    "Native lib dir:\n${YoimApplication.minecraftNativeLibDir}\n\n" +
                    "Next step is proper context + native forwarder."
            tv.setPadding(40, 40, 40, 40)
            setContentView(tv)

            Toast.makeText(this, "Minecraft class loaded successfully", Toast.LENGTH_LONG).show()

        } catch (e: ClassNotFoundException) {
            Log.e(TAG, "Class not found", e)
            showError("ClassNotFoundException: ${e.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load/instantiate Minecraft Activity", e)
            showError("${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun showError(msg: String) {
        val tv = TextView(this)
        tv.text = "Error:\n\n$msg\n\nCheck Save Log for details."
        tv.setPadding(40, 40, 40, 40)
        setContentView(tv)
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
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
