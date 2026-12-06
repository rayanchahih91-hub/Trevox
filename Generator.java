package com.terravox.core;

import java.util.Random;

/** Seeded terrain: biomes, oceans, mountains, caves, ores, trees and a village. */
public final class Generator {
    public enum Biome { OCEAN, PLAINS, FOREST, DESERT, SNOWY, MOUNTAINS }

    private final long seed;

    public Generator(long seed) { this.seed = seed; }

    private double hash(int x, int y, int z) {
        long h = seed ^ (x * 341873128712L) ^ (y * 132897987541L) ^ (z * 42317861L);
        h = (h ^ (h >>> 30)) * 0xbf58476d1ce4e5b9L;
        h = (h ^ (h >>> 27)) * 0x94d049bb133111ebL;
        h ^= h >>> 31;
        return (h >>> 11) * 0x1.0p-53;
    }

    private static double smooth(double t) { return t * t * (3 - 2 * t); }

    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    /** Value noise in 0..1. */
    private double noise(double x, double y, double z) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y), zi = (int) Math.floor(z);
        double tx = smooth(x - xi), ty = smooth(y - yi), tz = smooth(z - zi);
        double a = lerp(hash(xi, yi, zi), hash(xi + 1, yi, zi), tx);
        double b = lerp(hash(xi, yi + 1, zi), hash(xi + 1, yi + 1, zi), tx);
        double c = lerp(hash(xi, yi, zi + 1), hash(xi + 1, yi, zi + 1), tx);
        double d = lerp(hash(xi, yi + 1, zi + 1), hash(xi + 1, yi + 1, zi + 1), tx);
        return lerp(lerp(a, b, ty), lerp(c, d, ty), tz);
    }

    private double continent(int x, int z) { return noise(x / 55.0, 7, z / 55.0); }

    private double mountain(int x, int z) { return noise(x / 40.0 + 91, 13, z / 40.0 + 17); }

    public int height(int x, int z) {
        double h = 17 + continent(x, z) * 16 + noise(x / 14.0, 3, z / 14.0) * 5;
        double m = Math.max(0, mountain(x, z) - 0.55);
        h += m * 75 * (0.7 + 0.3 * noise(x / 9.0, 5, z / 9.0));
        // The land sinks towards the borders, so every world is ringed by ocean.
        int edge = Math.min(Math.min(x, World.SX - 1 - x), Math.min(z, World.SZ - 1 - z));
        if (edge < 18) h -= (18 - edge) * 0.8;
        return (int) Math.max(5, Math.min(World.SY - 8, h));
    }

    public Biome biome(int x, int z) {
        int h = height(x, z);
        if (h < World.SEA) return Biome.OCEAN;
        if (h > 38) return Biome.MOUNTAINS;
        double temp = noise(x / 48.0 + 200, 1, z / 48.0 + 200);
        double wet = noise(x / 36.0 + 400, 1, z / 36.0 + 400);
        if (temp > 0.64) return Biome.DESERT;
        if (temp < 0.34) return Biome.SNOWY;
        return wet > 0.52 ? Biome.FOREST : Biome.PLAINS;
    }

    void generate(World w) {
        for (int x = 0; x < World.SX; x++) {
            for (int z = 0; z < World.SZ; z++) column(w, x, z);
        }
        Random r = new Random(seed ^ 0x5eed);
        for (int x = 3; x < World.SX - 3; x++) {
            for (int z = 3; z < World.SZ - 3; z++) decorate(w, r, x, z);
        }
        village(w);
    }

    private void column(World w, int x, int z) {
        int h = height(x, z);
        Biome b = biome(x, z);
        for (int y = 0; y <= Math.max(h, World.SEA); y++) {
            int block;
            if (y == 0) block = Blocks.BEDROCK;
            else if (y > h) block = Blocks.WATER;
            else if (y < h - 3) block = ore(x, y, z);
            else if (b == Biome.DESERT || h <= World.SEA + 1) block = Blocks.SAND;
            else if (b == Biome.MOUNTAINS) block = y == h && h > 46 ? Blocks.SNOW : Blocks.STONE;
            else if (y == h) block = b == Biome.SNOWY ? Blocks.SNOW : Blocks.GRASS;
            else block = Blocks.DIRT;
            // Caves: two noise fields near 0.5 intersect in winding tunnels.
            if (y > 1 && y < h - 2 && h > World.SEA + 1
                    && Math.abs(noise(x / 13.0, y / 8.0, z / 13.0) - 0.5) < 0.07
                    && Math.abs(noise(x / 13.0 + 50, y / 8.0, z / 13.0 + 50) - 0.5) < 0.09) {
                block = Blocks.AIR;
            }
            w.generateSet(x, y, z, block);
        }
    }

    private int ore(int x, int y, int z) {
        double v = hash(x / 2, y / 2 + 1000, z / 2);
        if (y < 12 && v < 0.012) return Blocks.DIAMOND_ORE;
        if (y < 18 && v >= 0.012 && v < 0.022) return Blocks.GOLD_ORE;
        if (v >= 0.03 && v < 0.065) return Blocks.IRON_ORE;
        if (v >= 0.07 && v < 0.13) return Blocks.COAL_ORE;
        return Blocks.STONE;
    }

    private void decorate(World w, Random r, int x, int z) {
        int h = height(x, z);
        Biome b = biome(x, z);
        int ground = w.get(x, h, z);
        if (h <= World.SEA || ground == Blocks.AIR) return;
        double roll = r.nextDouble();
        if (b == Biome.DESERT) {
            if (roll < 0.006) for (int i = 1; i <= 3; i++) w.generateSet(x, h + i, z, Blocks.CACTUS);
            return;
        }
        double trees = b == Biome.FOREST ? 0.045 : b == Biome.SNOWY ? 0.012 : b == Biome.PLAINS ? 0.004 : 0;
        if (roll < trees) tree(w, x, h + 1, z, 4 + r.nextInt(3));
        else if (ground == Blocks.GRASS && roll < trees + 0.02) w.generateSet(x, h + 1, z, Blocks.FLOWER);
    }

    private void tree(World w, int x, int y, int z, int tall) {
        for (int dy = tall - 2; dy <= tall + 1; dy++) {
            int r = dy >= tall ? 1 : 2;
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.abs(dx) == r && Math.abs(dz) == r) continue;
                    if (w.get(x + dx, y + dy, z + dz) == Blocks.AIR) {
                        w.generateSet(x + dx, y + dy, z + dz, Blocks.LEAVES);
                    }
                }
            }
        }
        for (int i = 0; i < tall; i++) w.generateSet(x, y + i, z, Blocks.LOG);
    }

    /** Centre of the village; villagers spawn and shelter here. */
    public int[] villageCentre() { return new int[] {World.SX / 2 + 10, World.SZ / 2 + 10}; }

    private void village(World w) {
        int[] c = villageCentre();
        int[][] houses = {{c[0] - 8, c[1] - 2}, {c[0] + 3, c[1] - 2}, {c[0] - 2, c[1] + 6}};
        for (int[] at : houses) house(w, at[0], at[1]);
    }

    private void house(World w, int x, int z) {
        int y = Math.max(height(x + 2, z + 2), World.SEA + 1);
        for (int dx = 0; dx < 6; dx++) {
            for (int dz = 0; dz < 5; dz++) {
                for (int yy = y - 4; yy <= y; yy++) w.generateSet(x + dx, yy, z + dz, Blocks.COBBLE);
                for (int dy = 1; dy <= 7; dy++) w.generateSet(x + dx, y + dy, z + dz, Blocks.AIR);
                boolean wall = dx == 0 || dz == 0 || dx == 5 || dz == 4;
                if (wall) for (int dy = 1; dy <= 3; dy++) w.generateSet(x + dx, y + dy, z + dz, Blocks.PLANKS);
                w.generateSet(x + dx, y + 4, z + dz, Blocks.LOG);
            }
        }
        w.generateSet(x + 2, y + 1, z, Blocks.DOOR);
        w.generateSet(x + 2, y + 2, z, Blocks.DOOR);
        w.generateSet(x + 4, y + 2, z, Blocks.GLASS);
        w.generateSet(x + 1, y + 1, z + 3, Blocks.TORCH);
        w.generateSet(x + 4, y + 1, z + 3, Blocks.TABLE);
        w.generateSet(x + 3, y + 1, z + 3, Blocks.FURNACE);
    }
}
