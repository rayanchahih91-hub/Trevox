package com.terravox.core;

import java.io.*;
import java.util.Properties;

/** User preferences, including the editable touch layout. Stored as properties text. */
public final class Settings {
    public int renderDistance = 3;      // chunks
    public float sensitivity = 1f;
    public float volume = 0.8f;
    public float opacity = 0.55f;
    public boolean arabic = false;
    public boolean labels = true;
    public String playerName = "Player";
    public String lastWorld = "";
    public String lastAddress = "192.168.1.2";
    public final ControlLayout layout = new ControlLayout();

    public String serialize() {
        Properties p = new Properties();
        p.setProperty("renderDistance", "" + renderDistance);
        p.setProperty("sensitivity", "" + sensitivity);
        p.setProperty("volume", "" + volume);
        p.setProperty("opacity", "" + opacity);
        p.setProperty("arabic", "" + arabic);
        p.setProperty("labels", "" + labels);
        p.setProperty("playerName", playerName);
        p.setProperty("lastWorld", lastWorld);
        p.setProperty("lastAddress", lastAddress);
        for (ControlLayout.Button b : layout.buttons) p.setProperty("button." + b.key, b.x + "," + b.y + "," + b.size);
        StringWriter out = new StringWriter();
        try {
            p.store(out, null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toString();
    }

    /** Tolerates missing or damaged values by keeping the defaults. */
    public static Settings parse(String text) {
        Settings s = new Settings();
        Properties p = new Properties();
        try {
            if (text != null) p.load(new StringReader(text));
        } catch (IOException | IllegalArgumentException e) {
            return s;
        }
        s.renderDistance = (int) clamp(number(p, "renderDistance", s.renderDistance), 2, 6);
        s.sensitivity = clamp(number(p, "sensitivity", s.sensitivity), 0.2f, 3);
        s.volume = clamp(number(p, "volume", s.volume), 0, 1);
        s.opacity = clamp(number(p, "opacity", s.opacity), 0.2f, 1);
        s.arabic = Boolean.parseBoolean(p.getProperty("arabic", "false"));
        s.labels = Boolean.parseBoolean(p.getProperty("labels", "true"));
        s.playerName = p.getProperty("playerName", s.playerName);
        s.lastWorld = p.getProperty("lastWorld", "");
        s.lastAddress = p.getProperty("lastAddress", s.lastAddress);
        for (ControlLayout.Button b : s.layout.buttons) {
            String[] v = p.getProperty("button." + b.key, "").split(",");
            if (v.length != 3) continue;
            try {
                float x = Float.parseFloat(v[0]), y = Float.parseFloat(v[1]), size = Float.parseFloat(v[2]);
                b.x = clamp(x, 0, 1);
                b.y = clamp(y, 0, 1);
                b.size = clamp(size, 0.07f, 0.5f);
            } catch (NumberFormatException ignored) {
                // keep default
            }
        }
        return s;
    }

    private static float number(Properties p, String key, float fallback) {
        try {
            float v = Float.parseFloat(p.getProperty(key, "" + fallback));
            return Float.isNaN(v) ? fallback : v;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
