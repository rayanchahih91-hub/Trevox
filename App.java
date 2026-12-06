package com.terravox.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The whole application: screens, HUD and game loop. The platform calls frame(), draw()
 * and the pointer methods, all from one thread at a time.
 */
public final class App implements Game.Listener {
    public enum Screen { MAIN, WORLDS, CREATE, MULTIPLAYER, SETTINGS, CONTROLS, PLAY, PAUSE, INVENTORY, CRAFTING, PROFILE, DEAD }

    /** A tappable rectangle created by the last draw. */
    public static final class Tap {
        public final String label;
        public final float x, y, w, h;
        final Runnable run;
        Tap(String label, float x, float y, float w, float h, Runnable run) {
            this.label = label;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.run = run;
        }
        boolean contains(float px, float py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    private static final int WHITE = 0xFFFFFFFF, PANEL = 0xE6202428, BUTTON = 0xFF6E6E6E,
            EDGE = 0xFF1A1A1A, HILITE = 0xFFB8B8B8, GREEN = 0xFF4E9A3A, RED = 0xFF9A3A3A, YELLOW = 0xFFFFE14D;

    private final Platform platform;
    public final Settings settings;
    public final TouchController touch;
    public Screen screen = Screen.MAIN;
    public Game game;
    private Net net;
    private String worldName = "";
    private float width = 1, height = 1;

    public final List<Tap> taps = new ArrayList<>();
    private final List<String[]> chat = new ArrayList<>();
    private final List<Float> chatAge = new ArrayList<>();
    private final Game.Input input = new Game.Input();
    private Screen backFromOptions = Screen.MAIN;
    private float autosave, nameTimer;
    private String status = "";
    private String address = "";
    private boolean connecting;

    private String newName = "World1", newSeed = "";
    private boolean newCreative, hostNext;
    private int selectedSlot = -1, page;
    private int pressedPointer = -1;
    private Tap pressed;
    private ControlLayout.Button editing;
    private int editPointer = -1;

    public App(Platform platform, String savedSettings) {
        this.platform = platform;
        this.settings = Settings.parse(savedSettings);
        this.touch = new TouchController(settings);
    }

    private String t(String en, String ar) { return settings.arabic ? ar : en; }

    public void resize(float w, float h) {
        width = Math.max(1, w);
        height = Math.max(1, h);
        touch.resize(width, height);
    }

    private void go(Screen s) {
        screen = s;
        selectedSlot = -1;
        page = 0;
        editing = null;
        editPointer = -1;
        pressed = null;
        pressedPointer = -1;
        taps.clear(); // stale buttons from the old screen must not react
        touch.releaseAll();
    }

    private void persist() { platform.saveSettings(settings.serialize()); }

    // ---------------------------------------------------------------- worlds

    private File worldFile(String name) { return new File(platform.saveDir(), name + ".tvx"); }

    public List<String> worlds() {
        List<String> names = new ArrayList<>();
        String[] files = platform.saveDir().list();
        if (files != null) {
            java.util.Arrays.sort(files);
            for (String f : files) if (f.endsWith(".tvx")) names.add(f.substring(0, f.length() - 4));
        }
        return names;
    }

    private void start(Game g, String name) {
        game = g;
        g.listener = this;
        worldName = name;
        chat.clear();
        chatAge.clear();
        autosave = 0;
        if (!name.isEmpty()) {
            settings.lastWorld = name;
            persist();
        }
        go(Screen.PLAY);
    }

    private void createWorld() {
        long seed;
        if (newSeed.isEmpty()) seed = System.nanoTime();
        else {
            try {
                seed = Long.parseLong(newSeed);
            } catch (NumberFormatException e) {
                seed = newSeed.hashCode();
            }
        }
        String name = newName;
        for (int i = 2; worldFile(name).exists(); i++) name = newName + "-" + i;
        start(new Game(seed, newCreative), name);
        save();
        if (hostNext) platform.post(this::host);
    }

    private void loadWorld(String name) {
        try {
            start(SaveIO.load(worldFile(name)), name);
            if (hostNext) platform.post(this::host);
        } catch (IOException | RuntimeException e) {
            status = t("Could not load this world", "تعذر تحميل العالم");
        }
    }

    /** Saves the local world. Clients of a multiplayer game have nothing to save. */
    public void save() {
        if (game == null || worldName.isEmpty()) return;
        try {
            SaveIO.save(game, worldFile(worldName));
        } catch (IOException e) {
            message("Save failed!", "فشل الحفظ!");
        }
    }

    private void quitWorld() {
        save();
        closeNet();
        game = null;
        worldName = "";
        go(Screen.MAIN);
    }

    private void closeNet() {
        if (net != null) net.close();
        net = null;
    }

    private void host() {
        if (game == null) return;
        try {
            net = Net.host(game, settings.playerName, Net.PORT, this::chatLine);
            chatLine(t("Hosting on ", "الاستضافة على ") + platform.localAddress());
        } catch (IOException e) {
            chatLine(t("Could not host: ", "تعذرت الاستضافة: ") + e.getMessage());
        }
    }

    private void join(String address) {
        if (connecting) return;
        connecting = true;
        status = t("Connecting...", "جار الاتصال...");
        settings.lastAddress = address;
        persist();
        platform.background(() -> {
            try {
                Net n = Net.join(address, Net.PORT, settings.playerName, this::chatLine);
                platform.post(() -> {
                    connecting = false;
                    if (screen != Screen.MULTIPLAYER) { // user left while waiting
                        n.close();
                        return;
                    }
                    net = n;
                    start(n.game(), "");
                });
            } catch (IOException | RuntimeException e) {
                platform.post(() -> {
                    connecting = false;
                    status = t("Connection failed", "فشل الاتصال");
                });
            }
        });
    }

    // ---------------------------------------------------------------- events

    @Override
    public void sound(String name) { platform.sound(name, settings.volume); }

    @Override
    public void message(String en, String ar) { chatLine(t(en, ar)); }

    @Override
    public void blockChanged(int index, int block) {
        if (net != null) net.sendBlock(index, block);
    }

    private void chatLine(String s) {
        chat.add(new String[] {s});
        chatAge.add(0f);
        if (chat.size() > 6) {
            chat.remove(0);
            chatAge.remove(0);
        }
    }

    /** The Android back key. */
    public void back() {
        switch (screen) {
            case MAIN: platform.exit(); break;
            case PLAY: go(Screen.PAUSE); break;
            case PAUSE: case INVENTORY: case CRAFTING: case PROFILE: go(Screen.PLAY); break;
            case SETTINGS: case CONTROLS: persist(); go(backFromOptions); break;
            case DEAD: break;
            default: go(Screen.MAIN);
        }
    }

    /** Called when the app is sent to the background. */
    public void suspend() {
        save();
        persist();
        touch.releaseAll();
        if (screen == Screen.PLAY) go(Screen.PAUSE);
    }

    public void frame(float dt) {
        dt = Math.min(dt, 0.1f);
        for (int i = 0; i < chatAge.size(); i++) chatAge.set(i, chatAge.get(i) + dt);
        if (game == null) return;
        boolean paused = net == null && (screen == Screen.PAUSE || screen == Screen.SETTINGS || screen == Screen.CONTROLS);
        input.forward = input.strafe = 0;
        input.jump = input.sneak = input.sprint = input.breaking = false;
        if (screen == Screen.PLAY) {
            float[] look = touch.takeLook(dt);
            game.look(look[0], look[1]);
            if (touch.tappedSlot >= 0) {
                game.inv.selected = touch.tappedSlot;
                touch.tappedSlot = -1;
                nameTimer = 2;
            }
            touch.fill(input, dt);
        }
        if (!paused) game.tick(dt, input);
        TouchController.Action a;
        while (screen == Screen.PLAY && (a = touch.poll()) != null) perform(a);
        if (net != null) {
            net.update(dt);
            if (!net.connected()) {
                closeNet();
                game = null;
                status = t("Disconnected from host", "انقطع الاتصال بالمضيف");
                go(Screen.MULTIPLAYER);
                return;
            }
        }
        nameTimer -= dt;
        if (game.player.dead() && screen != Screen.DEAD) go(Screen.DEAD);
        autosave += dt;
        if (autosave > 60) {
            autosave = 0;
            save();
        }
    }

    private void perform(TouchController.Action a) {
        switch (a) {
            case ATTACK: game.attack(); break;
            case PLACE: game.place(); break;
            case INTERACT: if (game.interact() == Game.Use.CRAFTING) go(Screen.CRAFTING); break;
            case INVENTORY: go(Screen.INVENTORY); break;
            case PAUSE: save(); go(Screen.PAUSE); break;
            case PROFILE: go(Screen.PROFILE); break;
            case CHAT:
                touch.releaseAll();
                platform.askText(t("Chat message", "رسالة"), "", s -> {
                    if (s.trim().isEmpty()) return;
                    if (net != null) net.sendChat(s.trim());
                    else chatLine(settings.playerName + ": " + s.trim());
                });
                break;
            default: break;
        }
    }

    // ---------------------------------------------------------------- pointers

    public void pointerDown(int id, float x, float y) {
        if (screen == Screen.PLAY) {
            touch.down(id, x, y);
            return;
        }
        if (pressedPointer >= 0 || editPointer >= 0) return;
        for (int i = taps.size() - 1; i >= 0; i--) {
            if (taps.get(i).contains(x, y)) {
                pressed = taps.get(i);
                pressedPointer = id;
                return;
            }
        }
        if (screen == Screen.CONTROLS) {
            ControlLayout.Button b = settings.layout.hit(x, y, width, height);
            if (b != null) {
                editing = b;
                editPointer = id;
            }
        }
    }

    public void pointerMove(int id, float x, float y) {
        if (screen == Screen.PLAY) {
            touch.move(id, x, y);
        } else if (screen == Screen.CONTROLS && id == editPointer && editing != null) {
            editing.x = Settings.clamp(x / width, 0, 1);
            editing.y = Settings.clamp(y / height, 0, 1);
        }
    }

    public void pointerUp(int id, float x, float y) {
        if (screen == Screen.PLAY) {
            touch.up(id, x, y);
            return;
        }
        if (id == editPointer) {
            editPointer = -1;
            persist();
        }
        if (id == pressedPointer) {
            Tap tap = pressed;
            pressed = null;
            pressedPointer = -1;
            if (tap != null && tap.contains(x, y)) {
                sound("click");
                tap.run.run();
            }
        }
    }

    public void pointerCancel() {
        touch.releaseAll();
        pressed = null;
        pressedPointer = editPointer = -1;
    }

    // ---------------------------------------------------------------- drawing

    private void button(Painter p, String label, float cx, float cy, float w, float h, int color, Runnable run) {
        float x = cx - w / 2, y = cy - h / 2, e = Math.max(2, height * 0.005f);
        boolean down = pressed != null && pressed.label.equals(label) && pressed.contains(cx, cy);
        p.rect(x, y, w, h, EDGE);
        p.rect(x + e, y + e, w - 2 * e, h - 2 * e, down ? HILITE : color);
        p.rect(x + e, y + e, w - 2 * e, e, 0x66FFFFFF);
        p.text(label, cx, cy, Math.min(h * 0.46f, height * 0.05f), WHITE, w * 0.92f);
        taps.add(new Tap(label, x, y, w, h, run));
    }

    private void menuButton(Painter p, int row, String label, Runnable run) {
        button(p, label, width / 2, height * (0.25f + row * 0.103f), Math.min(width * 0.5f, height * 0.95f), height * 0.088f, BUTTON, run);
    }

    private void title(Painter p, String s) { p.text(s, width / 2, height * 0.11f, height * 0.085f, WHITE, width * 0.9f); }

    private void backdrop(Painter p) {
        if (game != null) {
            p.rect(0, 0, width, height, 0xB0000000);
            return;
        }
        float s = height / 8;
        for (float x = 0; x < width; x += s) {
            for (float y = 0; y < height; y += s) p.tile(y < s ? Atlas.GRASS_SIDE : Atlas.DIRT, x, y, s);
        }
        p.rect(0, 0, width, height, 0x99000000);
    }

    private void options(Screen s) {
        if (screen != Screen.SETTINGS && screen != Screen.CONTROLS) backFromOptions = screen;
        go(s);
    }

    public void draw(Painter p) {
        taps.clear();
        if (screen == Screen.PLAY) {
            hud(p);
            return;
        }
        if (screen == Screen.CONTROLS) {
            controlsEditor(p);
            return;
        }
        backdrop(p);
        switch (screen) {
            case MAIN: mainMenu(p); break;
            case WORLDS: worldList(p); break;
            case CREATE: createScreen(p); break;
            case MULTIPLAYER: multiplayer(p); break;
            case SETTINGS: settingsScreen(p); break;
            case PAUSE: pause(p); break;
            case INVENTORY: inventory(p); break;
            case CRAFTING: crafting(p); break;
            case PROFILE: profile(p); break;
            case DEAD:
                title(p, t("You died", "لقد مت"));
                menuButton(p, 2, t("Respawn", "العودة للحياة"), () -> {
                    game.respawn();
                    go(Screen.PLAY);
                });
                menuButton(p, 3, t("Save and Quit", "حفظ وخروج"), () -> {
                    game.respawn();
                    quitWorld();
                });
                break;
            default: break;
        }
    }

    private void mainMenu(Painter p) {
        title(p, "TERRAVOX");
        menuButton(p, 0, t("Play Game", "ابدأ اللعب"), () -> {
            hostNext = false;
            if (!settings.lastWorld.isEmpty() && worldFile(settings.lastWorld).exists()) loadWorld(settings.lastWorld);
            else go(Screen.CREATE);
        });
        menuButton(p, 1, t("Singleplayer", "لعب فردي"), () -> {
            hostNext = false;
            status = "";
            go(Screen.WORLDS);
        });
        menuButton(p, 2, t("Multiplayer", "لعب جماعي"), () -> {
            status = "";
            address = platform.localAddress();
            go(Screen.MULTIPLAYER);
        });
        menuButton(p, 3, t("Create New World", "إنشاء عالم جديد"), () -> {
            hostNext = false;
            go(Screen.CREATE);
        });
        menuButton(p, 4, t("Settings", "الإعدادات"), () -> options(Screen.SETTINGS));
        menuButton(p, 5, t("Controls", "التحكم"), () -> options(Screen.CONTROLS));
        menuButton(p, 6, t("Exit Game", "خروج من اللعبة"), platform::exit);
    }

    private void worldList(Painter p) {
        title(p, hostNext ? t("Choose a world to host", "اختر عالما للاستضافة") : t("Singleplayer", "لعب فردي"));
        List<String> names = worlds();
        int pages = Math.max(1, (names.size() + 3) / 4);
        page = Math.min(page, pages - 1);
        for (int i = 0; i < 4 && page * 4 + i < names.size(); i++) {
            String name = names.get(page * 4 + i);
            float y = height * (0.26f + i * 0.11f);
            button(p, name, width * 0.45f, y, width * 0.46f, height * 0.09f, GREEN, () -> loadWorld(name));
            button(p, t("Delete ", "حذف ") + (i + 1), width * 0.76f, y, width * 0.13f, height * 0.09f, RED,
                    () -> platform.askText(t("Type DELETE to remove ", "اكتب DELETE لحذف ") + name, "", s -> {
                        if (s.trim().equalsIgnoreCase("DELETE") && !worldFile(name).delete()) {
                            status = t("Delete failed", "فشل الحذف");
                        }
                    }));
        }
        if (names.isEmpty()) p.text(t("No worlds yet", "لا توجد عوالم بعد"), width / 2, height * 0.4f, height * 0.05f, WHITE, width);
        p.text(status, width / 2, height * 0.7f, height * 0.04f, YELLOW, width);
        if (pages > 1) button(p, t("Next page", "الصفحة التالية"), width * 0.82f, height * 0.88f, width * 0.2f, height * 0.09f, BUTTON, () -> page = (page + 1) % pages);
        button(p, t("Create New World", "إنشاء عالم جديد"), width / 2, height * 0.77f, width * 0.45f, height * 0.09f, BUTTON, () -> go(Screen.CREATE));
        button(p, t("Back", "رجوع"), width / 2, height * 0.88f, width * 0.25f, height * 0.09f, BUTTON, () -> go(Screen.MAIN));
    }

    private void createScreen(Painter p) {
        title(p, t("Create New World", "إنشاء عالم جديد"));
        menuButton(p, 0, t("Name: ", "الاسم: ") + newName, () -> platform.askText(t("World name", "اسم العالم"), newName, s -> {
            String clean = s.replaceAll("[^\\p{L}\\p{N} _-]", "").trim();
            if (!clean.isEmpty()) newName = clean.substring(0, Math.min(24, clean.length()));
        }));
        menuButton(p, 1, t("Mode: ", "النمط: ") + (newCreative ? t("Creative", "إبداعي") : t("Survival", "بقاء")), () -> newCreative = !newCreative);
        menuButton(p, 2, t("Seed: ", "البذرة: ") + (newSeed.isEmpty() ? t("random", "عشوائية") : newSeed),
                () -> platform.askText(t("Seed (empty = random)", "البذرة"), newSeed, s -> newSeed = s.trim()));
        menuButton(p, 4, t("Create", "إنشاء"), this::createWorld);
        menuButton(p, 5, t("Back", "رجوع"), () -> go(Screen.MAIN));
    }

    private void multiplayer(Painter p) {
        title(p, t("Multiplayer (same Wi-Fi)", "لعب جماعي (نفس الشبكة)"));
        menuButton(p, 0, t("Your name: ", "اسمك: ") + settings.playerName, this::rename);
        menuButton(p, 1, t("Host a World", "استضافة عالم"), () -> {
            hostNext = true;
            status = "";
            go(Screen.WORLDS);
        });
        menuButton(p, 2, t("Join by IP address", "انضمام بعنوان IP"),
                () -> platform.askText(t("Host IP address", "عنوان المضيف"), settings.lastAddress, s -> join(s.trim())));
        p.text(t("This device: ", "هذا الجهاز: ") + address, width / 2, height * 0.58f, height * 0.04f, WHITE, width);
        p.text(status, width / 2, height * 0.66f, height * 0.045f, YELLOW, width);
        menuButton(p, 5, t("Back", "رجوع"), () -> go(Screen.MAIN));
    }

    private void rename() {
        platform.askText(t("Player name", "اسم اللاعب"), settings.playerName, s -> {
            if (!s.trim().isEmpty()) settings.playerName = s.trim().substring(0, Math.min(16, s.trim().length()));
            persist();
        });
    }

    private void stepper(Painter p, int row, String key, String label, Runnable less, Runnable more) {
        float y = height * (0.25f + row * 0.103f), h = height * 0.088f;
        p.text(label, width / 2, y, height * 0.045f, WHITE, width * 0.4f);
        button(p, key + " -", width * 0.26f, y, width * 0.12f, h, BUTTON, () -> { less.run(); persist(); });
        button(p, key + " +", width * 0.74f, y, width * 0.12f, h, BUTTON, () -> { more.run(); persist(); });
    }

    private void settingsScreen(Painter p) {
        title(p, t("Settings", "الإعدادات"));
        Settings s = settings;
        stepper(p, 0, t("View", "الرؤية"), t("Render distance: ", "مدى الرؤية: ") + s.renderDistance,
                () -> s.renderDistance = Math.max(2, s.renderDistance - 1), () -> s.renderDistance = Math.min(6, s.renderDistance + 1));
        stepper(p, 1, t("Camera", "الكاميرا"), t("Camera sensitivity: ", "حساسية الكاميرا: ") + Math.round(s.sensitivity * 100) + "%",
                () -> s.sensitivity = Math.max(0.2f, s.sensitivity - 0.2f), () -> s.sensitivity = Math.min(3, s.sensitivity + 0.2f));
        stepper(p, 2, t("Sound", "الصوت"), t("Sound volume: ", "مستوى الصوت: ") + Math.round(s.volume * 100) + "%",
                () -> s.volume = Math.max(0, s.volume - 0.2f), () -> s.volume = Math.min(1, s.volume + 0.2f));
        stepper(p, 3, t("Alpha", "الشفافية"), t("Button opacity: ", "وضوح الأزرار: ") + Math.round(s.opacity * 100) + "%",
                () -> s.opacity = Math.max(0.2f, s.opacity - 0.1f), () -> s.opacity = Math.min(1, s.opacity + 0.1f));
        menuButton(p, 4, "Language / اللغة: " + (s.arabic ? "العربية" : "English"), () -> { s.arabic = !s.arabic; persist(); });
        menuButton(p, 5, t("Button labels: ", "أسماء الأزرار: ") + (s.labels ? t("On", "مفعلة") : t("Off", "متوقفة")), () -> { s.labels = !s.labels; persist(); });
        menuButton(p, 6, t("Done", "تم"), this::back);
    }

    private void controlsEditor(Painter p) {
        p.rect(0, 0, width, height, game == null ? 0xFF2B3A4A : 0x99000000);
        hotbarDraw(p);
        for (ControlLayout.Button b : settings.layout.buttons) {
            control(p, b, b == editing);
        }
        p.text(t("Drag a button to move it. Tap one, then resize.", "اسحب الزر لتحريكه، ثم غير حجمه"), width / 2, height * 0.22f, height * 0.045f, WHITE, width * 0.9f);
        if (editing != null) {
            p.text((settings.arabic ? editing.ar : editing.en) + "  " + Math.round(editing.size * 100), width / 2, height * 0.31f, height * 0.045f, YELLOW, width);
            button(p, t("Smaller", "أصغر"), width * 0.4f, height * 0.4f, width * 0.16f, height * 0.09f, BUTTON,
                    () -> { editing.size = Math.max(0.07f, editing.size - 0.01f); persist(); });
            button(p, t("Bigger", "أكبر"), width * 0.6f, height * 0.4f, width * 0.16f, height * 0.09f, BUTTON,
                    () -> { editing.size = Math.min(0.5f, editing.size + 0.01f); persist(); });
        }
        button(p, t("Reset layout", "إعادة الضبط"), width * 0.4f, height * 0.53f, width * 0.18f, height * 0.09f, RED,
                () -> { settings.layout.reset(); persist(); });
        button(p, t("Done", "تم"), width * 0.6f, height * 0.53f, width * 0.18f, height * 0.09f, GREEN, this::back);
    }

    private void pause(Painter p) {
        title(p, t("Pause Menu", "القائمة"));
        menuButton(p, 0, t("Resume Game", "متابعة اللعب"), () -> go(Screen.PLAY));
        menuButton(p, 1, t("Inventory", "المخزون"), () -> go(Screen.INVENTORY));
        menuButton(p, 2, t("Crafting", "الصناعة"), () -> go(Screen.CRAFTING));
        menuButton(p, 3, t("Settings", "الإعدادات"), () -> options(Screen.SETTINGS));
        menuButton(p, 4, t("Controls", "التحكم"), () -> options(Screen.CONTROLS));
        menuButton(p, 5, t("Save and Quit", "حفظ وخروج"), this::quitWorld);
        menuButton(p, 6, t("Exit Game", "خروج من اللعبة"), () -> {
            quitWorld();
            platform.exit();
        });
    }

    private void slot(Painter p, int id, int count, float x, float y, float s, boolean selected) {
        p.rect(x, y, s, s, selected ? WHITE : EDGE);
        float e = s * 0.07f;
        p.rect(x + e, y + e, s - 2 * e, s - 2 * e, 0xFF55585C);
        if (id != 0 && count > 0) {
            Icons.item(p, id, x + s * 0.18f, y + s * 0.16f, s * 0.64f);
            if (count > 1) p.text("" + count, x + s * 0.68f, y + s * 0.76f, s * 0.32f, WHITE, s);
        }
    }

    private void inventory(Painter p) {
        Inventory inv = game.inv;
        title(p, t("Inventory", "المخزون"));
        float s = Math.min(height * 0.115f, width * 0.07f), left = width / 2 - s * 4.5f;
        for (int i = 0; i < Inventory.SIZE; i++) {
            int row = i < 9 ? 3 : i / 9 - 1;
            float x = left + (i % 9) * s, y = height * 0.34f + row * s + (i < 9 ? s * 0.25f : 0);
            slot(p, inv.id[i], inv.count[i], x, y, s, i == selectedSlot);
            int index = i;
            taps.add(new Tap("slot" + i, x, y, s, s, () -> {
                if (selectedSlot < 0) {
                    if (inv.count[index] > 0) selectedSlot = index;
                } else {
                    inv.swap(selectedSlot, index);
                    selectedSlot = -1;
                }
            }));
        }
        for (int i = 0; i < 4; i++) {
            float x = left + i * s, y = height * 0.19f;
            slot(p, inv.armor[i], 1, x, y, s, false);
            if (inv.armor[i] == 0) Icons.draw(p, new String[][] {Icons.HELMET, Icons.ARMOR, Icons.LEGS, Icons.BOOTS}[i], x + s * 0.2f, y + s * 0.2f, s * 0.6f, 0x44FFFFFF);
            int piece = i;
            taps.add(new Tap("armor" + i, x, y, s, s, () -> {
                if (inv.armor[piece] != 0 && inv.add(inv.armor[piece], 1) == 0) inv.armor[piece] = 0;
            }));
        }
        if (selectedSlot >= 0 && inv.count[selectedSlot] > 0) {
            Items.Item it = Items.get(inv.id[selectedSlot]);
            p.text(it.name(settings.arabic), left + s * 6.7f, height * 0.19f + s / 2, s * 0.36f, YELLOW, s * 4.5f);
            if (it.armorSlot >= 0) {
                button(p, t("Wear", "ارتداء"), width * 0.88f, height * 0.4f, width * 0.12f, height * 0.09f, GREEN, () -> {
                    inv.equip(selectedSlot);
                    selectedSlot = -1;
                });
            }
        }
        button(p, t("Crafting", "الصناعة"), width * 0.38f, height * 0.9f, width * 0.2f, height * 0.09f, GREEN, () -> go(Screen.CRAFTING));
        button(p, t("Close", "إغلاق"), width * 0.62f, height * 0.9f, width * 0.2f, height * 0.09f, BUTTON, () -> go(Screen.PLAY));
    }

    private void crafting(Painter p) {
        boolean table = game.nearStation(Blocks.TABLE), furnace = game.nearStation(Blocks.FURNACE);
        title(p, t("Crafting", "الصناعة"));
        p.text(t("Table: ", "الطاولة: ") + (table ? "✓" : "✗") + "    " + t("Furnace: ", "الفرن: ") + (furnace ? "✓" : "✗"),
                width / 2, height * 0.19f, height * 0.04f, WHITE, width);
        List<Recipes.Recipe> list = new ArrayList<>();
        for (Recipes.Recipe r : Recipes.ALL) if (Recipes.canCraft(game.inv, r, table, furnace)) list.add(r);
        for (Recipes.Recipe r : Recipes.ALL) if (!list.contains(r)) list.add(r);
        int per = 6, pages = (list.size() + per - 1) / per;
        page = Math.min(page, pages - 1);
        float rowH = height * 0.095f;
        for (int i = 0; i < per && page * per + i < list.size(); i++) {
            Recipes.Recipe r = list.get(page * per + i);
            float y = height * 0.24f + i * rowH;
            boolean can = Recipes.canCraft(game.inv, r, table, furnace);
            p.rect(width * 0.08f, y, width * 0.84f, rowH * 0.92f, PANEL);
            Icons.item(p, r.out, width * 0.1f, y + rowH * 0.12f, rowH * 0.68f);
            p.text(Items.get(r.out).name(settings.arabic) + (r.n > 1 ? " x" + r.n : ""), width * 0.28f, y + rowH * 0.46f, rowH * 0.36f, WHITE, width * 0.2f);
            for (int k = 0; k < r.in.length; k += 2) {
                float x = width * (0.43f + k * 0.07f);
                Icons.item(p, r.in[k], x, y + rowH * 0.18f, rowH * 0.56f);
                int have = game.inv.total(r.in[k]);
                p.text(have + "/" + r.in[k + 1], x + width * 0.065f, y + rowH * 0.46f, rowH * 0.34f, have >= r.in[k + 1] ? WHITE : 0xFFFF7070, width * 0.07f);
            }
            if (r.station != Recipes.Station.HAND) {
                p.text(r.station == Recipes.Station.TABLE ? t("table", "طاولة") : t("furnace", "فرن"), width * 0.73f, y + rowH * 0.46f, rowH * 0.3f, YELLOW, width * 0.09f);
            }
            button(p, t("Make ", "اصنع ") + (i + 1), width * 0.85f, y + rowH * 0.46f, width * 0.12f, rowH * 0.8f, can ? GREEN : 0xFF444444, () -> game.craft(r));
        }
        button(p, "<", width * 0.2f, height * 0.9f, width * 0.1f, height * 0.09f, BUTTON, () -> page = (page + pages - 1) % pages);
        p.text((page + 1) + "/" + pages, width * 0.32f, height * 0.9f, height * 0.045f, WHITE, width * 0.1f);
        button(p, ">", width * 0.44f, height * 0.9f, width * 0.1f, height * 0.09f, BUTTON, () -> page = (page + 1) % pages);
        button(p, t("Close", "إغلاق"), width * 0.75f, height * 0.9f, width * 0.2f, height * 0.09f, BUTTON, () -> go(Screen.PLAY));
    }

    private void profile(Painter p) {
        title(p, t("Player Profile", "ملف اللاعب"));
        String[] lines = {
            settings.playerName,
            t("Level ", "المستوى ") + game.level() + "   XP " + game.xp,
            t("Health ", "الصحة ") + (int) Math.ceil(game.player.health) + "/20   " + t("Hunger ", "الجوع ") + (int) Math.ceil(game.hunger) + "/20",
            t("Armor ", "الدرع ") + game.inv.armorPoints() + "   " + t("Day ", "اليوم ") + (1 + (int) (game.time / Game.DAY_LENGTH)),
            "X " + (int) game.player.x + "  Y " + (int) game.player.y + "  Z " + (int) game.player.z,
            net == null ? t("Singleplayer", "لعب فردي") : t("Players online: ", "اللاعبون: ") + net.playerCount()
        };
        for (int i = 0; i < lines.length; i++) p.text(lines[i], width / 2, height * (0.26f + i * 0.08f), height * 0.05f, WHITE, width * 0.8f);
        button(p, t("Change name", "تغيير الاسم"), width * 0.38f, height * 0.85f, width * 0.2f, height * 0.09f, BUTTON, this::rename);
        button(p, t("Close", "إغلاق"), width * 0.62f, height * 0.85f, width * 0.2f, height * 0.09f, GREEN, () -> go(Screen.PLAY));
    }

    // ---------------------------------------------------------------- HUD

    private static int alpha(int color, float a) { return (color & 0xFFFFFF) | ((int) (a * 255) << 24); }

    private void control(Painter p, ControlLayout.Button b, boolean highlight) {
        float cx = b.cx(width, height), cy = b.cy(height), r = b.radius(height);
        boolean on = highlight || touch.active(b.id);
        float a = settings.opacity;
        int fill = alpha(on ? 0xDDDDDD : 0x303030, a), ring = alpha(0xFFFFFF, a * 0.8f);
        if (b.id == ControlLayout.Id.JOYSTICK) {
            p.circle(cx, cy, r, ring);
            p.circle(cx, cy, r * 0.96f, alpha(0x303030, a));
            float s = r * 0.22f;
            Icons.draw(p, Icons.JUMP, cx - s / 2, cy - r * 0.85f, s, ring);
            p.rect(cx - s / 2, cy + r * 0.65f, s, s * 0.35f, ring);
            p.rect(cx - r * 0.85f, cy - s / 2, s * 0.35f, s, ring);
            p.rect(cx + r * 0.73f, cy - s / 2, s * 0.35f, s, ring);
            p.circle(cx + touch.stickX() * r * 0.55f, cy - touch.stickY() * r * 0.55f, r * 0.34f, alpha(0xCCCCCC, Math.min(1, a + 0.2f)));
        } else {
            p.rect(cx - r, cy - r, r * 2, r * 2, ring);
            p.rect(cx - r * 0.92f, cy - r * 0.92f, r * 1.84f, r * 1.84f, fill);
            String[][] art = {null, Icons.SPRINT, Icons.SNEAK, Icons.JUMP, Icons.HAND, Icons.SWORD, Icons.PICK,
                Icons.PLACE, Icons.BAG, Icons.PAUSE, Icons.CHAT, Icons.PERSON};
            Icons.draw(p, art[b.id.ordinal()], cx - r * 0.6f, cy - r * 0.6f, r * 1.2f, alpha(on ? 0x202020 : 0xFFFFFF, Math.min(1, a + 0.35f)));
        }
        if (settings.labels && b.id != ControlLayout.Id.JOYSTICK) {
            p.text(settings.arabic ? b.ar : b.en, cx, cy + r * 0.76f, Math.max(10, r * 0.34f), WHITE, r * 1.8f);
        }
    }

    private void hotbarDraw(Painter p) {
        float[] bar = ControlLayout.hotbar(width, height);
        for (int i = 0; i < 9; i++) {
            int id = game == null ? 0 : game.inv.id[i], n = game == null ? 0 : game.inv.count[i];
            slot(p, id, n, bar[0] + i * bar[2], bar[1], bar[2], game != null && i == game.inv.selected);
        }
    }

    private void meter(Painter p, String[] art, float value, float x, float y, float size, int color) {
        for (int i = 0; i < 10; i++) {
            float fill = value - i * 2;
            Icons.draw(p, art, x + i * size * 1.05f, y, size, fill >= 2 ? color : fill > 0 ? alpha(color, 0.55f) : 0x66000000);
        }
    }

    private void hud(Painter p) {
        float u = Math.min(height * 0.045f, width * 0.025f);
        p.rect(width / 2 - u * 0.5f, height / 2 - u * 0.07f, u, u * 0.14f, WHITE);
        p.rect(width / 2 - u * 0.07f, height / 2 - u * 0.5f, u * 0.14f, u, WHITE);
        if (!game.creative) {
            meter(p, Icons.HEART, game.player.health, u * 0.4f, u * 0.4f, u * 0.9f, 0xFFE8232B);
            meter(p, Icons.ARMOR, game.inv.armorPoints(), u * 0.4f, u * 1.45f, u * 0.9f, 0xFFD5DADF);
            meter(p, Icons.FOOD, game.hunger, u * 0.4f, u * 2.5f, u * 0.9f, 0xFFB5702E);
            if (game.air < 10) p.text(t("Air ", "الهواء ") + (int) Math.ceil(Math.max(0, game.air)), u * 2.5f, u * 4f, u * 0.8f, 0xFF80D8FF, u * 8);
        }
        minimap(p);
        float[] bar = ControlLayout.hotbar(width, height);
        float xpW = bar[2] * 9, xpY = bar[1] - height * 0.022f;
        p.rect(bar[0], xpY, xpW, height * 0.012f, 0xFF222222);
        double need = 7.0 * (2 * game.level() + 1), into = game.xp - 7.0 * game.level() * game.level();
        p.rect(bar[0], xpY, (float) (xpW * into / need), height * 0.012f, 0xFF80E020);
        p.text("" + game.level(), width / 2, xpY - height * 0.012f, height * 0.038f, 0xFF9CFF30, u * 4);
        hotbarDraw(p);
        if (nameTimer > 0 && game.inv.heldId() != 0) {
            p.text(Items.get(game.inv.heldId()).name(settings.arabic), width / 2, xpY - height * 0.062f, height * 0.04f, WHITE, width * 0.4f);
        }
        if (game.breakProgress > 0) {
            p.rect(width / 2 - u * 2, height / 2 + u, u * 4, u * 0.25f, 0xAA000000);
            p.rect(width / 2 - u * 2, height / 2 + u, u * 4 * Math.min(1, game.breakProgress), u * 0.25f, WHITE);
        }
        for (Mob m : game.mobs) {
            if (m.type == Mob.Type.TITAN) {
                p.rect(width * 0.3f, height * 0.17f, width * 0.4f, height * 0.025f, 0xAA000000);
                p.rect(width * 0.3f, height * 0.17f, width * 0.4f * Math.max(0, m.health / m.maxHealth), height * 0.025f, 0xFFB030D0);
                p.text(t("Titan", "العملاق"), width / 2, height * 0.215f, height * 0.035f, WHITE, width * 0.4f);
            }
        }
        for (int i = 0; i < chat.size(); i++) {
            if (chatAge.get(i) < 8) p.text(chat.get(i)[0], width * 0.5f, height * (0.25f + i * 0.045f), height * 0.035f, YELLOW, width * 0.5f);
        }
        for (ControlLayout.Button b : settings.layout.buttons) control(p, b, false);
    }

    private final int[] mapColors = new int[24 * 24];
    private int mapAge;

    private void minimap(Painter p) {
        int n = 24;
        // Sampling the terrain is refreshed only twice a second to spare slow devices.
        if (mapAge-- <= 0) {
            mapAge = 30;
            int[] colors = {0, 0xFF4E9A32, 0xFF866043, 0xFF8A8A8A, 0xFFDBCB8E, 0xFF3462D8, 0xFF6B5130, 0xFF2F6B1E, 0xFFAD8A52};
            for (int i = 0; i < n * n; i++) {
                int x = (int) game.player.x + (i % n - n / 2) * 2, z = (int) game.player.z + (i / n - n / 2) * 2;
                int color = 0xFF111111;
                if (x >= 0 && z >= 0 && x < World.SX && z < World.SZ) {
                    int y = World.SY - 1;
                    while (y > 0 && game.world.get(x, y, z) == Blocks.AIR) y--;
                    int b = game.world.get(x, y, z);
                    color = b == Blocks.SNOW ? 0xFFEEF4F6 : b < colors.length ? colors[b] : 0xFF8A6A52;
                }
                mapColors[i] = color;
            }
        }
        float size = Math.min(height * 0.2f, width * 0.12f), cell = size / n, left = width - size - height * 0.02f, top = height * 0.02f;
        p.rect(left - 3, top - 3, size + 6, size + 6, EDGE);
        for (int i = 0; i < n * n; i++) p.rect(left + (i % n) * cell, top + (i / n) * cell, cell + 0.6f, cell + 0.6f, mapColors[i]);
        float cx = left + size / 2, cy = top + size / 2;
        p.circle(cx, cy, cell * 0.9f, 0xFFFF2020);
        p.circle(cx + (float) Math.sin(game.player.yaw) * cell * 2, cy - (float) Math.cos(game.player.yaw) * cell * 2, cell * 0.5f, WHITE);
        p.text("N", cx, top + cell * 1.5f, cell * 3, WHITE, size);
    }

    public boolean multiplayerActive() { return net != null; }

    public void shutdown() {
        save();
        persist();
        closeNet();
    }
}
