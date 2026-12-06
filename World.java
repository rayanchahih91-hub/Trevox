package com.terravox.core;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * A finite voxel world. Terrain is rebuilt from the seed; only player edits are stored,
 * which keeps saves and multiplayer joins small.
 */
public final class World {
    public static final int SX = 128, SY = 64, SZ = 128, CHUNK = 16, SEA = 22;
    public static final int CX = SX / CHUNK, CZ = SZ / CHUNK;

    public final long seed;
    private final byte[] blocks = new byte[SX * SY * SZ];
    private final byte[] torch = new byte[SX * SY * SZ];
    private final int[] top = new int[SX * SZ];
    public final Map<Integer, Integer> edits = new HashMap<>();
    public final boolean[] dirty = new boolean[CX * CZ];

    public World(long seed) {
        this.seed = seed;
        new Generator(seed).generate(this);
        for (int x = 0; x < SX; x++) for (int z = 0; z < SZ; z++) updateColumn(x, z);
        for (int i = 0; i < blocks.length; i++) {
            if (blocks[i] == Blocks.TORCH) spread(i % SX, i / (SX * SZ), (i / SX) % SZ, 14);
        }
        markAll();
    }

    public static int index(int x, int y, int z) { return x + SX * (z + SZ * y); }

    public static boolean inside(int x, int y, int z) {
        return x >= 0 && y >= 0 && z >= 0 && x < SX && y < SY && z < SZ;
    }

    /** Outside the side walls and below the floor counts as bedrock; above the sky is air. */
    public int get(int x, int y, int z) {
        if (y >= SY) return Blocks.AIR;
        if (!inside(x, y, z)) return Blocks.BEDROCK;
        return blocks[index(x, y, z)];
    }

    void generateSet(int x, int y, int z, int b) {
        if (inside(x, y, z)) blocks[index(x, y, z)] = (byte) b;
    }

    /** Changes a block as a player edit, updating light and mesh flags. */
    public void set(int x, int y, int z, int b) {
        if (!inside(x, y, z) || b < 0 || b >= Blocks.COUNT) return;
        int i = index(x, y, z);
        int old = blocks[i];
        if (old == b) return;
        blocks[i] = (byte) b;
        edits.put(i, b);
        updateColumn(x, z);
        if (old == Blocks.TORCH || b == Blocks.TORCH || torchNear(x, y, z)) relight(x, y, z);
        markDirty(x, z);
    }

    private boolean torchNear(int x, int y, int z) {
        if (torch[index(x, y, z)] > 0) return true;
        int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        for (int[] d : n) {
            int a = x + d[0], b = y + d[1], c = z + d[2];
            if (inside(a, b, c) && torch[index(a, b, c)] > 0) return true;
        }
        return false;
    }

    private void relight(int x, int y, int z) {
        int r = 15;
        for (int a = Math.max(0, x - r); a <= Math.min(SX - 1, x + r); a++)
            for (int b = Math.max(0, y - r); b <= Math.min(SY - 1, y + r); b++)
                for (int c = Math.max(0, z - r); c <= Math.min(SZ - 1, z + r); c++)
                    torch[index(a, b, c)] = 0;
        // Re-spread every torch that can reach the cleared box.
        int R = r + 14;
        for (int a = Math.max(0, x - R); a <= Math.min(SX - 1, x + R); a++)
            for (int b = Math.max(0, y - R); b <= Math.min(SY - 1, y + R); b++)
                for (int c = Math.max(0, z - R); c <= Math.min(SZ - 1, z + R); c++)
                    if (blocks[index(a, b, c)] == Blocks.TORCH) {
                        torch[index(a, b, c)] = 0;
                        spread(a, b, c, 14);
                    }
        for (int a = x - r; a <= x + r; a += CHUNK / 2)
            for (int c = z - r; c <= z + r; c += CHUNK / 2)
                markDirty(Math.max(0, Math.min(SX - 1, a)), Math.max(0, Math.min(SZ - 1, c)));
    }

    private void spread(int x, int y, int z, int level) {
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        torch[index(x, y, z)] = (byte) level;
        queue.add(new int[] {x, y, z});
        int[][] n = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!queue.isEmpty()) {
            int[] p = queue.poll();
            int next = torch[index(p[0], p[1], p[2])] - 1;
            if (next <= 0) continue;
            for (int[] d : n) {
                int a = p[0] + d[0], b = p[1] + d[1], c = p[2] + d[2];
                if (!inside(a, b, c)) continue;
                int i = index(a, b, c);
                if (Blocks.opaque(blocks[i]) || torch[i] >= next) continue;
                torch[i] = (byte) next;
                queue.add(new int[] {a, b, c});
            }
        }
    }

    private void updateColumn(int x, int z) {
        int y = SY - 1;
        while (y > 0 && !Blocks.opaque(blocks[index(x, y, z)])) y--;
        top[x + SX * z] = y;
    }

    /** Sunlight 0..1: full above the highest opaque block, dimmer the deeper below it. */
    public float skyLight(int x, int y, int z) {
        if (x < 0 || z < 0 || x >= SX || z >= SZ) return 1f;
        int depth = top[x + SX * z] - y;
        return depth < 0 ? 1f : Math.max(0.12f, 0.6f - depth * 0.08f);
    }

    public float torchLight(int x, int y, int z) {
        return inside(x, y, z) ? torch[index(x, y, z)] / 14f : 0f;
    }

    /** Y of the first free cell above the highest solid block. */
    public int surface(int x, int z) {
        for (int y = SY - 1; y >= 0; y--) if (Blocks.solid(get(x, y, z))) return y + 1;
        return 1;
    }

    private void markDirty(int x, int z) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int cx = Math.floorDiv(x + dx, CHUNK), cz = Math.floorDiv(z + dz, CHUNK);
                if (cx >= 0 && cz >= 0 && cx < CX && cz < CZ) dirty[cx + CX * cz] = true;
            }
        }
    }

    public void markAll() { java.util.Arrays.fill(dirty, true); }

    public void applyEdit(int index, int block) {
        if (index < 0 || index >= blocks.length) return;
        set(index % SX, index / (SX * SZ), (index / SX) % SZ, block);
    }
}
