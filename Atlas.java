package com.terravox.core;

import java.util.Random;

/** Original 16x16 pixel textures generated in code: no image files, nothing copied. */
public final class Atlas {
    private Atlas() {}

    public static final int TILE = 16, GRID = 8, SIZE = TILE * GRID;

    public static final int GRASS_TOP = 0, GRASS_SIDE = 1, DIRT = 2, STONE = 3, SAND = 4, WATER = 5,
            LOG_SIDE = 6, LOG_TOP = 7, LEAVES = 8, PLANKS = 9, COBBLE = 10, COAL = 11, IRON = 12,
            GOLD = 13, DIAMOND = 14, SNOW = 15, BEDROCK = 16, GLASS = 17, TORCH = 18, TABLE_TOP = 19,
            TABLE_SIDE = 20, FURNACE = 21, DOOR = 22, CACTUS = 23, FLOWER = 24, BED = 25, BRICK = 26,
            ALTAR = 27, WHITE = 28, PIG = 29, SHEEP = 30, COW = 31, VILLAGER = 32, ZOMBIE = 33,
            SPIDER = 34, STALKER = 35, TITAN = 36, SKIN = 37, EYE = 38, SHIRT = 39, DARK = 40;

    /** face: 0 top, 1 bottom, 2 side. */
    public static int tile(int block, int face) {
        switch (block) {
            case Blocks.GRASS: return face == 0 ? GRASS_TOP : face == 1 ? DIRT : GRASS_SIDE;
            case Blocks.DIRT: return DIRT;
            case Blocks.STONE: return STONE;
            case Blocks.SAND: return SAND;
            case Blocks.WATER: return WATER;
            case Blocks.LOG: return face == 2 ? LOG_SIDE : LOG_TOP;
            case Blocks.LEAVES: return LEAVES;
            case Blocks.PLANKS: return PLANKS;
            case Blocks.COBBLE: return COBBLE;
            case Blocks.COAL_ORE: return COAL;
            case Blocks.IRON_ORE: return IRON;
            case Blocks.GOLD_ORE: return GOLD;
            case Blocks.DIAMOND_ORE: return DIAMOND;
            case Blocks.SNOW: return SNOW;
            case Blocks.BEDROCK: return BEDROCK;
            case Blocks.GLASS: return GLASS;
            case Blocks.TORCH: return TORCH;
            case Blocks.TABLE: return face == 0 ? TABLE_TOP : face == 1 ? PLANKS : TABLE_SIDE;
            case Blocks.FURNACE: return face == 2 ? FURNACE : COBBLE;
            case Blocks.DOOR: case Blocks.DOOR_OPEN: return DOOR;
            case Blocks.CACTUS: return CACTUS;
            case Blocks.FLOWER: return FLOWER;
            case Blocks.BED: return BED;
            case Blocks.BRICK: return BRICK;
            case Blocks.ALTAR: return ALTAR;
            default: return WHITE;
        }
    }

