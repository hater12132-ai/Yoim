package com.yoim.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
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

        if (installed && ready) {
            binding.tvStatus.text = "Minecraft ready – press Launch Inside"
            binding.btnLaunchInside.isEnabled = true
            binding.btnInstall.isEnabled = false
        } else if (installed) {
            binding.tvStatus.text = "Minecraft installed but context not ready"
            binding.btnLaunchInside.isEnabled = true
            binding.btnInstall.isEnabled = false
        } else {
            binding.tvStatus.text = "Minecraft is NOT installed"
            binding.btnLaunchInside.isEnabled = false
            binding.btnInstall.isEnabled = true
        }
    }

    private fun launchMinecraftInside() {
        try {
            Log.i(TAG, "Attempting in-process launch...")
            val intent = Intent()
            intent.setClassName(packageName, "com.mojang.minecraftpe.MainActivity")
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            Toast.makeText(this, "Starting Minecraft inside Yoim...", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.e(TAG, "In-process launch failed", e)
            Toast.makeText(this, "In-process failed: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveLogcat() {
        try {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val dir = File(getExternalFilesDir(null), "logs")
            if (!dir.exists()) dir.mkdirs()

            val logFile = File(dir, "yoim_$timestamp.txt")

            // Clear old buffer a bit and grab recent logs
            val process = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "threadtime"))
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val writer = FileWriter(logFile)

            writer.write("=== Yoim Log ===\n")
            writer.write("Time: $timestamp\n")
            writer.write("Package: $packageName\n")
            writer.write("================\n\n")

            var line: String?
            while (reader.readLine().also { line = it } != null) {
                // Keep only relevant lines to keep file smaller
                val l = line ?: continue
                if (l.contains("Yoim") ||
                    l.contains("yoim") ||
                    l.contains("minecraftpe") ||
                    l.contains("Minecraft") ||
                    l.contains("AndroidRuntime") ||
                    l.contains("FATAL") ||
                    l.contains("Exception") ||
                    l.contains("Error") ||
                    l.contains("crash")
                ) {
                    writer.write(l)
                    writer.write("\n")
                }
            }

            reader.close()
            writer.flush()
            writer.close()

            val msg = "Log saved:\n${logFile.absolutePath}"
            Log.i(TAG, msg)
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()

            // Also try to copy to a more visible place
            try {
                val publicDir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "YoimLogs")
                if (!publicDir.exists()) publicDir.mkdirs()
                val publicFile = File(publicDir, logFile.name)
                logFile.copyTo(publicFile, overwrite = true)
                Toast.makeText(this, "Also copied to Downloads/YoimLogs/", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Log.w(TAG, "Could not copy to Downloads", e)
            }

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
