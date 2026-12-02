# Yoim v0.2 – In-process skeleton

Minimal Minecraft Bedrock client launcher that prepares for real in-process loading.

## What works now

- Detects official Minecraft (`com.mojang.minecraftpe`)
- **Launch External** – classic Intent launch (always works)
- **Launch INSIDE** – attempts to start Minecraft’s MainActivity inside our process using:
  - Custom `AppComponentFactory`
  - `createPackageContext` + Minecraft’s own ClassLoader
  - Declared `com.mojang.minecraftpe.MainActivity` in our manifest

## Included

- `libdobby.so` (from IriOptic) ready for future native hooks
- Proper package visibility queries
- Separate process `:minecraft` for the hosted activity

## Important notes

Full in-process boot still needs:

1. Native forwarder for `libminecraftpe.so` (like KafkaLauncher’s fake lib)
2. Proper context wrapping (assets, resources, files dir)
3. Version-specific handling

This version is the Java foundation. Next step is the native side.

## Build

Push → GitHub Actions → download **Yoim-debug** artifact.
