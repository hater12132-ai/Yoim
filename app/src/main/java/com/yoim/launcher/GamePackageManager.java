package com.yoim.launcher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Extract Minecraft natives. Strip libmaesdk.so from libminecraftpe DT_NEEDED
 * (maesdk SIGSEGV / SecurityException under custom package). Keep real PlayFab.
 * Stub only pairipcore.
 */
public final class GamePackageManager {
    private static final String TAG = "YoimGPM";
    private static final String MC_PKG = "com.mojang.minecraftpe";
    private static final String ABI = "arm64-v8a";
    private static final String MC_LIB = "libminecraftpe.so";

    private static final Set<String> SKIP_EXTRACT = Set.of("libpairipcore.so", "libPlayFabMultiplayer.so");

    private static final String[] LOAD_ORDER = {
            "libc++_shared.so",
            "libpairipcore.so",
            "libfmod.so",
            "libMediaDecoders_Android.so",
            "libconscrypt_jni.so",
            "libHttpClient.Android.so",
            "libPlayFabMultiplayer.so",
            // maesdk intentionally NOT loaded — DT_NEEDED removed from minecraftpe
            MC_LIB
    };

    private static GamePackageManager instance;

    private final Context appContext;
    private final String nativeLibDir;
    private final AssetManager assetManager;

    public static synchronized GamePackageManager get(Context ctx) throws Exception {
        if (instance == null) {
            instance = new GamePackageManager(ctx.getApplicationContext());
        }
        return instance;
    }

    private GamePackageManager(Context context) throws Exception {
        this.appContext = context;
        PackageManager pm = context.getPackageManager();
        ApplicationInfo ai = pm.getApplicationInfo(MC_PKG, 0);
        PackageInfo pi = pm.getPackageInfo(MC_PKG, 0);

        List<String> apks = new ArrayList<>();
        apks.add(ai.sourceDir);
        if (ai.splitSourceDirs != null) {
            Collections.addAll(apks, ai.splitSourceDirs);
        }

        long ver = pi.getLongVersionCode();
        File dir = new File(context.getFilesDir(),
                "natives/v14-" + MC_PKG + "-" + ver + "-" + pi.lastUpdateTime);
        File marker = new File(dir, ".complete");

        if (!(marker.exists() && new File(dir, MC_LIB).exists())) {
            File root = new File(context.getFilesDir(), "natives");
            File[] old = root.listFiles();
            if (old != null) for (File o : old) if (!o.equals(dir)) deleteRecursive(o);
            dir.mkdirs();
            extractFromApks(apks, dir);
            if (!new File(dir, MC_LIB).exists()) {
                throw new IllegalStateException(MC_LIB + " not found in installed Minecraft");
            }
            installForced(dir);
            marker.createNewFile();
        } else {
            installForced(dir);
        }

        this.nativeLibDir = dir.getAbsolutePath();
        AssetManager am;
        try {
            am = context.createPackageContext(MC_PKG, Context.CONTEXT_IGNORE_SECURITY).getAssets();
        } catch (Exception e) {
            Log.w(TAG, "createPackageContext assets failed: " + e.getMessage());
            am = context.getAssets();
        }
        this.assetManager = am;
        stripMaesdkNeeded(dir);
        Log.i(TAG, "natives ready at " + nativeLibDir);
    }

