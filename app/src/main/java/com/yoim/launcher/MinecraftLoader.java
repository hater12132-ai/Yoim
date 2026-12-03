package com.yoim.launcher;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.util.Log;

import java.io.File;
import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.util.List;

import dalvik.system.PathClassLoader;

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

        mergeArrays(appList, mcList, "dexElements");
        mergeArrays(appList, mcList, "nativeLibraryPathElements");
        mergeLists(appList, mcList, "nativeLibraryDirectories");

        Log.i(TAG, "Injected Minecraft dex + natives into " + appLoader);
        return appLoader;
    }

    /**
     * Put our extracted natives directory FIRST so System.loadLibrary("c++_shared")
     * resolves to files/natives/.../libc++_shared.so instead of /system_ext.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static void prependNativeDir(ClassLoader cl, String nativeDir) {
        if (nativeDir == null) return;
        File dir = new File(nativeDir);
        if (!dir.isDirectory()) {
            Log.w(TAG, "prependNativeDir: not a dir: " + nativeDir);
            return;
        }
        try {
            Object pathList = pathList(cl);

            // nativeLibraryDirectories (List<File>)
            Field dirsF = pathList.getClass().getDeclaredField("nativeLibraryDirectories");
            dirsF.setAccessible(true);
            List dirs = (List) dirsF.get(pathList);
            // remove existing occurrence then insert at front
            dirs.remove(dir);
            dirs.add(0, dir);

            // nativeLibraryPathElements (array of NativeLibraryElement)
            Field elemsF = pathList.getClass().getDeclaredField("nativeLibraryPathElements");
            elemsF.setAccessible(true);
            Object oldElems = elemsF.get(pathList);
            Class<?> elemClass = oldElems.getClass().getComponentType();

            Object newElem = null;
            // NativeLibraryElement(File) constructor
            for (Constructor<?> c : elemClass.getDeclaredConstructors()) {
                Class<?>[] pts = c.getParameterTypes();
                if (pts.length == 1 && pts[0] == File.class) {
                    c.setAccessible(true);
                    newElem = c.newInstance(dir);
                    break;
                }
            }
            if (newElem == null) {
                // some versions: (File, boolean) or similar
                for (Constructor<?> c : elemClass.getDeclaredConstructors()) {
                    Class<?>[] pts = c.getParameterTypes();
                    if (pts.length >= 1 && pts[0] == File.class) {
                        c.setAccessible(true);
                        Object[] args = new Object[pts.length];
                        args[0] = dir;
                        for (int i = 1; i < pts.length; i++) {
                            if (pts[i] == boolean.class) args[i] = Boolean.TRUE;
                            else if (pts[i] == Boolean.class) args[i] = Boolean.TRUE;
                            else args[i] = null;
                        }
                        newElem = c.newInstance(args);
                        break;
                    }
                }
            }

            if (newElem != null) {
                int oldLen = Array.getLength(oldElems);
                Object merged = Array.newInstance(elemClass, oldLen + 1);
                Array.set(merged, 0, newElem);
                System.arraycopy(oldElems, 0, merged, 1, oldLen);
                elemsF.set(pathList, merged);
                Log.i(TAG, "prepended native dir to pathElements: " + nativeDir);
            } else {
                Log.w(TAG, "could not construct NativeLibraryElement; dirs list only");
            }

            Log.i(TAG, "prepended native dir: " + nativeDir);
        } catch (Throwable t) {
            Log.e(TAG, "prependNativeDir failed", t);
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
