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
 * Extract Minecraft natives into app-private storage and load them in a safe
 * order. Crash-prone integrity libs are skipped / replaced with the pairip stub.
 * Pattern taken from the open-source PE Launcher (kitsuri) approach.
 */
public final class GamePackageManager {
    private static final String TAG = "YoimGPM";
    private static final String MC_PKG = "com.mojang.minecraftpe";
    private static final String ABI = "arm64-v8a";
    private static final String MC_LIB = "libminecraftpe.so";

    /** Only skip Google pairipcore (we ship a stub). PlayFab/maesdk must be real
     *  files so libminecraftpe.so DT_NEEDED can resolve them by soname. */
    private static final Set<String> SKIP_LIBS = Set.of(
            "libpairipcore.so"
    );

    private static final Set<String> STUB_ONLY = Set.of(
            "libpairipcore.so"
    );

    private static final String[] LOAD_ORDER = {
            "libc++_shared.so",
            "libpairipcore.so",      // → our stub via loadLibrary
            "libfmod.so",
            "libMediaDecoders_Android.so",
            "libconscrypt_jni.so",
            "libHttpClient.Android.so",
            "libmaesdk.so",          // skipped / stubbed
            "libPlayFabMultiplayer.so",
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
                "natives/" + MC_PKG + "-" + ver + "-" + pi.lastUpdateTime);
        File marker = new File(dir, ".complete");

        if (!(marker.exists() && new File(dir, MC_LIB).exists())) {
            // wipe other versions
            File root = new File(context.getFilesDir(), "natives");
            File[] old = root.listFiles();
            if (old != null) for (File o : old) if (!o.equals(dir)) deleteRecursive(o);
            dir.mkdirs();
            extractFromApks(apks, dir);
            if (!new File(dir, MC_LIB).exists()) {
                throw new IllegalStateException(MC_LIB + " not found in installed Minecraft");
            }
            // Place harmless stubs for skipped libs so loadLibrary won't pull
            // the real (crashing) copies from the game's lib dir.
            installStubs(dir);
            marker.createNewFile();
        } else {
            // ensure stubs still present / real crash libs stay deleted
            installStubs(dir);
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
        Log.i(TAG, "natives ready at " + nativeLibDir);
    }

    private void extractFromApks(List<String> apks, File dir) {
        for (String apk : apks) {
            try (ZipFile zip = new ZipFile(apk)) {
                for (ZipEntry e : Collections.list(zip.entries())) {
                    String name = e.getName();
                    if (!name.startsWith("lib/" + ABI + "/") || !name.endsWith(".so")) continue;
                    String soName = name.substring(name.lastIndexOf('/') + 1);
                    if (SKIP_LIBS.contains(soName)) {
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

    /** Copy our pairip stub under the names of libs we refuse to load for real. */
    private void installStubs(File dir) {
        File stubSrc = findPairipStub();
        if (stubSrc == null) {
            Log.w(TAG, "no pairip stub found to clone");
            return;
        }
        for (String name : STUB_ONLY) {
            File dst = new File(dir, name);
            if (dst.exists() && dst.length() < 500_000) continue;
            try {
                copy(stubSrc, dst);
                Log.i(TAG, "stub installed: " + name + " (" + dst.length() + " bytes)");
            } catch (Exception e) {
                Log.w(TAG, "stub copy failed for " + name + ": " + e.getMessage());
            }
        }
        // Ensure PlayFab / maesdk exist in natives dir (from our jniLibs if extract skipped)
        ensureFromApkLibs(dir, "libPlayFabMultiplayer.so");
        ensureFromApkLibs(dir, "libmaesdk.so");
    }

    private void ensureFromApkLibs(File dir, String soName) {
        File dst = new File(dir, soName);
        if (dst.exists() && dst.length() > 500_000) return; // already a real lib
        File src = new File(appContext.getApplicationInfo().nativeLibraryDir, soName);
        if (src.exists()) {
            try {
                copy(src, dst);
                Log.i(TAG, "copied from nativeLibraryDir: " + soName + " (" + dst.length() + ")");
                return;
            } catch (Exception e) {
                Log.w(TAG, "copy " + soName + ": " + e.getMessage());
            }
        }
        try {
            ApplicationInfo ai = appContext.getApplicationInfo();
            try (ZipFile zip = new ZipFile(ai.sourceDir)) {
                ZipEntry e = zip.getEntry("lib/" + ABI + "/" + soName);
                if (e != null) {
                    try (InputStream in = zip.getInputStream(e);
                         OutputStream os = new FileOutputStream(dst)) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    }
                    Log.i(TAG, "copied from apk: " + soName + " (" + dst.length() + ")");
                    return;
                }
            }
        } catch (Exception ex) {
            Log.w(TAG, "apk copy " + soName + ": " + ex.getMessage());
        }
        Log.w(TAG, "missing " + soName + " for DT_NEEDED");
    }

    private File findPairipStub() {
        // 1) Our APK's nativeLibraryDir
        File a = new File(appContext.getApplicationInfo().nativeLibraryDir, "libpairipcore.so");
        if (a.exists()) return a;
        // 2) Extracted from our APK
        try {
            ApplicationInfo ai = appContext.getApplicationInfo();
            try (ZipFile zip = new ZipFile(ai.sourceDir)) {
                ZipEntry e = zip.getEntry("lib/" + ABI + "/libpairipcore.so");
                if (e != null) {
                    File tmp = new File(appContext.getCacheDir(), "libpairipcore_stub.so");
                    try (InputStream in = zip.getInputStream(e);
                         OutputStream os = new FileOutputStream(tmp)) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                    }
                    return tmp;
                }
            }
        } catch (Exception ignored) {}
        return null;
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
