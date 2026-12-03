package com.yoim.launcher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.util.List;

import dalvik.system.PathClassLoader;

/**
 * Injects Minecraft dex + native search paths into our ClassLoader.
 * Preload of natives is OPTIONAL and delayed — never kills the process.
 */
final class MinecraftLoader {
    private static final String TAG = "YoimLoader";
    private static boolean nativesPreloaded = false;

    private MinecraftLoader() {}

    static ClassLoader inject(Context ctx, String mcPackage) throws Exception {
        ApplicationInfo ai = ctx.getPackageManager().getApplicationInfo(mcPackage, 0);

        StringBuilder apks = new StringBuilder(ai.sourceDir);
        if (ai.splitSourceDirs != null) {
            for (String s : ai.splitSourceDirs) apks.append(File.pathSeparator).append(s);
        }

        ClassLoader appLoader = ctx.getClassLoader();
        PathClassLoader scratch = new PathClassLoader(apks.toString(), ai.nativeLibraryDir, appLoader.getParent());

        Object appList = pathList(appLoader);
        Object mcList = pathList(scratch);

        mergeArrays(appList, mcList, "dexElements");
        mergeArrays(appList, mcList, "nativeLibraryPathElements");
        mergeLists(appList, mcList, "nativeLibraryDirectories");

        Log.i(TAG, "Injected Minecraft dex + natives into " + appLoader);
        return appLoader;
    }

    /**
     * Call this right before starting MinecraftActivity.
     * Absolute System.load of Minecraft's own libs. Failures are logged only.
     */
    static void preloadNatives(String nativeLibDir) {
        if (nativesPreloaded) return;
        nativesPreloaded = true;

        if (nativeLibDir == null) {
            Log.w(TAG, "nativeLibDir is null, skip preload");
            return;
        }
        File dir = new File(nativeLibDir);
        if (!dir.isDirectory()) {
            Log.w(TAG, "nativeLibraryDir missing: " + nativeLibDir);
            return;
        }

        // Only the C++ runtime is critical for the namespace issue.
        // Load the rest only if present; never throw out of this method.
        String[] libs = {
                "libc++_shared.so",
                "libfmod.so",
                "libHttpClient.Android.so",
                "libmaesdk.so",
                "libPlayFabMultiplayer.so"
                // deliberately NOT loading libminecraftpe.so here —
                // let MainActivity.<clinit> do it after the runtime is ready
        };

        for (String name : libs) {
            File f = new File(dir, name);
            if (!f.exists()) {
                Log.w(TAG, "skip missing: " + f.getAbsolutePath());
                continue;
            }
            try {
                System.load(f.getAbsolutePath());
                Log.i(TAG, "preloaded: " + name);
            } catch (Throwable t) {
                Log.e(TAG, "preload failed: " + name + " -> " + t.getMessage());
            }
        }
    }

    private static Object pathList(ClassLoader cl) throws Exception {
        Field f = Class.forName("dalvik.system.BaseDexClassLoader").getDeclaredField("pathList");
        f.setAccessible(true);
        return f.get(cl);
    }

    private static void mergeArrays(Object dst, Object src, String name) throws Exception {
        Field f = dst.getClass().getDeclaredField(name);
        f.setAccessible(true);
        Object a = f.get(dst);
        Object b = f.get(src);
        int la = Array.getLength(a), lb = Array.getLength(b);
        Object merged = Array.newInstance(a.getClass().getComponentType(), la + lb);
        System.arraycopy(a, 0, merged, 0, la);
        System.arraycopy(b, 0, merged, la, lb);
        f.set(dst, merged);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void mergeLists(Object dst, Object src, String name) {
        try {
            Field f = dst.getClass().getDeclaredField(name);
            f.setAccessible(true);
            ((List) f.get(dst)).addAll((List) f.get(src));
        } catch (Throwable t) {
            Log.w(TAG, "could not merge " + name, t);
        }
    }
}
