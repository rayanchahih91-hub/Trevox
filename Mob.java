package com.terravox.core;

import java.util.Random;

/** Animals, villagers and monsters with a small state machine. */
public final class Mob extends Entity {
    public enum Type { PIG, SHEEP, COW, VILLAGER, ZOMBIE, SPIDER, STALKER, TITAN }

    public enum State { IDLE, WANDER, CHASE, FLEE, HOME }

    public final Type type;
    public final int id;
    public State state = State.IDLE;
    private float timer, attackCooldown;
    private double targetX, targetZ;

    public Mob(Type type, int id, double x, double y, double z) {
        this.type = type;
        this.id = id;
        this.x = x;
        this.y = y;
        this.z = z;
        switch (type) {
            case PIG: case SHEEP: width = 0.8f; height = 0.9f; maxHealth = 10; break;
            case COW: width = 0.9f; height = 1.3f; maxHealth = 12; break;
            case SPIDER: width = 0.9f; height = 0.7f; maxHealth = 14; break;
            case STALKER: width = 0.5f; height = 2.4f; maxHealth = 28; break;
            case TITAN: width = 1.6f; height = 3.6f; maxHealth = 200; break;
            default: break;
        }
        health = maxHealth;
    }

    public boolean hostile() { return type.ordinal() >= Type.ZOMBIE.ordinal(); }

    float attackDamage() {
        switch (type) {
            case TITAN: return 8;
            case STALKER: return 5;
            case SPIDER: return 2;
            default: return 3;
        }
    }

    private double walkSpeed() {
        switch (type) {
            case SPIDER: return 3.6;
            case STALKER: return 3.8;
            case TITAN: return 2.4;
            case ZOMBIE: return 2.7;
            default: return 1.6;
        }
    }

    /** True if no opaque block lies between the two entities' eyes. */
    static boolean sees(World w, Entity a, Entity b) {
        double ax = a.x, ay = a.y + a.height * 0.85, az = a.z;
        double dx = b.x - ax, dy = b.y + b.height * 0.85 - ay, dz = b.z - az;
        int n = 1 + (int) (Math.sqrt(dx * dx + dy * dy + dz * dz) * 3);
        for (int i = 1; i < n; i++) {
            double t = (double) i / n;
            if (Blocks.opaque(w.get(floor(ax + dx * t), floor(ay + dy * t), floor(az + dz * t)))) return false;
        }
        return true;
    }

    void think(Game g, Entity prey, double dt, Random r) {
        World w = g.world;
        timer -= (float) (dt);
        attackCooldown -= (float) (dt);
        double speed = walkSpeed();
        if (hostile()) {
            double d = prey == null ? 1e9 : distance(prey);
            if (d < (type == Type.TITAN ? 40 : 18) && (state == State.CHASE || sees(w, this, prey))) {
                state = State.CHASE;
                targetX = prey.x;
                targetZ = prey.z;
                double reach = width / 2 + 1.1;
                if (Math.hypot(prey.x - x, prey.z - z) < reach && Math.abs(prey.y - y) < height
                        && attackCooldown <= 0) {
                    attackCooldown = 1.1f;
                    g.mobHits(this, prey);
                }
            } else if (state == State.CHASE) {
                state = State.IDLE;
            }
        } else if (type == Type.VILLAGER) {
            Mob threat = g.nearestHostile(this, 10);
            int[] home = g.village;
            if (threat != null) {
                state = State.FLEE;
                targetX = x * 2 - threat.x;
                targetZ = z * 2 - threat.z;
                speed = 3.2;
            } else if (g.isNight()) {
                state = State.HOME;
                targetX = home[0];
                targetZ = home[1];
            } else if (state == State.HOME || state == State.FLEE) {
                state = State.IDLE;
            }
        } else if (state == State.FLEE && timer <= 0) {
            state = State.IDLE;
        }

        if ((state == State.IDLE || state == State.WANDER) && timer <= 0) {
            timer = 2 + r.nextFloat() * 4;
            if (r.nextBoolean()) {
                state = State.WANDER;
                targetX = x + r.nextInt(13) - 6;
                targetZ = z + r.nextInt(13) - 6;
            } else {
                state = State.IDLE;
            }
        }

        double dx = targetX - x, dz = targetZ - z, len = Math.hypot(dx, dz);
        boolean moving = state != State.IDLE && len > 0.6;
        if (state == State.FLEE) speed = Math.max(speed, 3.2);
        if (hurtTime <= 0) {
            vx = moving ? dx / len * speed : 0;
            vz = moving ? dz / len * speed : 0;
        }
        if (moving) {
            yaw = (float) Math.atan2(dx, -dz);
            // Avoid walking into water or off a cliff when not chasing.
            int ax = floor(x + dx / len), az = floor(z + dz / len);
            if (state == State.WANDER && (w.surface(ax, az) < y - 3 || w.get(ax, floor(y - 0.5), az) == Blocks.WATER)) {
                vx = vz = 0;
                state = State.IDLE;
            }
        }
        // Steer around walls too tall to jump.
        boolean blockedHigh = hitWall && collides(w, x + vx * 0.3, y + 1.1, z + vz * 0.3);
        if (blockedHigh && type != Type.SPIDER) {
            double side = (id & 1) == 0 ? 1 : -1, ox = vx;
            vx = -vz * side;
            vz = ox * side;
        }
        physics(w, dt, (moving && hitWall) || inWater, false);
        if (type == Type.SPIDER && hitWall && state == State.CHASE) vy = 3.5; // climbs walls
    }

    void hurt(float damage, Entity from) {
        health -= damage;
        hurtTime = 0.35f;
        double dx = x - from.x, dz = z - from.z, len = Math.max(0.1, Math.hypot(dx, dz));
        double knock = type == Type.TITAN ? 1.5 : 6;
        vx = dx / len * knock;
        vz = dz / len * knock;
        vy = type == Type.TITAN ? 1 : 4;
        if (hostile()) {
            state = State.CHASE;
        } else {
            state = State.FLEE;
            timer = 4;
            targetX = x + dx / len * 12;
            targetZ = z + dz / len * 12;
        }
    }
}
