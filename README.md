# Yoim v0.2.5 – Proxy Activity approach

## What changed

- New `MinecraftHostActivity` (our own activity)
- Launch button now starts the proxy instead of trying to start Minecraft's MainActivity directly
- Proxy uses Minecraft's ClassLoader to load `com.mojang.minecraftpe.MainActivity`
- Still detects native library path of the installed game
- Includes pairipcore stub + dobby

## Goal of this version

Prove that we can successfully load the real Minecraft Activity class from the installed game.
If this works you will see a screen saying the class was loaded.

## Next after this

Proper context attachment + native forwarder for libminecraftpe.so
