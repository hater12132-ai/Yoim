# Yoim v0.2.9 – Activity attach attempt

We can now:
- Load the real Minecraft MainActivity class
- Create a real instance
- Load all native libs (libminecraftpe.so + PlayFab + FMOD etc.) from the installed game
- Run JNI_OnLoad successfully

This version tries to attach the real Activity and call its onCreate().
