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

            // Creating the instance triggers <clinit> which loads native libs
            Log.i(TAG, "Creating instance (this triggers static init + native loads)...")
            val constructor = clazz.getDeclaredConstructor()
            constructor.isAccessible = true
            val instance = constructor.newInstance()
            Log.i(TAG, "Real Minecraft Activity instance created: $instance")

            val tv = TextView(this)
            tv.text = "Successfully loaded & instantiated Minecraft MainActivity!\n\n" +
                    "Class: $clazz\n\n" +
                    "Instance: $instance\n\n" +
                    "Native lib dir:\n${YoimApplication.minecraftNativeLibDir}\n\n" +
                    "Next: proper Activity attach + native forwarder."
            tv.setPadding(40, 40, 40, 40)
            setContentView(tv)

            Toast.makeText(this, "Minecraft class + instance OK", Toast.LENGTH_LONG).show()

        } catch (e: ClassNotFoundException) {
            Log.e(TAG, "Class not found", e)
            showError("ClassNotFoundException:\n${e.message}")
        } catch (e: ExceptionInInitializerError) {
            Log.e(TAG, "Static initializer failed", e)
            val cause = e.cause
            showError("ExceptionInInitializerError:\n${cause?.javaClass?.simpleName}: ${cause?.message}\n\n(This usually means missing permissions or native lib issues)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load/instantiate Minecraft Activity", e)
            showError("${e.javaClass.simpleName}:\n${e.message}")
        }
    }

    private fun showError(msg: String) {
        val tv = TextView(this)
        tv.text = "Error:\n\n$msg\n\nCheck Save Log for full details."
        tv.setPadding(40, 40, 40, 40)
        setContentView(tv)
        Toast.makeText(this, "Error - see log", Toast.LENGTH_LONG).show()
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
