import com.terravox.core.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

/** Renders screenshots on a desktop with a small software rasteriser. Not part of the app. */
public class Preview {
    static final int W = 1600, H = 900;
    static final BufferedImage ATLAS = new BufferedImage(Atlas.SIZE, Atlas.SIZE, BufferedImage.TYPE_INT_ARGB);
    static final int[] TEX = Atlas.pixels();

    static final class AwtPainter implements Painter {
        final Graphics2D g;
        AwtPainter(Graphics2D g) { this.g = g; g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON); }
        public void rect(float x, float y, float w, float h, int c) { g.setColor(new Color(c, true)); g.fill(new java.awt.geom.Rectangle2D.Float(x, y, w, h)); }
        public void circle(float x, float y, float r, int c) { g.setColor(new Color(c, true)); g.fill(new java.awt.geom.Ellipse2D.Float(x - r, y - r, 2 * r, 2 * r)); }
        public void text(String s, float x, float y, float size, int c, float max) {
            g.setFont(new Font("SansSerif", Font.BOLD, Math.max(1, (int) size)));
            int w = g.getFontMetrics().stringWidth(s);
            if (w > max) { g.setFont(g.getFont().deriveFont(size * max / w)); w = g.getFontMetrics().stringWidth(s); }
            float by = y + g.getFontMetrics().getAscent() * 0.4f;
            g.setColor(new Color(0, 0, 0, 180));
            g.drawString(s, x - w / 2f + 2, by + 2);
            g.setColor(new Color(c, true));
            g.drawString(s, x - w / 2f, by);
        }
        public void tile(int t, float x, float y, float s) {
            int sx = t % Atlas.GRID * 16, sy = t / Atlas.GRID * 16;
            g.drawImage(ATLAS, (int) x, (int) y, (int) Math.ceil(x + s), (int) Math.ceil(y + s), sx, sy, sx + 16, sy + 16, null);
        }
    }

    static void raster(float[] m, FloatList v, float day, float[] sky, float far, double[] eye, int[] px, float[] depth, boolean blend) {
        for (int t = 0; t + 3 * Mesher.STRIDE <= v.size; t += 3 * Mesher.STRIDE) {
            float[][] in = new float[3][];
            for (int i = 0; i < 3; i++) {
                int o = t + i * Mesher.STRIDE;
                float x = v.data[o], y = v.data[o + 1], z = v.data[o + 2];
                float[] p = new float[8];
                for (int r = 0; r < 4; r++) p[r] = m[r] * x + m[4 + r] * y + m[8 + r] * z + m[12 + r];
                p[4] = v.data[o + 3]; p[5] = v.data[o + 4];
                p[6] = Math.max(v.data[o + 5] * day, v.data[o + 6]);
                p[7] = (float) Math.sqrt((x - eye[0]) * (x - eye[0]) + (z - eye[2]) * (z - eye[2]));
                in[i] = p;
            }
            java.util.List<float[]> poly = new java.util.ArrayList<>();
            for (int i = 0; i < 3; i++) {
                float[] a = in[i], b = in[(i + 1) % 3];
                boolean ia = a[3] > 0.1f, ib = b[3] > 0.1f;
                if (ia) poly.add(a);
                if (ia != ib) {
                    float k = (0.1f - a[3]) / (b[3] - a[3]);
                    float[] c = new float[8];
                    for (int j = 0; j < 8; j++) c[j] = a[j] + (b[j] - a[j]) * k;
                    poly.add(c);
                }
            }
            for (int i = 1; i + 1 < poly.size(); i++) tri(poly.get(0), poly.get(i), poly.get(i + 1), sky, far, px, depth, blend);
        }
    }

    static void tri(float[] a, float[] b, float[] c, float[] sky, float far, int[] px, float[] depth, boolean blend) {
        float[][] p = {a, b, c};
        float[] sx = new float[3], sy = new float[3];
        for (int i = 0; i < 3; i++) { sx[i] = (p[i][0] / p[i][3] + 1) * W / 2; sy[i] = (1 - p[i][1] / p[i][3]) * H / 2; }
        float area = (sx[1] - sx[0]) * (sy[2] - sy[0]) - (sx[2] - sx[0]) * (sy[1] - sy[0]);
        if (Math.abs(area) < 1e-6) return;
        int x0 = (int) Math.max(0, Math.min(sx[0], Math.min(sx[1], sx[2]))), x1 = (int) Math.min(W - 1, Math.max(sx[0], Math.max(sx[1], sx[2])));
        int y0 = (int) Math.max(0, Math.min(sy[0], Math.min(sy[1], sy[2]))), y1 = (int) Math.min(H - 1, Math.max(sy[0], Math.max(sy[1], sy[2])));
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                float w0 = ((sx[1] - x) * (sy[2] - y) - (sx[2] - x) * (sy[1] - y)) / area;
                float w1 = ((sx[2] - x) * (sy[0] - y) - (sx[0] - x) * (sy[2] - y)) / area;
                float w2 = 1 - w0 - w1;
                if (w0 < 0 || w1 < 0 || w2 < 0) continue;
                float iw = w0 / a[3] + w1 / b[3] + w2 / c[3];
                float z = 1 / iw;
                int at = y * W + x;
                if (z >= depth[at]) continue;
                float[] q = new float[4];
                for (int j = 0; j < 4; j++) q[j] = (w0 * a[4 + j] / a[3] + w1 * b[4 + j] / b[3] + w2 * c[4 + j] / c[3]) * z;
                int tx = Math.max(0, Math.min(127, (int) (q[0] * 128))), ty = Math.max(0, Math.min(127, (int) (q[1] * 128)));
                int t = TEX[ty * 128 + tx];
                float alpha = (t >>> 24) / 255f;
                if (alpha < 0.1f) continue;
                float fog = Math.max(0, Math.min(1, (q[3] - far * 0.6f) / (far * 0.4f)));
                float light = 0.06f + 0.94f * q[2];
                int out = 0xFF000000;
                for (int k = 0; k < 3; k++) {
                    int shift = 16 - k * 8;
                    float warm = k == 0 ? 1.04f : k == 2 ? 0.96f : 1;
                    float col = ((t >> shift) & 255) * Math.min(1.2f, light * warm);
                    col = col + (sky[k] * 255 - col) * fog;
                    if (blend) col = col * alpha + ((px[at] >> shift) & 255) * (1 - alpha);
                    out |= Math.min(255, (int) col) << shift;
                }
                px[at] = out;
                if (!blend) depth[at] = z;
            }
        }
    }

    static BufferedImage shot(App app) {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Game g = app.game;
        if (g != null) {
            float day = g.daylight(), far = app.settings.renderDistance * 16;
            float[] sky = Camera.sky(day), depth = new float[W * H];
            java.util.Arrays.fill(depth, Float.MAX_VALUE);
            int[] px = new int[W * H];
            java.util.Arrays.fill(px, new Color(Math.min(1, sky[0]), Math.min(1, sky[1]), Math.min(1, sky[2])).getRGB());
            double[] eye = {g.player.x, g.eyeY(), g.player.z};
            float[] m = Camera.viewProjection((float) W / H, 1.22f, 300, eye[0], eye[1], eye[2], g.player.yaw, g.pitch);
            FloatList solid = new FloatList(), water = new FloatList(), allWater = new FloatList();
            for (int cx = 0; cx < World.CX; cx++) {
                for (int cz = 0; cz < World.CZ; cz++) {
                    if (Math.hypot(cx * 16 + 8 - eye[0], cz * 16 + 8 - eye[2]) > far + 12) continue;
                    Mesher.chunk(g.world, cx, cz, solid, water);
                    raster(m, solid, day, sky, far, eye, px, depth, false);
                    for (int i = 0; i < water.size; i++) allWater.add(water.data[i]);
                }
            }
            FloatList mobs = new FloatList();
            for (Mob mob : g.mobs) Mesher.mob(mobs, g.world, mob);
            raster(m, mobs, day, sky, far, eye, px, depth, false);
            raster(m, allWater, day, sky, far, eye, px, depth, true);
            img.setRGB(0, 0, W, H, px, 0, W);
        }
        Graphics2D gr = img.createGraphics();
        app.draw(new AwtPainter(gr));
        gr.dispose();
        return img;
    }

    public static void main(String[] args) throws Exception {
        ATLAS.setRGB(0, 0, 128, 128, TEX, 0, 128);
        File out = new File(args[0]);
        out.mkdirs();
        Platform host = new Platform() {
            public File saveDir() { return out; }
            public void saveSettings(String t) {}
            public void sound(String n, float v) {}
            public void askText(String t, String i, java.util.function.Consumer<String> d) {}
            public void background(Runnable r) {}
            public void post(Runnable r) {}
            public String localAddress() { return "192.168.1.5"; }
            public void exit() {}
        };
        App app = new App(host, "renderDistance=4");
        app.resize(W, H);
        ImageIO.write(shot(app), "png", new File(out, "menu.png"));
        Game g = new Game(2026, false);
        app.game = g;
        g.listener = app;
        app.screen = App.Screen.PLAY;
        int[] v = g.village;
        g.player.x = v[0] - 2;
        g.player.z = v[1] - 16;
        g.player.y = g.world.surface(v[0] - 2, v[1] - 16) + 3;
        g.player.yaw = (float) Math.PI - 0.1f;
        g.pitch = -0.22f;
        g.mobs.clear();
        Mob.Type[] show = {Mob.Type.VILLAGER, Mob.Type.PIG, Mob.Type.COW, Mob.Type.ZOMBIE};
        for (int i = 0; i < show.length; i++) g.spawn(show[i], v[0] + 1 - i * 2, v[1] - 9);
        g.inv.add(Blocks.GRASS, 12);
        g.inv.add(Items.TOOL_BASE, 1);
        g.inv.add(Items.TOOL_BASE + 3, 1);
        g.inv.add(Blocks.TORCH, 64);
        g.inv.add(Blocks.PLANKS, 32);
        ImageIO.write(shot(app), "png", new File(out, "game.png"));
        app.screen = App.Screen.INVENTORY;
        ImageIO.write(shot(app), "png", new File(out, "inventory.png"));
        app.screen = App.Screen.CRAFTING;
        ImageIO.write(shot(app), "png", new File(out, "crafting.png"));
        app.settings.arabic = true;
        app.screen = App.Screen.PLAY;
        ImageIO.write(shot(app), "png", new File(out, "game_arabic.png"));
    }
}
