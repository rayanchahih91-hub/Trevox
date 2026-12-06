package com.terravox.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Rules of a running world. No platform code: it receives {@link Input} and emits events. */
public final class Game {
    /** What the controls are asking for during this frame. */
    public static final class Input {
        public float forward, strafe; // -1..1
        public boolean jump, sneak, sprint, breaking;
    }

    /** Sounds and messages for the platform layer, plus network hooks. */
    public interface Listener {
        void sound(String name);
        void message(String en, String ar);
        default void blockChanged(int index, int block) {}
    }

    public static final double DAY_LENGTH = 600;
    public static final float REACH = 5f;

    public final World world;
    public final Entity player = new Entity();
    public final Inventory inv = new Inventory();
    public final List<Mob> mobs = new ArrayList<>();
    public final int[] village;
    public final boolean creative;
    public Listener listener;
    public double time = 60; // seconds since sunrise of day one
    public float pitch, hunger = 20, air = 10;
    public int xp;
    public float breakProgress;
    public int[] target; // {x,y,z, placeX,placeY,placeZ}
    public double spawnX, spawnY, spawnZ;
    public boolean sneaking, sprinting;
    public boolean remoteMobs; // true on a multiplayer client: the host simulates mobs
    public float swing;
    /** Set when another player is connected, so the host's monsters can pick them as prey. */
    public final List<Peer> peers = new ArrayList<>();

    public static final class Peer extends Entity {
        public int id;
        public String name = "?";
    }

    public interface RemoteHooks {
        void hitMob(int mobId, float damage);
        void hurtPeer(int peerId, float damage);
    }

    public RemoteHooks hooks;

    private final Random random;
    private float attackCooldown, spawnTimer, regenTimer, starveTimer, stepTimer;
    private int nextMobId = 1;
    private int breakingIndex = -1;

    public Game(long seed, boolean creative) {
        this.world = new World(seed);
        this.creative = creative;
        this.random = new Random(seed);
        this.village = new Generator(seed).villageCentre();
        findSpawn();
        respawn();
        for (int i = 0; i < 3; i++) spawn(Mob.Type.VILLAGER, village[0] + i * 2 - 2, village[1] - 5);
        for (int i = 0; i < 60 && mobs.size() < 18; i++) {
            int x = 4 + random.nextInt(World.SX - 8), z = 4 + random.nextInt(World.SZ - 8);
            if (world.get(x, world.surface(x, z) - 1, z) == Blocks.GRASS) {
                spawn(Mob.Type.values()[random.nextInt(3)], x, z);
            }
        }
        if (creative) {
            int[] kit = {Blocks.GRASS, Blocks.STONE, Blocks.PLANKS, Blocks.BRICK, Blocks.GLASS,
                Blocks.TORCH, Blocks.DOOR, Blocks.LOG, Blocks.ALTAR, Blocks.TABLE, Blocks.FURNACE,
                Blocks.BED, Blocks.SAND, Items.TOOL_BASE + 33};
            for (int k : kit) inv.add(k, Items.get(k).maxStack);
        } else {
            inv.add(Items.APPLE, 3);
        }
    }

