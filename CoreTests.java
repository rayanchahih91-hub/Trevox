import com.terravox.core.*;
import java.io.File;
import java.util.*;

/** Dependency-free tests. Run with tools/test.sh. */
public class CoreTests {
    static int passed, failed;

    static void check(boolean ok, String what) {
        if (ok) passed++;
        else {
            failed++;
            System.out.println("FAIL: " + what);
        }
    }

    static final float W = 1600, H = 900;

    /** Draws nothing; the App records tap targets while drawing. */
    static final Painter NOP = new Painter() {
        public void rect(float x, float y, float w, float h, int c) {}
        public void circle(float x, float y, float r, int c) {}
        public void text(String s, float x, float y, float size, int c, float max) {}
        public void tile(int t, float x, float y, float s) {}
    };

    static class Host implements Platform {
        final File dir;
        String saved = "", answer = "";
        boolean exited;
        Host(File dir) { this.dir = dir; }
        public File saveDir() { return dir; }
        public void saveSettings(String t) { saved = t; }
        public void sound(String n, float v) {}
        public void askText(String t, String i, java.util.function.Consumer<String> done) { done.accept(answer); }
        public void background(Runnable r) { r.run(); }
        public void post(Runnable r) { r.run(); }
        public String localAddress() { return "127.0.0.1"; }
        public void exit() { exited = true; }
    }

    static boolean tap(App app, String label) {
        app.draw(NOP);
        for (App.Tap t : app.taps) {
            if (t.label.equals(label)) {
                app.pointerDown(0, t.x + t.w / 2, t.y + t.h / 2);
                app.pointerUp(0, t.x + t.w / 2, t.y + t.h / 2);
                return true;
            }
        }
        return false;
    }

    static float[] at(Settings s, ControlLayout.Id id) {
        ControlLayout.Button b = s.layout.get(id);
        return new float[] {b.cx(W, H), b.cy(H)};
    }

    static void press(App app, ControlLayout.Id id, int pointer) {
        float[] p = at(app.settings, id);
        app.pointerDown(pointer, p[0], p[1]);
    }

    static void release(App app, ControlLayout.Id id, int pointer) {
        float[] p = at(app.settings, id);
        app.pointerUp(pointer, p[0], p[1]);
    }

    static void run(App app, double seconds) {
        for (int i = 0; i < seconds * 60; i++) app.frame(1 / 60f);
    }

    /** A flat stone platform high in the air, with the player in the middle facing -z. */
    static void arena(Game g) {
        for (int x = 20; x <= 40; x++)
            for (int z = 20; z <= 40; z++) {
                g.world.set(x, 54, z, Blocks.STONE);
                for (int y = 55; y < 62; y++) g.world.set(x, y, z, Blocks.AIR);
            }
        g.player.x = 30.5;
        g.player.y = 55;
        g.player.z = 30.5;
        g.player.vx = g.player.vy = g.player.vz = 0;
        g.player.fallDistance = 0;
        g.player.yaw = 0;
        g.pitch = 0;
        g.mobs.clear();
    }

