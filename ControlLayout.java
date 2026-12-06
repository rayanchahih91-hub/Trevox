package com.terravox.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Button placement. x is a fraction of screen width, y of screen height, and size a
 * fraction of screen height, so one layout fits phones and tablets.
 */
public final class ControlLayout {
    public enum Id { JOYSTICK, SPRINT, SNEAK, JUMP, INTERACT, ATTACK, BREAK, PLACE, INVENTORY, PAUSE, CHAT, PROFILE }

    public static final class Button {
        public final Id id;
        public final String key, en, ar;
        public float x, y, size;
        private final float dx, dy, ds;

        Button(Id id, float x, float y, float size, String en, String ar) {
            this.id = id;
            this.key = id.name().toLowerCase(java.util.Locale.ROOT);
            this.x = dx = x;
            this.y = dy = y;
            this.size = ds = size;
            this.en = en;
            this.ar = ar;
        }

        public float radius(float h) { return size * h / 2; }

        /** Centre in pixels, kept fully on screen. */
        public float cx(float w, float h) { return Settings.clamp(x * w, radius(h), w - radius(h)); }

        public float cy(float h) { return Settings.clamp(y * h, radius(h), h - radius(h)); }
    }

    public final List<Button> buttons = new ArrayList<>();

    public ControlLayout() {
        add(Id.JOYSTICK, 0.12f, 0.67f, 0.35f, "Move", "عصا الحركة");
        add(Id.SPRINT, 0.06f, 0.39f, 0.13f, "Sprint", "الركض");
        add(Id.SNEAK, 0.05f, 0.92f, 0.13f, "Sneak", "الاختباء");
        add(Id.JUMP, 0.93f, 0.44f, 0.14f, "Jump", "القفز");
        add(Id.INTERACT, 0.82f, 0.44f, 0.13f, "Use", "استخدام");
        add(Id.ATTACK, 0.82f, 0.64f, 0.16f, "Attack", "الهجوم");
        add(Id.BREAK, 0.93f, 0.64f, 0.16f, "Break", "تكسير");
        add(Id.PLACE, 0.92f, 0.86f, 0.15f, "Place", "وضع");
        add(Id.INVENTORY, 0.80f, 0.92f, 0.12f, "Bag", "المخزون");
        add(Id.PAUSE, 0.58f, 0.08f, 0.11f, "Pause", "إيقاف");
        add(Id.CHAT, 0.50f, 0.08f, 0.11f, "Chat", "الدردشة");
        add(Id.PROFILE, 0.42f, 0.08f, 0.11f, "Profile", "الملف");
    }

    private void add(Id id, float x, float y, float size, String en, String ar) {
        buttons.add(new Button(id, x, y, size, en, ar));
    }

    public Button get(Id id) {
        for (Button b : buttons) if (b.id == id) return b;
        throw new IllegalArgumentException(id.name());
    }

    public void reset() {
        for (Button b : buttons) {
            b.x = b.dx;
            b.y = b.dy;
            b.size = b.ds;
        }
    }

    /** The button under a point, or null. The nearest centre wins where touch areas overlap. */
    public Button hit(float px, float py, float w, float h) {
        Button best = null;
        double bestScore = 1.0;
        for (Button b : buttons) {
            double score = Math.hypot(px - b.cx(w, h), py - b.cy(h)) / b.radius(h);
            if (score <= bestScore) {
                best = b;
                bestScore = score;
            }
        }
        return best;
    }

    public static float slotSize(float w, float h) { return Math.min(h * 0.1f, w * 0.46f / 9); }

    /** Hotbar rectangle as {left, top, slot size}. */
    public static float[] hotbar(float w, float h) {
        float s = slotSize(w, h);
        return new float[] {w / 2 - s * 4.5f, h - s - h * 0.02f, s};
    }
}