    private void findSpawn() {
        int cx = World.SX / 2, cz = World.SZ / 2;
        for (int r = 0; r < World.SX / 2 - 4; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    int x = cx + dx, z = cz + dz, y = world.surface(x, z);
                    int below = world.get(x, y - 1, z);
                    if (y > World.SEA && (below == Blocks.GRASS || below == Blocks.SAND || below == Blocks.SNOW)
                            && world.get(x, y + 1, z) == Blocks.AIR) {
                        spawnX = x + 0.5;
                        spawnY = y;
                        spawnZ = z + 0.5;
                        return;
                    }
                }
            }
        }
        spawnX = cx + 0.5;
        spawnZ = cz + 0.5;
        spawnY = world.surface(cx, cz);
    }

    public Mob spawn(Mob.Type type, int x, int z) {
        Mob m = new Mob(type, nextMobId++, x + 0.5, world.surface(x, z), z + 0.5);
        mobs.add(m);
        return m;
    }

    public void respawn() {
        player.x = spawnX;
        player.y = spawnY;
        player.z = spawnZ;
        // The bed or terrain may have been built over since.
        while (player.y < World.SY && player.collides(world, player.x, player.y, player.z)) player.y++;
        player.vx = player.vy = player.vz = 0;
        player.fallDistance = 0;
        player.health = 20;
        hunger = 20;
        air = 10;
    }

    public boolean isNight() { return (time % DAY_LENGTH) / DAY_LENGTH > 0.55; }

    /** Daylight multiplier 0.2..1 with short dawn and dusk. */
    public float daylight() {
        double t = (time % DAY_LENGTH) / DAY_LENGTH;
        double v = t < 0.05 ? t / 0.05 : t < 0.5 ? 1 : t < 0.6 ? 1 - (t - 0.5) / 0.1 : 0;
        return (float) (0.22 + 0.78 * v);
    }

    public double eyeY() { return player.y + (sneaking ? 1.35 : 1.62); }

    private void sound(String s) { if (listener != null) listener.sound(s); }

    private void say(String en, String ar) { if (listener != null) listener.message(en, ar); }

    public void look(float dYaw, float dPitch) {
        player.yaw = (float) ((player.yaw + dYaw) % (Math.PI * 2));
        pitch = Math.max(-1.55f, Math.min(1.55f, pitch + dPitch));
    }

    public double[] lookDir() {
        double c = Math.cos(pitch);
        return new double[] {Math.sin(player.yaw) * c, Math.sin(pitch), -Math.cos(player.yaw) * c};
    }

    public void tick(double dt, Input in) {
        dt = Math.min(dt, 0.1);
        time += dt;
        if (swing > 0) swing -= (float) (dt * 4);
        if (attackCooldown > 0) attackCooldown -= (float) (dt);
        if (!player.dead()) movePlayer(dt, in);
        updateTarget();
        updateBreaking(dt, in.breaking && !player.dead());
        if (!creative && !player.dead()) survive(dt);
        if (!remoteMobs) updateMobs(dt);
    }

    private void movePlayer(double dt, Input in) {
        sneaking = in.sneak;
        sprinting = in.sprint && !in.sneak && in.forward > 0.2f && (creative || hunger > 6);
        double speed = sneaking ? 1.5 : sprinting ? 6.4 : 4.3;
        double len = Math.max(1, Math.hypot(in.forward, in.strafe));
        double f = in.forward / len, s = in.strafe / len;
        double sin = Math.sin(player.yaw), cos = Math.cos(player.yaw);
        player.vx = (sin * f + cos * s) * speed;
        player.vz = (-cos * f + sin * s) * speed;
        float fell = player.physics(world, dt, in.jump, sneaking);
        if (fell > 3.5f && !creative) damage((float) Math.floor(fell - 3), false);
        double moved = Math.hypot(player.vx, player.vz);
        if (moved > 0.5 && player.onGround) {
            stepTimer -= (float) (dt * moved);
            if (stepTimer <= 0) {
                stepTimer = 2.2f;
                sound("step");
            }
        }
        if (sprinting && !creative) hunger = Math.max(0, hunger - (float) dt * 0.08f);
    }

    private void survive(double dt) {
        hunger = Math.max(0, hunger - (float) dt * 0.015f);
        if (world.get(Entity.floor(player.x), Entity.floor(eyeY()), Entity.floor(player.z)) == Blocks.WATER) {
            air -= (float) (dt);
            if (air <= 0) {
                air = 1;
                damage(2, false);
            }
        } else {
            air = 10;
        }
        if (touching(Blocks.CACTUS)) damage(1, false);
        regenTimer += (float) (dt);
        if (regenTimer > 4) {
            regenTimer = 0;
            if (hunger >= 16 && player.health < player.maxHealth) {
                player.health = Math.min(player.maxHealth, player.health + 1);
                hunger -= 0.5f;
            }
        }
        starveTimer += (float) (dt);
        if (starveTimer > 4) {
            starveTimer = 0;
            if (hunger <= 0 && player.health > 1) damage(1, false);
        }
    }

    private boolean touching(int block) {
        double r = player.width / 2 + 0.05;
        for (int dx = -1; dx <= 1; dx += 2)
            for (int dz = -1; dz <= 1; dz += 2)
                if (world.get(Entity.floor(player.x + dx * r), Entity.floor(player.y + 0.2), Entity.floor(player.z + dz * r)) == block
                        || world.get(Entity.floor(player.x + dx * r), Entity.floor(player.y - 0.05), Entity.floor(player.z + dz * r)) == block)
                    return true;
        return false;
    }

    /** Damages the player; armor reduces attacks but not falls or drowning. */
    public void damage(float amount, boolean armorHelps) {
        if (creative || player.dead() || player.hurtTime > 0) return;
        if (armorHelps) amount *= 1 - Math.min(20, inv.armorPoints()) * 0.04f;
        player.health = Math.max(0, player.health - amount);
        player.hurtTime = 0.5f;
        sound("hurt");
        if (player.dead()) say("You died", "لقد مت");
    }

    void mobHits(Mob m, Entity prey) {
        if (prey == player) damage(m.attackDamage(), true);
        else if (prey instanceof Peer && hooks != null) hooks.hurtPeer(((Peer) prey).id, m.attackDamage());
    }

    Mob nearestHostile(Entity from, double range) {
        Mob best = null;
        for (Mob m : mobs) {
            if (m.hostile() && !m.dead() && from.distance(m) < range) {
                best = m;
                range = from.distance(m);
            }
        }
        return best;
    }

    private void updateMobs(double dt) {
        for (int i = mobs.size() - 1; i >= 0; i--) {
            Mob m = mobs.get(i);
            Entity prey = creative || player.dead() ? null : player;
            for (Peer p : peers) {
                if (!creative && !p.dead() && (prey == null || m.distance(p) < m.distance(prey))) prey = p;
            }
            m.think(this, prey, dt, random);
            boolean burned = m.hostile() && m.type != Mob.Type.TITAN && !isNight()
                    && world.skyLight(Entity.floor(m.x), Entity.floor(m.y + 1), Entity.floor(m.z)) >= 1
                    && m.distance(player) > 24;
            if (m.dead() || m.y < -5 || burned) mobs.remove(i);
        }
        spawnTimer -= (float) (dt);
        if (spawnTimer <= 0) {
            spawnTimer = 4;
            spawnMonster();
        }
    }

    private void spawnMonster() {
        int hostile = 0;
        for (Mob m : mobs) if (m.hostile()) hostile++;
        if (hostile >= 8) return;
        double a = random.nextDouble() * Math.PI * 2, d = 14 + random.nextInt(14);
        int x = Entity.floor(player.x + Math.cos(a) * d), z = Entity.floor(player.z + Math.sin(a) * d);
        if (x < 1 || z < 1 || x >= World.SX - 1 || z >= World.SZ - 1) return;
        // Dark places only: the surface at night, or any cave.
        int y = isNight() ? world.surface(x, z) : 2 + random.nextInt(World.SEA);
        if (!Blocks.solid(world.get(x, y - 1, z)) || world.get(x, y, z) != Blocks.AIR
                || world.get(x, y + 1, z) != Blocks.AIR || world.torchLight(x, y, z) > 0.3f) return;
        if (!isNight() && world.skyLight(x, y, z) >= 1) return;
        Mob.Type[] types = {Mob.Type.ZOMBIE, Mob.Type.ZOMBIE, Mob.Type.SPIDER, Mob.Type.STALKER};
        Mob m = new Mob(types[random.nextInt(types.length)], nextMobId++, x + 0.5, y, z + 0.5);
        if (!m.collides(world, m.x, m.y, m.z)) mobs.add(m);
    }

    private void updateTarget() {
        double[] d = lookDir();
        double ex = player.x, ey = eyeY(), ez = player.z;
        int lx = Entity.floor(ex), ly = Entity.floor(ey), lz = Entity.floor(ez);
        target = null;
        for (double t = 0; t <= REACH; t += 0.02) {
            int x = Entity.floor(ex + d[0] * t), y = Entity.floor(ey + d[1] * t), z = Entity.floor(ez + d[2] * t);
            if (World.inside(x, y, z) && Blocks.targetable(world.get(x, y, z))) {
                target = new int[] {x, y, z, lx, ly, lz};
                return;
            }
            lx = x;
            ly = y;
            lz = z;
        }
    }

    private float breakTime(int block) {
        Items.Item held = Items.get(inv.heldId());
        float time = Blocks.hardness(block);
        if (held != null) {
            boolean right = (held.tool == Items.Tool.PICKAXE && Blocks.isStoneLike(block))
                    || (held.tool == Items.Tool.AXE && Blocks.isWoodLike(block))
                    || (held.tool == Items.Tool.SHOVEL && Blocks.isSoil(block));
            if (right) time /= 1 + held.tier * 2;
        }
        return Math.max(0.1f, time);
    }

    private void updateBreaking(double dt, boolean breaking) {
        if (!breaking || target == null) {
            breakProgress = 0;
            breakingIndex = -1;
            return;
        }
        int x = target[0], y = target[1], z = target[2], block = world.get(x, y, z);
        int index = World.index(x, y, z);
        if (index != breakingIndex) {
            breakingIndex = index;
            breakProgress = 0;
        }
        if (Blocks.hardness(block) < 0) return;
        if (swing <= 0) {
            swing = 1;
            sound("dig");
        }
        breakProgress += (float) (creative ? dt * 5 : dt / breakTime(block));
        if (breakProgress >= 1) {
            breakBlock(x, y, z);
            breakProgress = 0;
            breakingIndex = -1;
        }
    }

    private void change(int x, int y, int z, int block) {
        world.set(x, y, z, block);
        if (listener != null) listener.blockChanged(World.index(x, y, z), block);
    }

    private static boolean isDoor(int b) { return b == Blocks.DOOR || b == Blocks.DOOR_OPEN; }

    void breakBlock(int x, int y, int z) {
        int block = world.get(x, y, z);
        change(x, y, z, Blocks.AIR);
        sound("break");
        if (isDoor(block)) {
            if (isDoor(world.get(x, y + 1, z))) change(x, y + 1, z, Blocks.AIR);
            if (isDoor(world.get(x, y - 1, z))) change(x, y - 1, z, Blocks.AIR);
        }
        // Things resting on the removed block fall off with it.
        int above = world.get(x, y + 1, z);
        if (above == Blocks.TORCH || above == Blocks.FLOWER || above == Blocks.CACTUS) breakBlock(x, y + 1, z);
        if (creative) return;
        int drop = block;
        Items.Item held = Items.get(inv.heldId());
        int pick = held != null && held.tool == Items.Tool.PICKAXE ? held.tier : 0;
        if (block == Blocks.STONE) drop = pick > 0 ? Blocks.COBBLE : 0;
        else if (block == Blocks.COBBLE || block == Blocks.FURNACE || block == Blocks.BRICK) drop = pick > 0 ? block : 0;
        else if (block == Blocks.COAL_ORE) drop = pick > 0 ? Items.COAL : 0;
        else if (block == Blocks.IRON_ORE) drop = pick > 1 ? block : 0;
        else if (block == Blocks.GOLD_ORE) drop = pick > 2 ? block : 0;
        else if (block == Blocks.DIAMOND_ORE) drop = pick > 2 ? Items.DIAMOND : 0;
        else if (block == Blocks.GRASS) drop = Blocks.DIRT;
        else if (block == Blocks.LEAVES) drop = random.nextInt(8) == 0 ? Items.APPLE : 0;
        else if (block == Blocks.GLASS) drop = 0;
        else if (block == Blocks.DOOR_OPEN) drop = Blocks.DOOR;
        if (drop != 0) inv.add(drop, 1);
        if (block >= Blocks.COAL_ORE && block <= Blocks.DIAMOND_ORE && drop != 0) xp += 3;
    }

    /** Attacks the mob under the crosshair, if one is in reach. */
    public boolean attack() {
        if (player.dead() || attackCooldown > 0) return false;
        attackCooldown = 0.35f;
        swing = 1;
        double[] d = lookDir();
        Mob best = null;
        double bestT = 4.0;
        for (Mob m : mobs) {
            for (double t = 0; t < bestT; t += 0.1) {
                double x = player.x + d[0] * t, y = eyeY() + d[1] * t, z = player.z + d[2] * t;
                if (Blocks.opaque(world.get(Entity.floor(x), Entity.floor(y), Entity.floor(z)))) break;
                if (Math.abs(x - m.x) < m.width / 2 + 0.2 && Math.abs(z - m.z) < m.width / 2 + 0.2
                        && y > m.y - 0.1 && y < m.y + m.height + 0.2) {
                    best = m;
                    bestT = t;
                    break;
                }
            }
        }
        if (best == null) {
            sound("swing");
            return false;
        }
        Items.Item held = Items.get(inv.heldId());
        float dmg = held == null ? 1 : held.damage;
        sound("hit");
        if (remoteMobs) {
            if (hooks != null) hooks.hitMob(best.id, dmg);
        } else if (hurtMob(best, dmg, player)) {
            loot(best.type);
        }
        return true;
    }

    /** Returns true when this blow killed the mob. */
    public boolean hurtMob(Mob m, float dmg, Entity from) {
        if (m.dead()) return false;
        m.hurt(dmg, from);
        return m.dead();
    }

    public void loot(Mob.Type type) {
        xp += type == Mob.Type.TITAN ? 200 : 5;
        switch (type) {
            case PIG: case COW: inv.add(Items.MEAT, 2); break;
            case SHEEP: inv.add(Items.WOOL, 2); inv.add(Items.MEAT, 1); break;
            case ZOMBIE: inv.add(Items.BONE, 1); if (random.nextInt(4) == 0) inv.add(Items.IRON, 1); break;
            case SPIDER: inv.add(Items.BONE, 1); break;
            case STALKER: inv.add(Items.BONE, 2); inv.add(Items.GOLD, 1); break;
            case TITAN:
                inv.add(Items.CORE_GEM, 1);
                inv.add(Items.DIAMOND, 8);
                say("The Titan has fallen!", "سقط العملاق!");
                break;
            default: break;
        }
    }

    /** Places the held block against the targeted face, or eats / wears the held item. */
    public boolean place() {
        if (player.dead()) return false;
        int held = inv.heldId();
        Items.Item it = Items.get(held);
        if (it == null) return false;
        if (it.food > 0) return eat();
        if (it.armorSlot >= 0) return inv.equip(inv.selected);
        if (!Items.isBlock(held) || target == null) return false;
        int x = target[3], y = target[4], z = target[5];
        if (world.get(target[0], target[1], target[2]) == Blocks.FLOWER) {
            x = target[0];
            y = target[1];
            z = target[2];
        }
        if (!World.inside(x, y, z) || !Blocks.replaceable(world.get(x, y, z))) return false;
        boolean door = held == Blocks.DOOR;
        if (door && (y + 1 >= World.SY || !Blocks.replaceable(world.get(x, y + 1, z)))) return false;
        if ((held == Blocks.TORCH || held == Blocks.FLOWER || door) && !Blocks.solid(world.get(x, y - 1, z))) return false;
        if (Blocks.solid(held) && (overlaps(player, x, y, z) || (door && overlaps(player, x, y + 1, z)))) return false;
        for (Mob m : mobs) if (Blocks.solid(held) && overlaps(m, x, y, z)) return false;
        change(x, y, z, held);
        if (door) change(x, y + 1, z, held);
        if (!creative) inv.consumeHeld();
        swing = 1;
        sound("place");
        return true;
    }

    private static boolean overlaps(Entity e, int x, int y, int z) {
        double r = e.width / 2;
        return e.x + r > x && e.x - r < x + 1 && e.z + r > z && e.z - r < z + 1
                && e.y + e.height > y && e.y < y + 1;
    }

    public boolean eat() {
        Items.Item it = Items.get(inv.heldId());
        if (it == null || it.food == 0 || hunger >= 20) return false;
        hunger = Math.min(20, hunger + it.food);
        inv.consumeHeld();
        sound("eat");
        return true;
    }

    /** Result of an interaction, telling the UI which screen to open. */
    public enum Use { NOTHING, CRAFTING, DOOR, SLEPT, TRADE, SUMMON, ATE }

    public Use interact() {
        if (player.dead()) return Use.NOTHING;
        // A usable block under the crosshair wins over a villager standing nearby.
        int aimed = target == null ? Blocks.AIR : world.get(target[0], target[1], target[2]);
        boolean usable = isDoor(aimed) || aimed == Blocks.TABLE || aimed == Blocks.FURNACE
                || aimed == Blocks.BED || aimed == Blocks.ALTAR;
        for (Mob m : mobs) {
            if (!usable && m.type == Mob.Type.VILLAGER && m.distance(player) < 2.8) {
                if (inv.total(Items.COAL) >= 3 && inv.hasRoom(Items.BREAD, 1)) {
                    inv.remove(Items.COAL, 3);
                    inv.add(Items.BREAD, 1);
                    say("Traded 3 coal for bread", "تمت مقايضة 3 فحم بخبز");
                    sound("trade");
                    return Use.TRADE;
                }
                say("Villager: bring me 3 coal", "القروي: أحضر لي 3 فحم");
                return Use.TRADE;
            }
        }
        if (target != null) {
            int x = target[0], y = target[1], z = target[2], b = world.get(x, y, z);
            if (isDoor(b)) {
                int next = b == Blocks.DOOR ? Blocks.DOOR_OPEN : Blocks.DOOR;
                // Do not shut a door on yourself.
                if (next == Blocks.DOOR && (overlaps(player, x, y, z)
                        || overlaps(player, x, y + 1, z) || overlaps(player, x, y - 1, z))) return Use.NOTHING;
                change(x, y, z, next);
                if (isDoor(world.get(x, y + 1, z))) change(x, y + 1, z, next);
                if (isDoor(world.get(x, y - 1, z))) change(x, y - 1, z, next);
                sound("door");
                return Use.DOOR;
            }
            if (b == Blocks.TABLE || b == Blocks.FURNACE) return Use.CRAFTING;
            if (b == Blocks.BED) {
                spawnX = player.x;
                spawnY = player.y;
                spawnZ = player.z;
                if (isNight() && !remoteMobs) {
                    time = (Math.floor(time / DAY_LENGTH) + 1) * DAY_LENGTH + 40;
                    say("Good morning. Spawn point set", "صباح الخير. تم حفظ نقطة الظهور");
                } else {
                    say("Spawn point set", "تم حفظ نقطة الظهور");
                }
                return Use.SLEPT;
            }
            if (b == Blocks.ALTAR && !remoteMobs) {
                for (Mob m : mobs) if (m.type == Mob.Type.TITAN) return Use.NOTHING;
                change(x, y, z, Blocks.AIR);
                Mob titan = new Mob(Mob.Type.TITAN, nextMobId++, x + 0.5, y, z + 0.5);
                while (titan.y < World.SY && titan.collides(world, titan.x, titan.y, titan.z)) titan.y++;
                mobs.add(titan);
                say("The Titan awakens!", "استيقظ العملاق!");
                sound("boss");
                return Use.SUMMON;
            }
        }
        return eat() ? Use.ATE : Use.NOTHING;
    }

    public boolean nearStation(int block) {
        int px = Entity.floor(player.x), py = Entity.floor(player.y), pz = Entity.floor(player.z);
        for (int x = px - 4; x <= px + 4; x++)
            for (int y = py - 2; y <= py + 3; y++)
                for (int z = pz - 4; z <= pz + 4; z++)
                    if (World.inside(x, y, z) && world.get(x, y, z) == block) return true;
        return false;
    }

    public boolean craft(Recipes.Recipe r) {
        boolean ok = Recipes.craft(inv, r, nearStation(Blocks.TABLE), nearStation(Blocks.FURNACE));
        if (ok) sound("craft");
        return ok;
    }

    public int level() { return (int) Math.sqrt(xp / 7.0); }
}