    public static void main(String[] args) throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("tvx").toFile();
        world();
        controls();
        menus(dir);
        gameplay();
        saves(dir);
        multiplayer();
        for (File f : dir.listFiles()) f.delete();
        dir.delete();
        System.out.println(passed + " passed, " + failed + " failed");
        System.exit(failed == 0 ? 0 : 1);
    }

    static void world() {
        World a = new World(42), b = new World(42);
        boolean same = true;
        Set<Integer> found = new HashSet<>();
        for (int x = 0; x < World.SX; x++)
            for (int y = 0; y < World.SY; y++)
                for (int z = 0; z < World.SZ; z++) {
                    same &= a.get(x, y, z) == b.get(x, y, z);
                    found.add(a.get(x, y, z));
                }
        check(same, "same seed gives same world");
        for (int block : new int[] {Blocks.WATER, Blocks.LOG, Blocks.COAL_ORE, Blocks.IRON_ORE, Blocks.DIAMOND_ORE, Blocks.DOOR}) {
            check(found.contains(block), "world contains block " + block);
        }
        EnumSet<Generator.Biome> biomes = EnumSet.noneOf(Generator.Biome.class);
        for (long seed = 1; seed < 8; seed++) {
            Generator g = new Generator(seed);
            for (int x = 0; x < World.SX; x += 2) for (int z = 0; z < World.SZ; z += 2) biomes.add(g.biome(x, z));
        }
        check(biomes.size() == Generator.Biome.values().length, "all biomes occur: " + biomes);
        a.set(5, 60, 5, Blocks.TORCH);
        check(a.torchLight(5, 60, 5) == 1f && a.torchLight(8, 60, 5) > 0.5f, "torch lights surroundings");
        a.set(5, 60, 5, Blocks.AIR);
        check(a.torchLight(8, 60, 5) == 0f, "removing torch removes light");
        FloatList solid = new FloatList(), water = new FloatList();
        Mesher.chunk(a, 3, 3, solid, water);
        check(solid.size > 0 && solid.size % (Mesher.STRIDE * 3) == 0, "mesh is whole triangles");

        // The point straight ahead of the camera must project to the screen centre.
        for (float[] look : new float[][] {{0, 0}, {1.2f, 0.5f}, {-2.5f, -0.9f}, {3f, 1.2f}}) {
            float[] m = Camera.viewProjection(1.7f, 1.2f, 100, 10, 20, 30, look[0], look[1]);
            double c = Math.cos(look[1]);
            double[] p = {10 + Math.sin(look[0]) * c * 5, 20 + Math.sin(look[1]) * 5, 30 - Math.cos(look[0]) * c * 5};
            double x = m[0] * p[0] + m[4] * p[1] + m[8] * p[2] + m[12];
            double y = m[1] * p[0] + m[5] * p[1] + m[9] * p[2] + m[13];
            double w = m[3] * p[0] + m[7] * p[1] + m[11] * p[2] + m[15];
            check(w > 4.9 && Math.abs(x / w) < 1e-4 && Math.abs(y / w) < 1e-4, "camera centred for yaw " + look[0]);
        }
    }

    static void controls() {
        for (float[] size : new float[][] {{1280, 720}, {2400, 1080}, {2048, 1536}, {800, 480}}) {
            Settings s = new Settings();
            List<ControlLayout.Button> all = s.layout.buttons;
            float w = size[0], h = size[1];
            float[] bar = ControlLayout.hotbar(w, h);
            for (int i = 0; i < all.size(); i++) {
                ControlLayout.Button a = all.get(i);
                float x = a.cx(w, h), y = a.cy(h), r = a.radius(h);
                check(x - r >= -0.5f && x + r <= w + 0.5f && y - r >= -0.5f && y + r <= h + 0.5f, a.key + " on screen " + w);
                check(!(x + r > bar[0] && x - r < bar[0] + bar[2] * 9 && y + r > bar[1]), a.key + " clear of hotbar " + w);
                for (int j = i + 1; j < all.size(); j++) {
                    ControlLayout.Button b = all.get(j);
                    double gap = Math.hypot(x - b.cx(w, h), y - b.cy(h)) - r - b.radius(h);
                    check(gap > -h * 0.02, a.key + " overlaps " + b.key + " at " + w + "x" + h + " by " + -gap);
                }
            }
        }
        Settings s = new Settings();
        TouchController t = new TouchController(s);
        t.resize(W, H);
        Game.Input in = new Game.Input();
        float[] stick = at(s, ControlLayout.Id.JOYSTICK), jump = at(s, ControlLayout.Id.JUMP);

        // Three fingers at once: move, jump and look.
        t.down(1, stick[0], stick[1]);
        t.move(1, stick[0], stick[1] - 300);
        t.down(2, jump[0], jump[1]);
        t.down(3, W * 0.6f, H * 0.3f);
        t.move(3, W * 0.6f + 100, H * 0.3f);
        t.fill(in, 0.016f);
        check(in.forward > 0.99f && Math.abs(in.strafe) < 0.01f, "joystick forward");
        check(in.jump, "jump while moving");
        check(t.takeLook(1f)[0] > 0, "third finger turns camera right");
        t.up(1, 0, 0);
        t.fill(in, 0.016f);
        check(in.forward == 0 && in.jump, "lifting one finger keeps the others");

        // Dragging from an action button also turns the camera.
        t.move(2, jump[0] - 50, jump[1] - 40);
        float[] look = t.takeLook(1f);
        check(look[0] < 0 && look[1] > 0, "drag on jump button moves camera");
        t.releaseAll();
        t.fill(in, 0.016f);
        check(!in.jump && !in.breaking, "cancel releases everything");

        // Smoothing applies the whole movement over several frames.
        t.down(4, W * 0.6f, H * 0.3f);
        t.move(4, W * 0.6f + 90, H * 0.3f);
        float first = t.takeLook(0.016f)[0], total = first;
        for (int i = 0; i < 100; i++) total += t.takeLook(0.016f)[0];
        check(first > 0 && first < total && Math.abs(total - 90 * 4f / H) < 1e-3, "smooth camera, nothing lost");
        t.up(4, 0, 0);

        t.down(5, W * 0.2f, H * 0.3f);
        t.move(5, W * 0.2f + 90, H * 0.3f);
        check(Math.abs(t.takeLook(1f)[0]) < 1e-4, "left side does not rotate camera");
        t.up(5, 0, 0);

        float[] bar = ControlLayout.hotbar(W, H);
        for (int i = 0; i < 9; i++) {
            t.down(6, bar[0] + (i + 0.5f) * bar[2], bar[1] + bar[2] / 2);
            check(t.tappedSlot == i, "hotbar slot " + i);
            t.up(6, 0, 0);
        }

        s.layout.get(ControlLayout.Id.JUMP).x = 0.7f;
        s.layout.get(ControlLayout.Id.JUMP).size = 0.2f;
        s.sensitivity = 2.2f;
        s.arabic = true;
        Settings r = Settings.parse(s.serialize());
        check(r.layout.get(ControlLayout.Id.JUMP).x == 0.7f && r.layout.get(ControlLayout.Id.JUMP).size == 0.2f
                && r.sensitivity == 2.2f && r.arabic, "settings round trip");
        check(Settings.parse("sensitivity=banana\nbutton.jump=1,2").sensitivity == 1f, "damaged settings fall back");
    }

    static void menus(File dir) {
        Host host = new Host(dir);
        App app = new App(host, "");
        app.resize(W, H);
        for (String label : new String[] {"Play Game", "Singleplayer", "Multiplayer", "Create New World", "Settings", "Controls", "Exit Game"}) {
            App fresh = new App(new Host(dir), "");
            fresh.resize(W, H);
            check(tap(fresh, label), "main menu has " + label);
        }
        tap(app, "Create New World");
        check(app.screen == App.Screen.CREATE, "create screen");
        check(tap(app, "Create"), "create button");
        check(app.screen == App.Screen.PLAY && app.game != null, "world starts");
        run(app, 1);

        Game g = app.game;
        arena(g);
        run(app, 0.3);
        press(app, ControlLayout.Id.JOYSTICK, 1);
        float[] stick = at(app.settings, ControlLayout.Id.JOYSTICK);
        app.pointerMove(1, stick[0], stick[1] - 300);
        run(app, 1);
        double walked = 30.5 - g.player.z;
        check(walked > 3.5 && walked < 5, "joystick walks " + walked);
        press(app, ControlLayout.Id.SPRINT, 2);
        release(app, ControlLayout.Id.SPRINT, 2);
        double z = g.player.z;
        run(app, 1);
        check(z - g.player.z > 5.5, "sprint is faster " + (z - g.player.z));
        release(app, ControlLayout.Id.JOYSTICK, 1);
        arena(g);
        press(app, ControlLayout.Id.SNEAK, 2);
        release(app, ControlLayout.Id.SNEAK, 2);
        press(app, ControlLayout.Id.JOYSTICK, 1);
        app.pointerMove(1, stick[0], stick[1] - 300);
        run(app, 1);
        check(g.sneaking && 30.5 - g.player.z < 2, "sneak is slower");
        run(app, 10);
        check(g.player.y == 55 && g.player.z > 19.5, "sneaking does not fall off the edge");
        release(app, ControlLayout.Id.JOYSTICK, 1);
        press(app, ControlLayout.Id.SNEAK, 2);
        release(app, ControlLayout.Id.SNEAK, 2);

        arena(g);
        run(app, 0.3);
        press(app, ControlLayout.Id.JUMP, 3);
        double top = 0;
        for (int i = 0; i < 30; i++) {
            app.frame(1 / 60f);
            top = Math.max(top, g.player.y - 55);
        }
        release(app, ControlLayout.Id.JUMP, 3);
        check(top > 1.0 && top < 1.7, "jump height " + top);
        run(app, 1);

        g.world.set(30, 56, 28, Blocks.DIRT);
        run(app, 0.1);
        press(app, ControlLayout.Id.BREAK, 4);
        run(app, 1.5);
        release(app, ControlLayout.Id.BREAK, 4);
        check(g.world.get(30, 56, 28) == Blocks.AIR, "break button mines");
        check(g.inv.total(Blocks.DIRT) == 1, "mined block is collected");

        g.world.set(30, 56, 27, Blocks.STONE);
        for (int i = 0; i < 9; i++) if (g.inv.id[i] == Blocks.DIRT) g.inv.selected = i;
        run(app, 0.1);
        press(app, ControlLayout.Id.PLACE, 5);
        app.frame(1 / 60f);
        release(app, ControlLayout.Id.PLACE, 5);
        check(g.world.get(30, 56, 28) == Blocks.DIRT && g.inv.total(Blocks.DIRT) == 0, "place button places");

        arena(g);
        g.world.set(30, 55, 28, Blocks.DOOR);
        g.world.set(30, 56, 28, Blocks.DOOR);
        run(app, 0.1);
        press(app, ControlLayout.Id.INTERACT, 6);
        app.frame(1 / 60f);
        release(app, ControlLayout.Id.INTERACT, 6);
        check(g.world.get(30, 55, 28) == Blocks.DOOR_OPEN && g.world.get(30, 56, 28) == Blocks.DOOR_OPEN, "interact opens door");

        arena(g);
        g.world.set(30, 56, 28, Blocks.TABLE);
        g.spawn(Mob.Type.VILLAGER, 31, 30).y = 55;
        run(app, 0.1);
        press(app, ControlLayout.Id.INTERACT, 6);
        app.frame(1 / 60f);
        release(app, ControlLayout.Id.INTERACT, 6);
        check(app.screen == App.Screen.CRAFTING, "interact opens crafting table");
        app.back();

        arena(g);
        Mob pig = g.spawn(Mob.Type.PIG, 30, 28);
        pig.y = 55;
        g.pitch = -0.4f;
        press(app, ControlLayout.Id.ATTACK, 7);
        app.frame(1 / 60f);
        release(app, ControlLayout.Id.ATTACK, 7);
        check(pig.health < pig.maxHealth, "attack button hurts mob");

        float[] bar = ControlLayout.hotbar(W, H);
        app.pointerDown(8, bar[0] + 4.5f * bar[2], bar[1] + 5);
        app.frame(1 / 60f);
        app.pointerUp(8, 0, 0);
        check(g.inv.selected == 4, "hotbar selects slot");

        float yaw = g.player.yaw;
        app.pointerDown(9, W * 0.65f, H * 0.3f);
        app.pointerMove(9, W * 0.65f + 200, H * 0.3f);
        run(app, 0.5);
        app.pointerUp(9, 0, 0);
        check(g.player.yaw > yaw + 0.5f, "swipe rotates camera");

        host.answer = "hello";
        press(app, ControlLayout.Id.CHAT, 1);
        release(app, ControlLayout.Id.CHAT, 1);
        app.frame(1 / 60f);
        check(app.screen == App.Screen.PLAY, "chat keeps playing");

        press(app, ControlLayout.Id.PROFILE, 1);
        release(app, ControlLayout.Id.PROFILE, 1);
        app.frame(1 / 60f);
        check(app.screen == App.Screen.PROFILE && tap(app, "Close"), "profile button");

        press(app, ControlLayout.Id.INVENTORY, 1);
        release(app, ControlLayout.Id.INVENTORY, 1);
        app.frame(1 / 60f);
        check(app.screen == App.Screen.INVENTORY, "inventory button");
        check(tap(app, "Crafting") && app.screen == App.Screen.CRAFTING, "inventory to crafting");
        g.inv.add(Blocks.LOG, 1);
        check(tap(app, "Make 1"), "craft row");
        check(g.inv.total(Blocks.PLANKS) >= 4 || g.inv.total(Items.COAL) > 0, "crafting produced output");
        tap(app, "Close");

        press(app, ControlLayout.Id.PAUSE, 1);
        release(app, ControlLayout.Id.PAUSE, 1);
        app.frame(1 / 60f);
        check(app.screen == App.Screen.PAUSE, "pause button");
        double time = g.time;
        run(app, 1);
        check(g.time == time, "singleplayer pause stops time");
        check(tap(app, "Settings") && app.screen == App.Screen.SETTINGS, "pause to settings");
        float before = app.settings.sensitivity;
        check(tap(app, "Camera +") && app.settings.sensitivity > before, "sensitivity adjustable");
        check(tap(app, "Done") && app.screen == App.Screen.PAUSE, "settings returns to pause");
        check(tap(app, "Controls") && app.screen == App.Screen.CONTROLS, "controls editor");
        app.draw(NOP);
        float[] j = at(app.settings, ControlLayout.Id.JUMP);
        app.pointerDown(1, j[0], j[1]);
        app.pointerMove(1, W * 0.7f, H * 0.3f);
        app.pointerUp(1, W * 0.7f, H * 0.3f);
        check(Math.abs(app.settings.layout.get(ControlLayout.Id.JUMP).x - 0.7f) < 0.001f, "button can be dragged");
        float size = app.settings.layout.get(ControlLayout.Id.JUMP).size;
        check(tap(app, "Bigger") && app.settings.layout.get(ControlLayout.Id.JUMP).size > size, "button can be resized");
        check(Settings.parse(host.saved).layout.get(ControlLayout.Id.JUMP).size > size, "layout is saved");
        tap(app, "Reset layout");
        tap(app, "Done");
        check(tap(app, "Resume Game") && app.screen == App.Screen.PLAY, "resume");
        app.back();
        check(tap(app, "Save and Quit") && app.screen == App.Screen.MAIN && app.game == null, "save and quit");
        check(app.worlds().size() == 1, "world file exists");
        check(tap(app, "Play Game") && app.screen == App.Screen.PLAY, "play continues last world");
        app.back();
        tap(app, "Exit Game");
        check(host.exited, "exit game");
    }

    static void gameplay() {
        Game g = new Game(7, false);
        arena(g);
        Game.Input idle = new Game.Input();
        g.player.y = 61;
        for (int i = 0; i < 120; i++) g.tick(1 / 60.0, idle);
        check(g.player.health < 20, "fall damage");

        g.respawn();
        arena(g);
        g.time = Game.DAY_LENGTH * 0.7;
        Mob z = g.spawn(Mob.Type.ZOMBIE, 30, 24);
        z.y = 55;
        for (int i = 0; i < 360; i++) g.tick(1 / 60.0, idle);
        check(g.player.health < 20, "zombie chases and attacks");

        g.respawn();
        arena(g);
        Mob v = g.spawn(Mob.Type.VILLAGER, 30, 25);
        v.y = 55;
        Mob z2 = g.spawn(Mob.Type.ZOMBIE, 30, 22);
        z2.y = 55;
        g.player.x = 38;
        for (int i = 0; i < 30; i++) g.tick(1 / 60.0, idle);
        check(v.state == Mob.State.FLEE, "villager flees zombie");

        g.respawn();
        g.inv.add(Blocks.LOG, 2);
        check(g.craft(Recipes.ALL.get(0)) && g.inv.total(Blocks.PLANKS) == 4, "log to planks");
        Recipes.Recipe pick = null;
        for (Recipes.Recipe r : Recipes.ALL) if (r.out == Items.TOOL_BASE) pick = r;
        arena(g);
        g.inv.add(Blocks.PLANKS, 8);
        g.inv.add(Items.STICK, 4);
        check(!g.craft(pick), "pickaxe needs a table");
        g.world.set(31, 55, 30, Blocks.TABLE);
        check(g.craft(pick), "pickaxe at table");

        g.inv.add(Items.ARMOR_BASE + 31, 1);
        for (int i = 0; i < Inventory.SIZE; i++) if (g.inv.id[i] == Items.ARMOR_BASE + 31) g.inv.equip(i);
        check(g.inv.armorPoints() == 6, "armor equips");

        arena(g);
        g.world.set(30, 56, 28, Blocks.ALTAR);
        g.tick(1 / 60.0, idle);
        check(g.interact() == Game.Use.SUMMON && g.mobs.stream().anyMatch(m -> m.type == Mob.Type.TITAN), "altar summons boss");

        g.hunger = 5;
        g.inv.selected = 0;
        g.inv.id[0] = Items.BREAD;
        g.inv.count[0] = 1;
        check(g.eat() && g.hunger == 10 && g.inv.count[0] == 0, "eating restores hunger");

        Game long1 = new Game(3, false);
        long1.time = Game.DAY_LENGTH * 0.6;
        for (int i = 0; i < 20000; i++) {
            long1.tick(0.05, idle);
            if (long1.player.dead()) long1.respawn();
        }
        check(long1.mobs.size() < 40, "long run is stable, mobs capped: " + long1.mobs.size());
    }

    static void saves(File dir) throws Exception {
        Game g = new Game(99, false);
        g.world.set(10, 50, 10, Blocks.BRICK);
        g.inv.add(Items.DIAMOND, 70);
        g.xp = 40;
        File f = new File(dir, "s.bin");
        SaveIO.save(g, f);
        SaveIO.save(g, f);
        Game r = SaveIO.load(f);
        check(r.world.get(10, 50, 10) == Blocks.BRICK && r.inv.total(Items.DIAMOND) == 70 && r.xp == 40, "save round trip");
        f.delete();
    }

    static void multiplayer() throws Exception {
        Game server = new Game(5, false);
        server.world.set(10, 50, 10, Blocks.BRICK);
        List<String> chatA = Collections.synchronizedList(new ArrayList<>()), chatB = Collections.synchronizedList(new ArrayList<>());
        Net host = Net.host(server, "host", 25999, chatA::add);
        Net[] joined = new Net[1];
        Thread t = new Thread(() -> {
            try {
                joined[0] = Net.join("127.0.0.1", 25999, "guest", chatB::add);
            } catch (Exception e) {
                e.printStackTrace();
            }
        });
        t.start();
        for (int i = 0; i < 300 && t.isAlive(); i++) {
            host.update(0.2f);
            Thread.sleep(10);
        }
        Net client = joined[0];
        check(client != null, "client joins");
        if (client == null) return;
        Game g = client.game();
        check(g.world.seed == 5 && g.world.get(10, 50, 10) == Blocks.BRICK, "client gets world and edits");
        pump(host, client);
        check(server.peers.size() == 1 && g.peers.size() == 1, "players see each other");
        check(g.mobs.size() == server.mobs.size() && !g.mobs.isEmpty(), "mobs are synchronised");
        client.sendBlock(World.index(11, 50, 10), Blocks.GLASS);
        host.sendBlock(World.index(12, 50, 10), Blocks.PLANKS);
        server.world.set(12, 50, 10, Blocks.PLANKS);
        client.sendChat("hi");
        pump(host, client);
        check(server.world.get(11, 50, 10) == Blocks.GLASS, "client edit reaches host");
        check(g.world.get(12, 50, 10) == Blocks.PLANKS, "host edit reaches client");
        check(chatA.contains("guest: hi"), "chat arrives");
        Mob victim = server.mobs.get(0);
        Game.Peer p = server.peers.get(0);
        p.x = g.player.x = victim.x;
        p.y = g.player.y = victim.y;
        p.z = g.player.z = victim.z;
        pump(host, client);
        g.hooks.hitMob(victim.id, 3);
        pump(host, client);
        check(victim.health < victim.maxHealth, "client can attack");
        client.close();
        pump(host, host);
        check(server.peers.isEmpty(), "leaving removes the player");
        host.close();
    }

    static void pump(Net a, Net b) throws InterruptedException {
        for (int i = 0; i < 30; i++) {
            a.update(0.11f);
            b.update(0.11f);
            Thread.sleep(10);
        }
    }
}