    private void extractFromApks(List<String> apks, File dir) {
        for (String apk : apks) {
            try (ZipFile zip = new ZipFile(apk)) {
                for (ZipEntry e : Collections.list(zip.entries())) {
                    String name = e.getName();
                    if (!name.startsWith("lib/" + ABI + "/") || !name.endsWith(".so")) continue;
                    String soName = name.substring(name.lastIndexOf('/') + 1);
                    if (SKIP_EXTRACT.contains(soName)) {
                        Log.i(TAG, "skip extract: " + soName);
                        continue;
                    }
                    File out = new File(dir, soName);
                    try (InputStream in = zip.getInputStream(e);
                         OutputStream os = new FileOutputStream(out)) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    }
                    Log.i(TAG, "extracted: " + soName);
                }
            } catch (Exception ex) {
                Log.w(TAG, "extract failed for " + apk + ": " + ex.getMessage());
            }
        }
    }

    private void installForced(File dir) {
        // pairip stub + real PlayFab from our APK
        String[] names = { "libpairipcore.so", "libPlayFabMultiplayer.so" };
        for (String name : names) {
            File dst = new File(dir, name);
            File src = new File(appContext.getApplicationInfo().nativeLibraryDir, name);
            try {
                if (src.exists()) {
                    copy(src, dst);
                    Log.i(TAG, "native installed: " + name + " (" + dst.length() + ")");
                    continue;
                }
                try (ZipFile zip = new ZipFile(appContext.getApplicationInfo().sourceDir)) {
                    ZipEntry e = zip.getEntry("lib/" + ABI + "/" + name);
                    if (e != null) {
                        try (InputStream in = zip.getInputStream(e);
                             OutputStream os = new FileOutputStream(dst)) {
                            byte[] buf = new byte[64 * 1024];
                            int n;
                            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                        }
                        Log.i(TAG, "native from apk: " + name + " (" + dst.length() + ")");
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "install " + name + ": " + e.getMessage());
            }
        }
    }

    /** Remove DT_NEEDED libmaesdk.so from libminecraftpe.so (pure Java ELF patch). */
    private void stripMaesdkNeeded(File dir) {
        // Prefer REAL libmaesdk from Minecraft install (symbols), then NOP JNI_OnLoad.
        try {
            File mae = new File(dir, "libmaesdk.so");
            if (!mae.exists() || mae.length() < 100_000) {
                // copy from official MC nativeLibraryDir
                String mcNative = null;
                try {
                    android.content.pm.ApplicationInfo ai =
                            app.getPackageManager().getApplicationInfo("com.mojang.minecraftpe", 0);
                    mcNative = ai.nativeLibraryDir;
                } catch (Throwable ignored) {}
                if (mcNative != null) {
                    File src = new File(mcNative, "libmaesdk.so");
                    if (src.exists()) {
                        java.nio.file.Files.copy(src.toPath(), mae.toPath(),
                                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                        Log.i(TAG, "copied real libmaesdk.so from MC (" + mae.length() + ")");
                    }
                }
            }
            if (mae.exists()) {
                boolean nop = ElfJniOnLoadNop.nopJniOnLoad(mae.getAbsolutePath());
                Log.i(TAG, "NOP maesdk JNI_OnLoad -> " + nop + " size=" + mae.length());
            } else {
                Log.w(TAG, "no libmaesdk.so available");
            }
        } catch (Throwable t) {
            Log.e(TAG, "maesdk prepare failed", t);
        }

        // PlayFab already installed from assets (real) — NOP its JNI_OnLoad
        File pf = new File(dir, "libPlayFabMultiplayer.so");
        if (pf.exists()) {
            boolean nop = ElfJniOnLoadNop.nopJniOnLoad(pf.getAbsolutePath());
            Log.i(TAG, "NOP PlayFab JNI_OnLoad -> " + nop);
        }
        // Do NOT redirect maesdk DT_NEEDED — we need its symbols (DebugEventSource vtable)
    }

    public void loadAllLibraries() {
        for (String name : LOAD_ORDER) {
            try {
                if (name.equals("libpairipcore.so")) {
                    System.loadLibrary("pairipcore");
                    Log.i(TAG, "loaded pairipcore STUB");
                    continue;
                }
                File f = new File(nativeLibDir, name);
                if (f.exists()) {
                    System.load(f.getAbsolutePath());
                    Log.i(TAG, "loaded: " + name);
                } else if (name.equals(MC_LIB)) {
                    throw new UnsatisfiedLinkError(MC_LIB + " missing in " + nativeLibDir);
                } else {
                    Log.w(TAG, "missing optional: " + name);
                }
            } catch (Throwable t) {
                if (name.equals(MC_LIB)) throw t;
                Log.w(TAG, "skip " + name + ": " + t.getMessage());
            }
        }
    }

    public String getNativeLibDir() { return nativeLibDir; }
    public String getMinecraftPePath() { return new File(nativeLibDir, MC_LIB).getAbsolutePath(); }
    public AssetManager getAssets() { return assetManager; }

    private static void copy(File src, File dst) throws Exception {
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    private static void deleteRecursive(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursive(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
