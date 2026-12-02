# Yoim

Minimal Minecraft Bedrock launcher for Android.

This is the first step of a custom client. Right now it only:

- Detects if official Minecraft (`com.mojang.minecraftpe`) is installed
- Lets you launch it with one button
- Offers a button to open the Play Store if Minecraft is missing

## How to build (no Android Studio needed)

1. Push this repo to GitHub
2. Go to the **Actions** tab
3. Wait for the "Build Debug APK" workflow to finish (or click **Run workflow**)
4. Download the artifact named **Yoim-debug**
5. Install the APK on your phone

## Requirements

- Official Minecraft Bedrock from Google Play must be installed on the device
- Android 8.0+ (API 26)

## Next steps

After this basic launcher works we can add:

- Native mod preloading
- In-process loading (KafkaLauncher style)
- Overlay / menu
- FPS unlock, etc.

## Package

`com.yoim.launcher`