    private static int shade(int rgb, double f) {
        int r = (int) Math.min(255, ((rgb >> 16) & 255) * f);
        int g = (int) Math.min(255, ((rgb >> 8) & 255) * f);
        int b = (int) Math.min(255, (rgb & 255) * f);
        return 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** ARGB pixels of the whole atlas, row by row. */
    public static int[] pixels() {
        int[] px = new int[SIZE * SIZE];
        int[] base = {
            0x5DA832, 0x866043, 0x866043, 0x858585, 0xDBCB8E, 0x3462D8, 0x6B5130, 0xB0905A,
            0x3B7D23, 0xAD8A52, 0x7A7A7A, 0x858585, 0x858585, 0x858585, 0x858585, 0xF2F8FA,
            0x4A4A4A, 0xBFE6F0, 0x8A6A38, 0x9A6F3C, 0xAD8A52, 0x707070, 0x9C713E, 0x2F7D32,
            0x000000, 0xB93232, 0x9C4A38, 0x4B2E63, 0xFFFFFF, 0xEE9A9A, 0xE8E8E8, 0x553A28,
            0x8A5E45, 0x4E8A4E, 0x3A2F2C, 0x1C1424, 0x9A9486, 0xC99274, 0xFF3030, 0x2F8F9E,
            0x222222
        };
        Random r = new Random(7);
        for (int t = 0; t < base.length; t++) {
            for (int y = 0; y < TILE; y++) {
                for (int x = 0; x < TILE; x++) {
                    double noise = 0.86 + r.nextDouble() * 0.24;
                    int c = shade(base[t], noise);
                    boolean edge = x == 0 || y == 0 || x == 15 || y == 15;
                    switch (t) {
                        case GRASS_SIDE:
                            if (y < 3 + (x * 7 % 3)) c = shade(base[GRASS_TOP], noise);
                            break;
                        case LOG_SIDE: if (x % 4 == 0) c = shade(base[t], 0.7); break;
                        case LOG_TOP:
                            if (Math.max(Math.abs(x - 8), Math.abs(y - 8)) % 3 == 0) c = shade(base[t], 0.75);
                            if (edge) c = shade(base[LOG_SIDE], noise);
                            break;
                        case LEAVES: if (r.nextInt(4) == 0) c = shade(base[t], 0.6); break;
                        case PLANKS: if (y % 4 == 3 || (x == (y / 4 * 5 + 3) % 16)) c = shade(base[t], 0.65); break;
                        case COBBLE: if ((x + y / 5 * 3) % 6 == 0 || y % 5 == 0) c = shade(base[t], 0.6); break;
                        case COAL: case IRON: case GOLD: case DIAMOND:
                            if (((x / 2) * 7 + (y / 2) * 13) % 11 < 2) {
                                int ore = t == COAL ? 0x222222 : t == IRON ? 0xD9A887 : t == GOLD ? 0xF5CE3E : 0x4FE0DA;
                                c = shade(ore, noise);
                            }
                            break;
                        case GLASS: c = edge || x == y && x < 7 ? 0xFFD8F4FA : 0; break;
                        case TORCH: if (y < 6) c = shade(y < 3 ? 0xFFF09A : 0xFF9A1E, noise); break;
                        case TABLE_TOP: if (edge || x == 8 || y == 8) c = shade(0x4E3620, noise); break;
                        case TABLE_SIDE: if (y < 3 || x == 3 || x == 12) c = shade(0x5E4226, noise); break;
                        case FURNACE: if (x > 3 && x < 12 && y > 7 && y < 14) c = shade(0x252525, noise); break;
                        case DOOR:
                            if (edge || x == 7 || y == 8) c = shade(base[t], 0.6);
                            if (y > 2 && y < 6 && (x > 2 && x < 6 || x > 9 && x < 13)) c = 0;
                            break;
                        case CACTUS: if (x % 5 == 2) c = shade(base[t], 0.6); break;
                        case FLOWER:
                            c = 0;
                            if ((x == 7 || x == 8) && y > 7) c = 0xFF3B8C2E;
                            if (Math.abs(x - 7.5) + Math.abs(y - 5) < 4) c = shade(0xE23B3B, noise);
                            if (Math.abs(x - 7.5) < 1 && y > 3 && y < 7) c = 0xFFFFD83D;
                            break;
                        case BED: if (y < 5) c = shade(0xEEEEEE, noise); break;
                        case BRICK: if (y % 4 == 0 || (x + (y / 4 % 2) * 4) % 8 == 0) c = 0xFFC9BFB2; break;
                        case ALTAR: if (Math.abs(x - 7.5) + Math.abs(y - 7.5) < 5) c = shade(0xD060F0, noise); break;
                        case WATER: c = (c & 0x00FFFFFF) | 0xA8000000; break;
                        default: break;
                    }
                    px[(t / GRID) * TILE * SIZE + y * SIZE + (t % GRID) * TILE + x] = c;
                }
            }
        }
        return px;
    }
}
