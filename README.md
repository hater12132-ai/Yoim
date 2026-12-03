# Yoim v0.5.0 - Minecraft dex injected into app loader (no factory path)

# v0.4.0 - client

Mods: drop arm64 *.so into /sdcard/Yoim/mods (loaded before the game starts).
Long-press "Save log" to dump Minecraft manifest entries to Downloads/YoimLogs/mc_manifest_snippet.xml.

# v0.3.0 - subclass path

Instrumentation.newActivity() only constructs the object and never calls
Activity.attach(), so callActivityOnCreate() threw an NPE (mApplication == null).

Now MinecraftActivity is a real manifest-declared Activity that EXTENDS
com.mojang.minecraftpe.MainActivity (compile-time stub in :mcstubs, compileOnly).
YoimAppComponentFactory builds a child PathClassLoader (parent = Minecraft's
loader, own APK) and returns the instance, so the system attaches it normally.
