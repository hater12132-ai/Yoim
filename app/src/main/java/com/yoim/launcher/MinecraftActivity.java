package com.yoim.launcher;

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.util.Log;
import android.view.Display;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * A REAL Activity (declared in our manifest, attached by the system) whose
 * superclass is Minecraft's own com.mojang.minecraftpe.MainActivity.
 *
 * Plain Java and free of references to other Yoim classes: this class is
 * defined by a child ClassLoader (see YoimAppComponentFactory) whose parent is
 * Minecraft's loader, so any Yoim class touched from here would be loaded a
 * second time with empty static state.
 */
public class MinecraftActivity extends com.mojang.minecraftpe.MainActivity {
    private static final String TAG = "YoimMC";
    private static final String MC_PACKAGE = "com.mojang.minecraftpe";

    private Resources mcResources;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(newBase);
        try {
            // No CONTEXT_INCLUDE_CODE: we only want Minecraft's resources/assets.
            Context mc = newBase.createPackageContext(MC_PACKAGE, Context.CONTEXT_IGNORE_SECURITY);
            mcResources = mc.getResources();
        } catch (Exception e) {
            Log.e(TAG, "Could not get Minecraft resources", e);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // libminecraftpe.so is already loaded (MainActivity's static init ran when
        // this class was instantiated) but the game's native side has not started yet.
        applyQol();
        loadMods();
        super.onCreate(savedInstanceState);
    }

    // ------------------------------------------------------------------ mods

    /**
     * Loads native mods (*.so, arm64) with System.load(), each one isolated so a
     * broken mod cannot stop the game. A mod hooks the game from JNI_OnLoad.
     * Looked up in (first name wins):
     *   /sdcard/Yoim/mods                    (needs "all files access")
     *   <external files dir>/mods            (Android/data/com.yoim.launcher/files/mods)
     *   <files dir>/mods
     * Rename a mod to *.so.off to disable it.
     */
    private void loadMods() {
        try {
            File run = new File(getFilesDir(), "mods_run");
            run.mkdirs();
            File[] old = run.listFiles();
            if (old != null) for (File o : old) o.delete();

            File ext = getExternalFilesDir(null);
            File[] dirs = new File[] {
                new File(Environment.getExternalStorageDirectory(), "Yoim/mods"),
                ext != null ? new File(ext, "mods") : null,
                new File(getFilesDir(), "mods")
            };
            Set<String> seen = new HashSet<>();
            for (File dir : dirs) {
                if (dir == null) continue;
                File[] list = dir.listFiles();
                if (list == null) continue;
                Arrays.sort(list);
                for (File src : list) {
                    String name = src.getName();
                    if (!name.endsWith(".so") || !seen.add(name)) continue;
                    try {
                        // Copy into app-private storage: external storage is mounted noexec.
                        File dst = new File(run, name);
                        copy(src, dst);
                        dst.setReadOnly();
                        System.load(dst.getAbsolutePath());
                        Log.i(TAG, "Mod loaded: " + name);
                    } catch (Throwable t) {
                        Log.e(TAG, "Mod FAILED: " + name, t);
                    }
                }
            }
            Log.i(TAG, "Mods done: " + seen.size() + " found");
        } catch (Throwable t) {
            Log.e(TAG, "Mod loader failed", t);
        }
    }

    private static void copy(File src, File dst) throws Exception {
        try (InputStream in = new FileInputStream(src); OutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
    }

    // ------------------------------------------------------------ QoL tweaks
    // Pure Java, no game hooks, each one independent and failure-safe.

    @SuppressWarnings("deprecation")
    private void applyQol() {
        final Window w = getWindow();
        try { // screen never dims while playing
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Throwable t) { Log.w(TAG, "keep-screen-on", t); }

        try { // highest refresh rate at the current resolution + draw into the notch
            WindowManager.LayoutParams lp = w.getAttributes();
            Display d = getWindowManager().getDefaultDisplay();
            Display.Mode cur = d.getMode();
            Display.Mode best = cur;
            for (Display.Mode m : d.getSupportedModes()) {
                if (m.getPhysicalWidth() == cur.getPhysicalWidth()
                        && m.getPhysicalHeight() == cur.getPhysicalHeight()
                        && m.getRefreshRate() > best.getRefreshRate()) {
                    best = m;
                }
            }
            lp.preferredDisplayModeId = best.getModeId();
            lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
            Log.i(TAG, "Refresh rate -> " + best.getRefreshRate() + " Hz");
        } catch (Throwable t) { Log.w(TAG, "refresh/cutout", t); }

        hideSystemBars();
    }

    @SuppressWarnings("deprecation")
    private void hideSystemBars() {
        try {
            Window w = getWindow();
            if (Build.VERSION.SDK_INT >= 30) {
                w.setDecorFitsSystemWindows(false);
                WindowInsetsController c = w.getInsetsController();
                if (c != null) {
                    c.hide(WindowInsets.Type.systemBars());
                    c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                }
            } else {
                w.getDecorView().setSystemUiVisibility(
                    android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | android.view.View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | android.view.View.SYSTEM_UI_FLAG_FULLSCREEN
                    | android.view.View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            }
        } catch (Throwable t) { Log.w(TAG, "immersive", t); }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) hideSystemBars(); // bars come back after a swipe / dialog
    }

    // ------------------------------------------------- class loader + assets

    /** NativeActivity does ((BaseDexClassLoader) getClassLoader()).findLibrary("minecraftpe"). */
    @Override
    public ClassLoader getClassLoader() {
        return com.mojang.minecraftpe.MainActivity.class.getClassLoader();
    }

    @Override
    public Resources getResources() {
        return mcResources != null ? mcResources : super.getResources();
    }

    /** The game's own assets are read natively through this AssetManager. */
    @Override
    public AssetManager getAssets() {
        return mcResources != null ? mcResources.getAssets() : super.getAssets();
    }
}
