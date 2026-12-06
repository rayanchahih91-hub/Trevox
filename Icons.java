package com.terravox.core;

/** Hand-made pixel art for controls and inventory items. */
public final class Icons {
    private Icons() {}

    public static final String[] HEART = {".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."};
    public static final String[] FOOD = {"..###..", ".#####.", ".#####.", "..###..", "...#...", "..#.#.."};
    public static final String[] ARMOR = {"##...##", "#######", ".#####.", ".#####.", ".#####."};
    public static final String[] JUMP = {"...#...", "..###..", ".#####.", "#######", "..###..", "..###..", "#######"};
    public static final String[] SPRINT = {"....##.", "....##.", "..###..", ".#.##.#", "...###.", ".##..#.", "#....#."};
    public static final String[] SNEAK = {"...##..", "...##..", "..###..", ".####..", "..####.", ".##..#.", ".#...##"};
    public static final String[] SWORD = {"......#", ".....##", "....##.", "#..##..", ".###...", "..#....", ".#.#..."};
    public static final String[] PICK = {".####..", "....##.", "...#.#.", "..#..##", ".#....#", "#.....#", "......."};
    public static final String[] AXE = {"..##...", ".####..", ".#####.", "..####.", "...#...", "..#....", ".#....."};
    public static final String[] SHOVEL = {"....##.", "...####", "...###.", "..##...", ".#.....", "#......", "......."};
    public static final String[] PLACE = {"..###..", ".#####.", "#######", "##.#.##", "##.#.##", ".#.#.#.", "..###.."};
    public static final String[] HAND = {"..#.#..", "..#.#.#", "..#.#.#", "#.#####", "#######", ".#####.", "..###.."};
    public static final String[] BAG = {".......", "..###..", ".#...#.", "#######", "###.###", "#######", "#######"};
    public static final String[] PAUSE = {".##.##.", ".##.##.", ".##.##.", ".##.##.", ".##.##.", ".##.##.", ".##.##."};
    public static final String[] CHAT = {"#######", "#.....#", "#.###.#", "#.....#", "#######", ".##....", ".#....."};
    public static final String[] PERSON = {"..###..", "..###..", "..###..", ".#####.", "#.###.#", "..#.#..", "..#.#.."};
    public static final String[] STICK = {".....##", "....##.", "...##..", "..##...", ".##....", "##.....", "......."};
    public static final String[] LUMP = {".......", "..###..", ".####..", ".#####.", "..####.", "...##..", "......."};
    public static final String[] INGOT = {".......", "...####", "..#####", ".#####.", "#####..", "####...", "......."};
    public static final String[] GEM = {"..###..", ".#####.", "#######", ".#####.", "..###..", "...#...", "......."};
    public static final String[] APPLE = {"....#..", "...#...", ".##.##.", "#######", "#######", ".#####.", "..#.#.."};
    public static final String[] HELMET = {".......", ".#####.", "#######", "##...##", "##...##", ".......", "......."};
    public static final String[] LEGS = {"#######", "#######", "##...##", "##...##", "##...##", "##...##", "......."};
    public static final String[] BOOTS = {".......", ".......", "##...##", "##...##", "##...##", "###.###", "......."};

    public static void draw(Painter p, String[] art, float x, float y, float size, int color) {
        float cell = size / 7f;
        for (int row = 0; row < art.length; row++) {
            for (int col = 0; col < art[row].length(); col++) {
                if (art[row].charAt(col) == '#') p.rect(x + col * cell, y + row * cell, cell + 0.5f, cell + 0.5f, color);
            }
        }
    }

    public static void item(Painter p, int id, float x, float y, float size) {
        if (Items.isBlock(id)) {
            p.tile(Atlas.tile(id, 2), x, y, size);
            return;
        }
        Items.Item it = Items.get(id);
        if (it == null) return;
        String[] art = LUMP;
        if (it.tool == Items.Tool.PICKAXE) art = PICK;
        else if (it.tool == Items.Tool.AXE) art = AXE;
        else if (it.tool == Items.Tool.SHOVEL) art = SHOVEL;
        else if (it.tool == Items.Tool.SWORD) art = SWORD;
        else if (it.armorSlot >= 0) art = new String[][] {HELMET, ARMOR, LEGS, BOOTS}[it.armorSlot];
        else if (id == Items.STICK || id == Items.BONE) art = STICK;
        else if (id == Items.IRON || id == Items.GOLD || id == Items.BREAD) art = INGOT;
        else if (id == Items.DIAMOND || id == Items.CORE_GEM) art = GEM;
        else if (id == Items.APPLE) art = APPLE;
        draw(p, art, x, y, size, it.color);
    }
}
