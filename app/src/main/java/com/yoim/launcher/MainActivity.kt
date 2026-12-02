package com.yoim.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.yoim.launcher.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    companion object {
        // Official Minecraft Bedrock package name
        private const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        updateStatus()

        binding.btnLaunch.setOnClickListener {
            launchMinecraft()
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
        if (isMinecraftInstalled()) {
            binding.tvStatus.text = "Minecraft is installed ✓"
            binding.btnLaunch.isEnabled = true
            binding.btnInstall.isEnabled = false
        } else {
            binding.tvStatus.text = "Minecraft is NOT installed"
            binding.btnLaunch.isEnabled = false
            binding.btnInstall.isEnabled = true
        }
    }

    private fun launchMinecraft() {
        val intent = packageManager.getLaunchIntentForPackage(MINECRAFT_PACKAGE)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } else {
            Toast.makeText(this, "Could not launch Minecraft", Toast.LENGTH_SHORT).show()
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
            // Fallback to browser
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://play.google.com/store/apps/details?id=$MINECRAFT_PACKAGE")
                )
            )
        }
    }
}
