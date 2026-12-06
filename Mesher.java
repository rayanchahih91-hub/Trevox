package com.terravox.core;

/**
 * Builds triangles for chunks and mobs. Vertex layout: x y z u v sky torch.
 * Only visible faces are emitted; corners are darkened for ambient occlusion.
 */
public final class Mesher {
    private Mesher() {}

    public static final int STRIDE = 7;

    // Per face: normal, then four corners counter-clockwise seen from outside.
    private static final int[][] NORMAL = {{0, 1, 0}, {0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[][][] CORNER = {
        {{0, 1, 1}, {1, 1, 1}, {1, 1, 0}, {0, 1, 0}},
        {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}},
        {{1, 0, 1}, {1, 0, 0}, {1, 1, 0}, {1, 1, 1}},
        {{0, 0, 0}, {0, 0, 1}, {0, 1, 1}, {0, 1, 0}},
        {{0, 0, 1}, {1, 0, 1}, {1, 1, 1}, {0, 1, 1}},
        {{1, 0, 0}, {0, 0, 0}, {0, 1, 0}, {1, 1, 0}}
    };
    private static final float[] SHADE = {1f, 0.5f, 0.68f, 0.68f, 0.82f, 0.82f};
    private static final int[] ORDER = {0, 1, 2, 0, 2, 3};
    private static final float[][] UV = {{0, 1}, {1, 1}, {1, 0}, {0, 0}};

    public static void chunk(World w, int cx, int cz, FloatList solid, FloatList water) {
        solid.clear();
        water.clear();
        for (int x = cx * World.CHUNK; x < (cx + 1) * World.CHUNK; x++) {
            for (int z = cz * World.CHUNK; z < (cz + 1) * World.CHUNK; z++) {
                for (int y = 0; y < World.SY; y++) {
                    int b = w.get(x, y, z);
                    if (b != Blocks.AIR) block(w, x, y, z, b, b == Blocks.WATER ? water : solid);
                }
            }
        }
    }

    private static void block(World w, int x, int y, int z, int b, FloatList out) {
        float sky = w.skyLight(x, y, z), torch = w.torchLight(x, y, z);
        int tile = Atlas.tile(b, 2);
        if (b == Blocks.TORCH) {
            box(out, x + 0.42f, y, z + 0.42f, x + 0.58f, y + 0.65f, z + 0.58f, tile, sky, 1f);
            return;
        }
        if (b == Blocks.FLOWER) {
            quad(out, tile, sky, torch, x, y, z, x + 1, y, z + 1, x + 1, y + 1, z + 1, x, y + 1, z);
            quad(out, tile, sky, torch, x + 1, y, z, x, y, z + 1, x, y + 1, z + 1, x + 1, y + 1, z);
            return;
        }
        if (b == Blocks.DOOR) {
            box(out, x, y, z, x + 1, y + 1, z + 0.18f, tile, sky, torch);
            return;
        }
        if (b == Blocks.DOOR_OPEN) {
            box(out, x, y, z, x + 0.18f, y + 1, z + 1, tile, sky, torch);
            return;
        }
        if (b == Blocks.BED) {
            box(out, x, y, z, x + 1, y + 0.55f, z + 1, tile, sky, torch);
            return;
        }
        for (int f = 0; f < 6; f++) {
            int[] n = NORMAL[f];
            int nx = x + n[0], ny = y + n[1], nz = z + n[2];
            if (ny < 0) continue;
            int next = w.get(nx, ny, nz);
            boolean outsideSide = nx < 0 || nz < 0 || nx >= World.SX || nz >= World.SZ;
            // World borders are drawn only for water-free terrain edges, never for their neighbours.
            if (!outsideSide && (Blocks.opaque(next) || (next == b && b != Blocks.CACTUS))) continue;
            if (outsideSide && b == Blocks.WATER) continue;
            float s = w.skyLight(nx, ny, nz);
            float t = w.torchLight(nx, ny, nz);
            if (Blocks.opaque(b)) t = Math.max(t, torch);
            int id = Atlas.tile(b, f == 0 ? 0 : f == 1 ? 1 : 2);
            float top = b == Blocks.WATER && next != Blocks.WATER ? 0.88f : 1f;
            float[][] v = new float[4][];
            for (int i = 0; i < 4; i++) {
                int[] c = CORNER[f][i];
                float ao = b == Blocks.WATER ? 1 : occlusion(w, nx, ny, nz, n, c);
                float light = SHADE[f] * ao;
                v[i] = new float[] {x + c[0], y + c[1] * top, z + c[2], u(id, UV[i][0]), v(id, UV[i][1]),
                    s * light, t * light};
            }
            for (int i : ORDER) out.add(v[i]);
        }
    }

    private static float occlusion(World w, int x, int y, int z, int[] n, int[] c) {
        int[] side = {c[0] * 2 - 1, c[1] * 2 - 1, c[2] * 2 - 1};
        int a = n[0] != 0 ? 1 : 0, b = n[2] != 0 ? 1 : 2; // the two axes in the face plane
        int[] p = {x, y, z}, q = {x, y, z};
        p[a] += side[a];
        q[b] += side[b];
        int count = 0;
        if (Blocks.opaque(w.get(p[0], p[1], p[2]))) count++;
        if (Blocks.opaque(w.get(q[0], q[1], q[2]))) count++;
        p[b] += side[b];
        if (Blocks.opaque(w.get(p[0], p[1], p[2]))) count++;
        return 1f - count * 0.16f;
    }

    // Half-texel inset stops neighbouring atlas tiles bleeding in.
    private static float u(int tile, float c) {
        return ((tile % Atlas.GRID) * Atlas.TILE + 0.05f + c * (Atlas.TILE - 0.1f)) / Atlas.SIZE;
    }

    private static float v(int tile, float c) {
        return ((tile / Atlas.GRID) * Atlas.TILE + 0.05f + c * (Atlas.TILE - 0.1f)) / Atlas.SIZE;
    }

    private static void quad(FloatList out, int tile, float sky, float torch, float... p) {
        for (int i : ORDER) {
            out.add(p[i * 3], p[i * 3 + 1], p[i * 3 + 2], u(tile, UV[i][0]), v(tile, UV[i][1]), sky, torch);
        }
    }

    public static void box(FloatList out, float x0, float y0, float z0, float x1, float y1, float z1,
            int tile, float sky, float torch) {
        float[] lo = {x0, y0, z0}, hi = {x1, y1, z1};
        for (int f = 0; f < 6; f++) {
            for (int i : ORDER) {
                int[] c = CORNER[f][i];
                out.add(c[0] == 0 ? lo[0] : hi[0], c[1] == 0 ? lo[1] : hi[1], c[2] == 0 ? lo[2] : hi[2],
                        u(tile, UV[i][0]), v(tile, UV[i][1]), sky * SHADE[f], torch * SHADE[f]);
            }
        }
    }

    /** A box in a model's local space (z negative = front), rotated about the model's origin. */
    private static void part(FloatList out, double ox, double oy, double oz, float yaw, float cx, float cy,
            float cz, float w, float h, float d, int tile, float sky, float torch) {
        int start = out.size;
        box(out, cx - w / 2, cy - h / 2, cz - d / 2, cx + w / 2, cy + h / 2, cz + d / 2, tile, sky, torch);
        float sin = (float) Math.sin(yaw), cos = (float) Math.cos(yaw);
        for (int i = start; i < out.size; i += STRIDE) {
            float x = out.data[i], z = out.data[i + 2];
            out.data[i] = (float) ox + x * cos - z * sin;
            out.data[i + 1] += (float) oy;
            out.data[i + 2] = (float) oz + x * sin + z * cos;
        }
    }

    /** Appends an animated blocky model for a mob. */
    public static void mob(FloatList out, World w, Mob m) {
        int ix = Entity.floor(m.x), iy = Entity.floor(m.y + 0.5), iz = Entity.floor(m.z);
        float sky = w.skyLight(ix, iy, iz), torch = w.torchLight(ix, iy, iz);
        if (m.hurtTime > 0) torch = 1.4f;
        float swing = (float) Math.sin(m.walkPhase * 2) * 0.18f;
        int skin = Atlas.PIG + m.type.ordinal();
        if (m.type == Mob.Type.PIG || m.type == Mob.Type.SHEEP || m.type == Mob.Type.COW || m.type == Mob.Type.SPIDER) {
            boolean spider = m.type == Mob.Type.SPIDER;
            float leg = spider ? 0.3f : m.height * 0.4f, body = m.height * 0.5f;
            part(out, m.x, m.y, m.z, m.yaw, 0, leg + body / 2, 0.1f, m.width * 0.8f, body, m.width * 1.1f, skin, sky, torch);
            float headY = leg + body * 0.8f, front = -m.width * 0.65f;
            part(out, m.x, m.y, m.z, m.yaw, 0, headY, front, 0.45f, 0.42f, 0.4f, skin, sky, torch);
            for (int side = -1; side <= 1; side += 2) {
                part(out, m.x, m.y, m.z, m.yaw, side * 0.12f, headY + 0.05f, front - 0.21f, 0.08f, 0.07f, 0.02f,
                        spider ? Atlas.EYE : Atlas.DARK, sky, spider ? 1f : torch);
                for (int end = -1; end <= 1; end += 2) {
                    float reach = spider ? 0.55f : m.width * 0.28f;
                    part(out, m.x, m.y, m.z, m.yaw, side * reach, leg / 2, end * 0.35f + swing * side * end,
                            spider ? 0.4f : 0.2f, leg, 0.18f, skin, sky, torch);
                }
            }
            return;
        }
        float k = m.height / 1.8f;
        boolean villager = m.type == Mob.Type.VILLAGER;
        int head = villager ? Atlas.SKIN : skin;
        int chest = m.type == Mob.Type.ZOMBIE ? Atlas.SHIRT : skin;
        for (int side = -1; side <= 1; side += 2) {
            part(out, m.x, m.y, m.z, m.yaw, side * 0.13f * k, 0.36f * k, swing * side * k, 0.22f * k, 0.72f * k, 0.24f * k, skin, sky, torch);
            part(out, m.x, m.y, m.z, m.yaw, side * 0.36f * k, 1.05f * k, -swing * side * k, 0.18f * k, 0.68f * k, 0.2f * k, head, sky, torch);
            part(out, m.x, m.y, m.z, m.yaw, side * 0.1f * k, 1.58f * k, -0.24f * k, 0.09f * k, 0.05f * k, 0.02f,
                    villager ? Atlas.DARK : Atlas.EYE, sky, villager ? torch : 1f);
        }
        part(out, m.x, m.y, m.z, m.yaw, 0, 1.05f * k, 0, 0.52f * k, 0.7f * k, 0.3f * k, chest, sky, torch);
        part(out, m.x, m.y, m.z, m.yaw, 0, 1.58f * k, 0, 0.46f * k, 0.4f * k, 0.46f * k, head, sky, torch);
    }

    /** Another multiplayer player. */
    public static void peer(FloatList out, World w, Game.Peer p) {
        Mob stand = new Mob(Mob.Type.VILLAGER, 0, p.x, p.y, p.z);
        stand.yaw = p.yaw;
        stand.walkPhase = p.walkPhase;
        mob(out, w, stand);
    }

    /** Thin edges around the targeted block, thickening as it breaks. */
    public static void outline(FloatList out, int x, int y, int z, float progress) {
        float t = 0.008f + progress * 0.05f, lo = -0.002f, hi = 1.002f;
        for (int a = 0; a < 2; a++) {
            for (int b = 0; b < 2; b++) {
                float p = a == 0 ? lo : hi - t, q = b == 0 ? lo : hi - t;
                box(out, x + lo, y + p, z + q, x + hi, y + p + t, z + q + t, Atlas.DARK, 0, 0.1f);
                box(out, x + p, y + lo, z + q, x + p + t, y + hi, z + q + t, Atlas.DARK, 0, 0.1f);
                box(out, x + p, y + q, z + lo, x + p + t, y + q + t, z + hi, Atlas.DARK, 0, 0.1f);
            }
        }
    }
}
