package com.terravox.core;

/** Axis-aligned box physics shared by the player and mobs. Position is at the feet. */
public class Entity {
    public double x, y, z, vx, vy, vz;
    public float yaw, width = 0.6f, height = 1.8f;
    public float health = 20, maxHealth = 20;
    public boolean onGround, inWater, hitWall;
    public float fallDistance, hurtTime, walkPhase;

    public boolean dead() { return health <= 0; }

    public boolean collides(World w, double px, double py, double pz) {
        double r = width / 2;
        for (int bx = floor(px - r); bx <= floor(px + r); bx++)
            for (int by = floor(py); by <= floor(py + height - 0.001); by++)
                for (int bz = floor(pz - r); bz <= floor(pz + r); bz++)
                    if (Blocks.solid(w.get(bx, by, bz))) return true;
        return false;
    }

    public static int floor(double v) { return (int) Math.floor(v); }

    /** Applies gravity and moves with collision. Returns the fall distance on landing, else 0. */
    public float physics(World w, double dt, boolean jump, boolean edgeGuard) {
        inWater = w.get(floor(x), floor(y + 0.4), floor(z)) == Blocks.WATER;
        if (inWater) {
            vy = jump ? 3.0 : Math.max(-2.5, vy - 8 * dt);
            fallDistance = 0;
        } else {
            if (jump && onGround) vy = 8.4;
            vy = Math.max(-50, vy - 25 * dt);
        }
        double speed = inWater ? 0.6 : 1;
        hitWall = false;
        boolean wasGround = onGround;
        double dx = vx * speed * dt, dz = vz * speed * dt, dy = vy * dt;
        int steps = 1 + (int) (Math.max(Math.abs(dx), Math.max(Math.abs(dy), Math.abs(dz))) / 0.2);
        onGround = false;
        float landed = 0;
        for (int i = 0; i < steps; i++) {
            double sx = dx / steps, sy = dy / steps, sz = dz / steps;
            // Sneaking never walks off a ledge.
            if (sx != 0 && !collides(w, x + sx, y, z)) {
                if (!(edgeGuard && wasGround && !collides(w, x + sx, y - 0.6, z))) x += sx;
            } else if (sx != 0) hitWall = true;
            if (sz != 0 && !collides(w, x, y, z + sz)) {
                if (!(edgeGuard && wasGround && !collides(w, x, y - 0.6, z + sz))) z += sz;
            } else if (sz != 0) hitWall = true;
            if (sy != 0 && !collides(w, x, y + sy, z)) {
                y += sy;
                if (sy < 0 && !inWater) fallDistance -= (float) (sy);
            } else if (sy != 0) {
                if (sy < 0) {
                    y = Math.floor(y + sy) + 1;
                    onGround = true;
                    landed = fallDistance;
                    fallDistance = 0;
                }
                vy = 0;
                dy = 0;
            }
        }
        walkPhase += (float) (Math.hypot(vx, vz) * dt * 2.2);
        if (hurtTime > 0) hurtTime -= (float) (dt);
        return landed;
    }

    public double distance(Entity o) {
        double a = x - o.x, b = y - o.y, c = z - o.z;
        return Math.sqrt(a * a + b * b + c * c);
    }
}
