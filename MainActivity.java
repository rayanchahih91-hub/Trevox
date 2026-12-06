package com.terravox.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;

import com.terravox.core.App;
import com.terravox.core.Platform;

import java.io.File;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.Collections;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

/**
 * Hosts a GL surface for the world with a transparent view on top for HUD, menus and touch.
 * The UI and GL threads both use the App, always while holding its monitor.
 */
public class MainActivity extends Activity implements Platform {
    private App app;
    private GLSurfaceView surface;
    private SoundPlayer sounds;
    private final ConcurrentLinkedQueue<Runnable> gameQueue = new ConcurrentLinkedQueue<>();

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        sounds = new SoundPlayer();
        app = new App(this, prefs().getString("settings", ""));

        surface = new GLSurfaceView(this);
        surface.setEGLContextClientVersion(2);
        surface.setPreserveEGLContextOnPause(true);
        surface.setRenderer(new GameRenderer(app, gameQueue));

        FrameLayout root = new FrameLayout(this);
        root.addView(surface);
        root.addView(new OverlayView(this, app));
        setContentView(root);
    }

    private SharedPreferences prefs() { return getSharedPreferences("terravox", Context.MODE_PRIVATE); }

    @SuppressWarnings("deprecation")
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    @Override
    public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) immersive();
        else synchronized (app) { app.pointerCancel(); }
    }

    @Override
    protected void onResume() {
        super.onResume();
        surface.onResume();
    }

    @Override
    protected void onPause() {
        surface.onPause();
        synchronized (app) { app.suspend(); }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        synchronized (app) { app.shutdown(); }
        sounds.release();
        super.onDestroy();
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        synchronized (app) { app.back(); }
    }

    // ------------------------------------------------------------ Platform

    @Override
    public File saveDir() { return getFilesDir(); }

    @Override
    public void saveSettings(String text) { prefs().edit().putString("settings", text).apply(); }

    @Override
    public void sound(String name, float volume) { sounds.play(name, volume); }

    @Override
    public void askText(String title, String initial, Consumer<String> done) {
        runOnUiThread(() -> {
            if (isFinishing()) return;
            EditText field = new EditText(this);
            field.setSingleLine(true);
            field.setText(initial);
            new AlertDialog.Builder(this)
                    .setTitle(title)
                    .setView(field)
                    .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                        String text = field.getText().toString();
                        post(() -> done.accept(text));
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .setOnDismissListener(dialog -> immersive())
                    .show();
        });
    }

    @Override
    public void background(Runnable work) { new Thread(work, "background").start(); }

    @Override
    public void post(Runnable work) { gameQueue.add(work); }

    @Override
    public String localAddress() {
        try {
            String fallback = "?";
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress a : Collections.list(nic.getInetAddresses())) {
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) {
                        if (nic.getName().startsWith("wlan") || nic.getName().startsWith("ap")) return a.getHostAddress();
                        fallback = a.getHostAddress();
                    }
                }
            }
            return fallback;
        } catch (SocketException e) {
            return "?";
        }
    }

    @Override
    public void exit() { runOnUiThread(this::finish); }
}
