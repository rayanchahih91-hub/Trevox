package com.terravox.core;

import java.util.Random;

/** Synthesised sound effects as 16-bit mono PCM, so no audio assets are needed. */
public final class Sounds {
    private Sounds() {}

    public static final int RATE = 22050;
    public static final String[] NAMES = {"step", "dig", "break", "place", "hit", "swing", "hurt",
        "eat", "door", "craft", "trade", "boss", "click"};

    public static short[] make(String name) {
        switch (name) {
            case "step": return tone(0.07, 90, 60, 0.9, 0.25);
            case "dig": return tone(0.09, 160, 100, 0.8, 0.4);
            case "break": return tone(0.2, 220, 60, 0.85, 0.7);
            case "place": return tone(0.1, 200, 120, 0.4, 0.6);
            case "hit": return tone(0.12, 300, 90, 0.6, 0.8);
            case "swing": return tone(0.12, 500, 250, 0.95, 0.2);
            case "hurt": return tone(0.25, 320, 140, 0.1, 0.8);
            case "eat": return tone(0.3, 140, 180, 0.7, 0.5);
            case "door": return tone(0.18, 130, 90, 0.35, 0.6);
            case "craft": return tone(0.2, 520, 780, 0, 0.45);
            case "trade": return tone(0.3, 440, 660, 0, 0.4);
            case "boss": return tone(1.2, 90, 40, 0.3, 0.9);
            default: return tone(0.05, 700, 700, 0, 0.3);
        }
    }

    private static short[] tone(double seconds, double from, double to, double noise, double volume) {
        short[] out = new short[(int) (seconds * RATE)];
        Random r = new Random(out.length + (long) from);
        double phase = 0, smooth = 0;
        for (int i = 0; i < out.length; i++) {
            double t = (double) i / out.length;
            phase += 2 * Math.PI * (from + (to - from) * t) / RATE;
            smooth = smooth * 0.6 + (r.nextDouble() * 2 - 1) * 0.4;
            double envelope = Math.min(1, i / 80.0) * (1 - t) * (1 - t);
            out[i] = (short) ((Math.sin(phase) * (1 - noise) + smooth * noise) * envelope * volume * 30000);
        }
        return out;
    }
}
