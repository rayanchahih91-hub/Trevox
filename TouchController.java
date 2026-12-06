package com.terravox.core;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Turns raw multitouch pointer events into game input. Every finger is tracked on its
 * own, and a finger holding an action button can still drag to turn the camera.
 */
public final class TouchController {
    public enum Action { ATTACK, PLACE, INTERACT, INVENTORY, PAUSE, CHAT, PROFILE }

    private static final class Pointer {
        ControlLayout.Id button;
        boolean camera, hotbar;
        float x, y;
    }

    private final Settings settings;
    private final Map<Integer, Pointer> pointers = new HashMap<>();
    private final ArrayDeque<Action> actions = new ArrayDeque<>();
    private float width = 1, height = 1;
    private float stickX, stickY;      // -1..1, y positive = forward
    private float lookX, lookY;        // pending camera pixels
    private float attackRepeat, placeRepeat;
    private boolean sprint, sneak;
    public int tappedSlot = -1;

    public TouchController(Settings s) { settings = s; }

    public void resize(float w, float h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
    }

    private boolean held(ControlLayout.Id id) {
        for (Pointer p : pointers.values()) if (p.button == id) return true;
        return false;
    }

    /** True while the control should be drawn as active. */
    public boolean active(ControlLayout.Id id) {
        if (id == ControlLayout.Id.SPRINT) return sprint;
        if (id == ControlLayout.Id.SNEAK) return sneak;
        return held(id);
    }

    public float stickX() { return stickX; }

    public float stickY() { return stickY; }

    public void down(int id, float x, float y) {
        Pointer p = new Pointer();
        p.x = x;
        p.y = y;
        float[] bar = ControlLayout.hotbar(width, height);
        ControlLayout.Button b = settings.layout.hit(x, y, width, height);
        if (x >= bar[0] && x < bar[0] + bar[2] * 9 && y >= bar[1]) {
            p.hotbar = true;
            tappedSlot = (int) ((x - bar[0]) / bar[2]);
        } else if (b != null) {
            // A second finger on an already held control is ignored.
            if (held(b.id)) {
                pointers.put(id, p);
                return;
            }
            p.button = b.id;
            switch (b.id) {
                case JOYSTICK: stick(x, y); break;
                case SPRINT: sprint = !sprint; if (sprint) sneak = false; break;
                case SNEAK: sneak = !sneak; if (sneak) sprint = false; break;
                case ATTACK: actions.add(Action.ATTACK); attackRepeat = 0.4f; p.camera = true; break;
                case PLACE: actions.add(Action.PLACE); placeRepeat = 0.3f; p.camera = true; break;
                case INTERACT: actions.add(Action.INTERACT); p.camera = true; break;
                case JUMP: case BREAK: p.camera = true; break;
                default: break; // menu buttons fire on release
            }
        } else if (x >= width * 0.4f) {
            p.camera = true;
        }
        pointers.put(id, p);
    }

    public void move(int id, float x, float y) {
        Pointer p = pointers.get(id);
        if (p == null) return;
        if (p.button == ControlLayout.Id.JOYSTICK) stick(x, y);
        if (p.camera) {
            lookX += x - p.x;
            lookY += y - p.y;
        }
        p.x = x;
        p.y = y;
    }

    public void up(int id, float x, float y) {
        Pointer p = pointers.remove(id);
        if (p == null || p.button == null) return;
        if (p.button == ControlLayout.Id.JOYSTICK) {
            stickX = stickY = 0;
            sprint = false;
            return;
        }
        ControlLayout.Button b = settings.layout.hit(x, y, width, height);
        if (b == null || b.id != p.button) return;
        switch (p.button) {
            case INVENTORY: actions.add(Action.INVENTORY); break;
            case PAUSE: actions.add(Action.PAUSE); break;
            case CHAT: actions.add(Action.CHAT); break;
            case PROFILE: actions.add(Action.PROFILE); break;
            default: break;
        }
    }

    /** Android ACTION_CANCEL, or leaving the game screen: forget every finger. */
    public void releaseAll() {
        pointers.clear();
        actions.clear();
        stickX = stickY = lookX = lookY = 0;
        sprint = sneak = false;
        tappedSlot = -1;
    }

    private void stick(float x, float y) {
        ControlLayout.Button b = settings.layout.get(ControlLayout.Id.JOYSTICK);
        float r = b.radius(height) * 0.75f;
        float dx = (x - b.cx(width, height)) / r, dy = (b.cy(height) - y) / r;
        float len = (float) Math.hypot(dx, dy);
        if (len < 0.15f) {
            dx = dy = 0;
        } else if (len > 1) {
            dx /= len;
            dy /= len;
        }
        stickX = dx;
        stickY = dy;
    }

    /** Fills the continuous input for one frame and queues auto-repeat actions. */
    public void fill(Game.Input in, float dt) {
        in.forward = stickY;
        in.strafe = stickX;
        in.jump = held(ControlLayout.Id.JUMP);
        in.sneak = sneak;
        in.sprint = sprint;
        in.breaking = held(ControlLayout.Id.BREAK);
        if (held(ControlLayout.Id.ATTACK) && (attackRepeat -= dt) <= 0) {
            attackRepeat = 0.4f;
            actions.add(Action.ATTACK);
        }
        if (held(ControlLayout.Id.PLACE) && (placeRepeat -= dt) <= 0) {
            placeRepeat = 0.3f;
            actions.add(Action.PLACE);
        }
    }

    /** Smoothed camera rotation {yaw, pitch} in radians for this frame. */
    public float[] takeLook(float dt) {
        float share = (float) (1 - Math.exp(-dt * 30));
        float x = lookX * share, y = lookY * share;
        lookX -= x;
        lookY -= y;
        // A swipe across the whole screen height turns about 230 degrees at sensitivity 1.
        float k = 4f / height * settings.sensitivity;
        return new float[] {x * k, -y * k};
    }

    public Action poll() { return actions.poll(); }
}
