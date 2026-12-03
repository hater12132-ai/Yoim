package com.yoim.launcher;

import android.content.Context;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Display;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Toast;

/**
 * Real Activity whose superclass is Minecraft's MainActivity (resolved via
 * injected ClassLoader). Loads natives the PE-Launcher way before super.onCreate.
 */
public class MinecraftActivity extends com.mojang.minecraftpe.MainActivity {
    private static final String TAG = "YoimMC";
    private static final String MC_PACKAGE = "com.mojang.minecraftpe";

    private Resources mcResources;
    private GamePackageManager gameManager;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(newBase);
        try {
            Context mc = newBase.createPackageContext(MC_PACKAGE, Context.CONTEXT_IGNORE_SECURITY);
            mcResources = mc.getResources();
        } catch (Exception e) {
            Log.e(TAG, "Could not get Minecraft resources", e);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        try {
            gameManager = GamePackageManager.get(this);
            Log.i(TAG, "Loading natives from " + gameManager.getNativeLibDir());
            gameManager.loadAllLibraries();
            Log.i(TAG, "All safe natives loaded");
        } catch (Throwable t) {
            Log.e(TAG, "Native load failed", t);
            Toast.makeText(this, "Native load failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
            finish();
            return;
        }

        applyQol();
        try {
            super.onCreate(savedInstanceState);
        } catch (Throwable t) {
            Log.e(TAG, "super.onCreate failed", t);
            Toast.makeText(this, "Game start failed: " + t.getMessage(), Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @SuppressWarnings("deprecation")
    private void applyQol() {
        final Window w = getWindow();
        try {
            w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } catch (Throwable t) { Log.w(TAG, "keep-screen-on", t); }

        try {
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
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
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
                    c.setSystemBarsBehavior(
                            WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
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
        if (hasFocus) hideSystemBars();
    }

    @Override
    public ClassLoader getClassLoader() {
        ClassLoader cl = YoimApplication.Companion.getMinecraftClassLoader();
        return cl != null ? cl : super.getClassLoader();
    }

    @Override
    public Resources getResources() {
        return mcResources != null ? mcResources : super.getResources();
    }

    @Override
    public AssetManager getAssets() {
        if (gameManager != null) return gameManager.getAssets();
        return mcResources != null ? mcResources.getAssets() : super.getAssets();
    }
}
