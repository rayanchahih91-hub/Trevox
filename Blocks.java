package com.terravox.core;

/** Block ids and their physical properties. Ids below 100 are blocks; items start at 100. */
public final class Blocks {
    private Blocks() {}

    public static final int AIR = 0, GRASS = 1, DIRT = 2, STONE = 3, SAND = 4, WATER = 5, LOG = 6,
            LEAVES = 7, PLANKS = 8, COBBLE = 9, COAL_ORE = 10, IRON_ORE = 11, GOLD_ORE = 12,
            DIAMOND_ORE = 13, SNOW = 14, BEDROCK = 15, GLASS = 16, TORCH = 17, TABLE = 18,
            FURNACE = 19, DOOR = 20, DOOR_OPEN = 21, CACTUS = 22, FLOWER = 23, BED = 24,
            BRICK = 25, ALTAR = 26;
    public static final int COUNT = 27;

    /** Seconds needed to break by hand; negative means unbreakable. */
    private static final float[] HARDNESS = {
        0, 0.9f, 0.8f, 4f, 0.8f, -1, 2.5f, 0.3f, 2f, 4f, 5f, 6f, 6f, 8f, 0.4f, -1, 0.5f, 0.1f,
        2.5f, 5f, 2f, 2f, 0.6f, 0.1f, 1f, 5f, 8f
    };

    public static boolean solid(int b) {
        return b != AIR && b != WATER && b != TORCH && b != FLOWER && b != DOOR_OPEN;
    }

    /** Opaque blocks hide neighbouring faces and stop light. */
    public static boolean opaque(int b) {
        return solid(b) && b != LEAVES && b != GLASS && b != DOOR && b != CACTUS && b != BED;
    }

    /** Whether the crosshair can select this block. */
    public static boolean targetable(int b) { return b != AIR && b != WATER; }

    public static boolean replaceable(int b) { return b == AIR || b == WATER || b == FLOWER; }

    public static float hardness(int b) { return HARDNESS[b]; }

    public static boolean isStoneLike(int b) {
        return b == STONE || b == COBBLE || (b >= COAL_ORE && b <= DIAMOND_ORE) || b == FURNACE
                || b == BRICK || b == ALTAR;
    }

    public static boolean isWoodLike(int b) {
        return b == LOG || b == PLANKS || b == TABLE || b == DOOR || b == DOOR_OPEN;
    }

    public static boolean isSoil(int b) { return b == GRASS || b == DIRT || b == SAND || b == SNOW; }
}
