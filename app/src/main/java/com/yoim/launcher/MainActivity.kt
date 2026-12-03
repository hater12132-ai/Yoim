package com.yoim.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.yoim.launcher.databinding.ActivityMainBinding
import java.io.BufferedReader
import java.io.File
import java.io.FileWriter
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    companion object {
        private const val TAG = "Yoim"
        private const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        updateStatus()

        binding.btnLaunchInside.setOnClickListener {
            launchMinecraftInside()
        }

        binding.btnSaveLog.setOnClickListener {
            saveLogcat()
        }

        // Long-press "Save log" -> dump Minecraft's manifest components as XML
        binding.btnSaveLog.setOnLongClickListener {
            dumpMinecraftManifest()
            true
        }

        binding.btnInstall.setOnClickListener {
            openPlayStore()
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun isMinecraftInstalled(): Boolean {
        return try {
            packageManager.getPackageInfo(MINECRAFT_PACKAGE, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun updateStatus() {
        val installed = isMinecraftInstalled()
        val ready = (application as? YoimApplication)?.isMinecraftReady() == true

        val err = YoimApplication.lastError
        if (installed && ready) {
            binding.tvStatus.text = "Minecraft ready – press Launch Inside"
            binding.btnLaunchInside.isEnabled = true
            binding.btnInstall.isEnabled = false
        } else if (installed) {
            binding.tvStatus.text = "Minecraft installed but context not ready\n" + (err ?: "")
            binding.btnLaunchInside.isEnabled = true
            binding.btnInstall.isEnabled = false
        } else {
            binding.tvStatus.text = "Minecraft is NOT installed"
            binding.btnLaunchInside.isEnabled = false
            binding.btnInstall.isEnabled = true
        }
    }

    private fun launchMinecraftInside() {
        // Mods are read from /sdcard/Yoim/mods -> ask for "all files access" once.
        val prefs = getSharedPreferences("yoim", MODE_PRIVATE)
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager() && !prefs.getBoolean("asked_all_files", false)) {
            prefs.edit().putBoolean("asked_all_files", true).apply()
            Toast.makeText(this, "Allow 'all files access' for /sdcard/Yoim/mods, then press Launch again", Toast.LENGTH_LONG).show()
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
            return
        }
        try {
            Log.i(TAG, "Starting MinecraftActivity...")
            // maesdk checks package name — spoof only for the game process path
            YoimApplication.spoofPackageName = true
            Log.i(TAG, "package spoof enabled -> ${packageName}")
            // CRITICAL: MainActivity.<clinit> runs during activity instantiation (before onCreate)
            // and calls System.loadLibrary("c++_shared"). We must:
            //  1) extract natives to app files dir
            //  2) put that dir FIRST on the ClassLoader native search path
            //  3) System.load absolute path so the soname is already mapped
            try {
                val gpm = GamePackageManager.get(this)
                val nativeDir = gpm.nativeLibDir
                MinecraftLoader.prependNativeDir(classLoader, nativeDir)
                // also on the app classloader used by injected classes
                YoimApplication.minecraftClassLoader?.let {
                    MinecraftLoader.prependNativeDir(it, nativeDir)
                }
                val cxx = java.io.File(nativeDir, "libc++_shared.so")
                if (cxx.exists()) {
                    System.load(cxx.absolutePath)
                    Log.i(TAG, "pre-start System.load libc++_shared.so OK")
                } else {
                    Log.e(TAG, "libc++_shared.so missing after extract: $nativeDir")
                }
                // Warm the soname through loadLibrary as well (should now resolve to our dir)
                try {
                    System.loadLibrary("c++_shared")
                    Log.i(TAG, "pre-start loadLibrary(c++_shared) OK")
                } catch (t: Throwable) {
                    Log.w(TAG, "pre-start loadLibrary(c++_shared): ${t.message}")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "pre-start native prep failed", t)
            }
            val intent = Intent().setClassName(packageName, "com.yoim.launcher.MinecraftActivity")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start host activity", e)
            Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    /**
     * Writes an XML snippet with every component / permission of the installed
     * Minecraft, ready to paste into AndroidManifest.xml.
     */
    @Suppress("DEPRECATION")
    private fun dumpMinecraftManifest() {
        try {
            val flags = PackageManager.GET_ACTIVITIES or PackageManager.GET_SERVICES or
                PackageManager.GET_RECEIVERS or PackageManager.GET_PROVIDERS or
                PackageManager.GET_PERMISSIONS
            val pi = packageManager.getPackageInfo(MINECRAFT_PACKAGE, flags)
            fun isGame(n: String) = n.startsWith("com.mojang.") || n.startsWith("com.microsoft.") || n.startsWith("com.xbox.")
            val p = "android:process=\":minecraft\""
            val sb = StringBuilder("<!-- Minecraft ${pi.versionName} (${pi.longVersionCode}) -->\n")

            sb.append("\n<!-- ===== permissions ===== -->\n")
            pi.requestedPermissions?.sorted()?.forEach { sb.append("<uses-permission android:name=\"$it\" />\n") }

            for (game in listOf(true, false)) {
                sb.append(if (game) "\n<!-- ===== GAME components (paste these) ===== -->\n"
                          else "\n<!-- ===== LIBRARY components (usually skip) ===== -->\n")
                pi.activities?.filter { isGame(it.name) == game && it.name != "com.mojang.minecraftpe.MainActivity" }?.forEach {
                    sb.append("<activity android:name=\"${it.name}\" android:exported=\"${it.exported}\" $p />\n")
                }
                pi.services?.filter { isGame(it.name) == game }?.forEach {
                    sb.append("<service android:name=\"${it.name}\" android:exported=\"${it.exported}\" $p />\n")
                }
                pi.receivers?.filter { isGame(it.name) == game }?.forEach {
                    sb.append("<receiver android:name=\"${it.name}\" android:exported=\"${it.exported}\" $p />\n")
                }
                pi.providers?.filter { isGame(it.name) == game }?.forEach {
                    val auth = (it.authority ?: "").replace(MINECRAFT_PACKAGE, "\${applicationId}")
                    sb.append("<provider android:name=\"${it.name}\" android:authorities=\"$auth\" " +
                        "android:exported=\"${it.exported}\" android:grantUriPermissions=\"${it.grantUriPermissions}\" $p />\n")
                }
            }

            val dir = File(getExternalFilesDir(null), "logs").apply { mkdirs() }
            val out = File(dir, "mc_manifest_snippet.xml")
            out.writeText(sb.toString())
            try {
                val pub = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "YoimLogs").apply { mkdirs() }
                out.copyTo(File(pub, out.name), overwrite = true)
            } catch (e: Exception) { Log.w(TAG, "Could not copy to Downloads", e) }
            Toast.makeText(this, "Saved Downloads/YoimLogs/${out.name}", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Log.e(TAG, "Manifest dump failed", e)
            Toast.makeText(this, "Dump failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveLogcat() {
        try {
            // Always use public Downloads — avoids UID/package mismatch when spoof is on
            val publicDir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "YoimLogs"
            ).apply { mkdirs() }
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val logFile = File(publicDir, "yoim_$timestamp.txt")

            val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime"))
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val writer = FileWriter(logFile)
            writer.write("=== Yoim Log ===\n")
            writer.write("Time: $timestamp\n")
            writer.write("Package: ${YoimApplication.instance?.realPackageName ?: packageName}\n")
            writer.write("Spoof: ${YoimApplication.spoofPackageName}\n")
            writer.write("================\n\n")
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                if (line!!.contains("yoim", ignoreCase = true)
                    || line!!.contains("Yoim", ignoreCase = false)
                    || line!!.contains("minecraft", ignoreCase = true)
                    || line!!.contains("nativeloader", ignoreCase = true)
                    || line!!.contains("AndroidRuntime")
                    || line!!.contains("DEBUG")
                    || line!!.contains("libc")
                    || line!!.contains("FATAL")
                ) {
                    writer.write(line)
                    writer.write("\n")
                }
            }
            // Also dump full buffer tail for crashes
            writer.write("\n=== full logcat tail ===\n")
            val p2 = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime", "-t", "200"))
            val r2 = BufferedReader(InputStreamReader(p2.inputStream))
            while (r2.readLine().also { line = it } != null) {
                writer.write(line)
                writer.write("\n")
            }
            writer.flush()
            writer.close()
            reader.close()

            Log.i(TAG, "Log saved: ${logFile.absolutePath}")
            Toast.makeText(this, "Saved: Downloads/YoimLogs/${logFile.name}", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save log", e)
            Toast.makeText(this, "Failed to save log: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openPlayStore() {
        try {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("market://details?id=$MINECRAFT_PACKAGE")
                )
            )
        } catch (e: Exception) {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=$MINECRAFT_PACKAGE")
                )
            )
        }
    }
}
