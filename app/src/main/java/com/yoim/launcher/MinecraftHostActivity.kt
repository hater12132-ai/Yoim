package com.yoim.launcher

import android.app.Activity
import android.content.res.AssetManager
import android.content.res.Resources
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import android.widget.Toast

/**
 * Proxy activity that runs inside our process.
 * Tries to load the real Minecraft MainActivity using Minecraft's ClassLoader.
 */
class MinecraftHostActivity : Activity() {

    companion object {
        private const val TAG = "YoimHost"
        private const val MC_MAIN = "com.mojang.minecraftpe.MainActivity"
    }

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
            val instance = constructor.newInstance()
            Log.i(TAG, "Real Minecraft Activity instance created: $instance")

            // Success screen
            val tv = TextView(this)
            tv.text = "Successfully loaded Minecraft MainActivity class!\n\n" +
                    "Class: $clazz\n\n" +
                    "Instance: $instance\n\n" +
                    "Native lib dir:\n${YoimApplication.minecraftNativeLibDir}\n\n" +
                    "Next step is proper context + native forwarder."
            tv.setPadding(40, 40, 40, 40)
            setContentView(tv)

            Toast.makeText(this, "Minecraft class loaded successfully", Toast.LENGTH_LONG).show()

        } catch (e: ClassNotFoundException) {
            Log.e(TAG, "Class not found", e)
            showError("ClassNotFoundException:\n${e.message}")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load/instantiate Minecraft Activity", e)
            showError("${e.javaClass.simpleName}:\n${e.message}")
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
