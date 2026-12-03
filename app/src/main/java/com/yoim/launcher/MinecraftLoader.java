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
 * Makes Minecraft's classes and native libs visible to OUR app ClassLoader.
 * Also preloads critical native libs by absolute path so the linker namespace
 * does not try to pull /system_ext/lib64/libc++_shared.so.
 */
final class MinecraftLoader {
    private static final String TAG = "YoimLoader";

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

        // Ours first, Minecraft after (we win on duplicate androidx/kotlin classes).
        mergeArrays(appList, mcList, "dexElements");
        mergeArrays(appList, mcList, "nativeLibraryPathElements");
        mergeLists(appList, mcList, "nativeLibraryDirectories");

        Log.i(TAG, "Injected Minecraft dex + natives into " + appLoader);

        // Critical: load Minecraft's own C++ runtime and core libs by absolute path
        // BEFORE any code path that triggers MainActivity.<clinit>.
        preloadNatives(ai.nativeLibraryDir);

        return appLoader;
    }

    /**
     * Absolute-path System.load() is the reliable way to satisfy native deps
     * when the ClassLoader namespace is restricted (clns-10).
     */
    private static void preloadNatives(String nativeLibDir) {
        if (nativeLibDir == null) return;
        File dir = new File(nativeLibDir);
        if (!dir.isDirectory()) {
            Log.w(TAG, "nativeLibraryDir missing: " + nativeLibDir);
            return;
        }

        // Order matters: C++ runtime first, then common deps, then the game.
        String[] libs = {
                "libc++_shared.so",
                "libfmod.so",
                "libHttpClient.Android.so",
                "libmaesdk.so",
                "libPlayFabMultiplayer.so",
                "libminecraftpe.so"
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
                // Non-fatal for optional libs; fatal ones will still show later.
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
