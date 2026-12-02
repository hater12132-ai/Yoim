# Yoim v0.2.4 – Native path + pairipcore stub

## What changed

- Locates the installed Minecraft package at runtime
- Records `nativeLibraryDir` and APK path of official Minecraft
- Includes `libpairipcore.so` stub (from IriOptic) + `libdobby.so`
- Still uses AppComponentFactory to try loading the real MainActivity

## Important

We do **not** ship Mojang’s `libminecraftpe.so`.  
At runtime we point to the one from the installed official game.

## Next needed

A small NDK forwarder named `libminecraftpe.so` that:
1. Finds the real libminecraftpe.so from the installed game
2. Loads it / resolves ANativeActivity_onCreate
3. Calls it after optional hooks

## Build

Push → GitHub Actions → download Yoim-debug APK
