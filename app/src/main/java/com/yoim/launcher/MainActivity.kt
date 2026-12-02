package com.yoim.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.yoim.launcher.databinding.ActivityMainBinding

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

        binding.btnLaunch.setOnClickListener {
            launchMinecraftExternal()
        }

        binding.btnLaunchInside.setOnClickListener {
            launchMinecraftInside()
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
            binding.tvStatus.text = "Minecraft ready (in-process possible)"
            binding.btnLaunch.isEnabled = true
            binding.btnLaunchInside.isEnabled = true
            binding.btnInstall.isEnabled = false
        } else if (installed) {
            binding.tvStatus.text = "Minecraft installed (external only)"
            binding.btnLaunch.isEnabled = true
            binding.btnLaunchInside.isEnabled = false
            binding.btnInstall.isEnabled = false
        } else {
            binding.tvStatus.text = "Minecraft is NOT installed"
            binding.btnLaunch.isEnabled = false
            binding.btnLaunchInside.isEnabled = false
            binding.btnInstall.isEnabled = true
        }
    }

    private fun launchMinecraftExternal() {
        val intent = packageManager.getLaunchIntentForPackage(MINECRAFT_PACKAGE)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } else {
            Toast.makeText(this, "Could not launch Minecraft", Toast.LENGTH_SHORT).show()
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
