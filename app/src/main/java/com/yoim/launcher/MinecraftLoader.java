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
 * Makes Minecraft's classes and native libs visible to OUR app ClassLoader, so the
 * system's stock "load class by name from the app loader" path can create
 * MinecraftActivity (whose superclass lives in the Minecraft APK). No
 * AppComponentFactory / Instrumentation involvement, and Minecraft's own
 * AppComponentFactory (which is what pulled in libpairipcore) is never created.
 *
 * Uses reflection on BaseDexClassLoader.pathList (greylisted, still allowed).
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
        // Scratch loader, only used to parse the APKs into dex / native "elements".
        PathClassLoader scratch = new PathClassLoader(apks.toString(), ai.nativeLibraryDir, appLoader.getParent());

        Object appList = pathList(appLoader);
        Object mcList = pathList(scratch);

        // Our own classes first, Minecraft's after (ours win on duplicate androidx/kotlin classes).
        mergeArrays(appList, mcList, "dexElements");
        mergeArrays(appList, mcList, "nativeLibraryPathElements"); // findLibrary() on API 26+
        mergeLists(appList, mcList, "nativeLibraryDirectories");

        Log.i(TAG, "Injected Minecraft dex + natives into " + appLoader);
        return appLoader;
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
            Log.w(TAG, "could not merge " + name, t); // non-fatal, the Elements array is what counts
        }
    }
}
