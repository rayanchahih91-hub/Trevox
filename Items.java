package com.terravox.core;

/** Registry of everything that can sit in an inventory slot. */
public final class Items {
    public enum Tool { NONE, PICKAXE, AXE, SHOVEL, SWORD }

    public static final class Item {
        public final int id;
        public final String en, ar;
        public int maxStack = 64, tier = 0, damage = 1, armor = 0, armorSlot = -1, food = 0;
        public Tool tool = Tool.NONE;
        public int color = 0xFFAAAAAA;
        Item(int id, String en, String ar) { this.id = id; this.en = en; this.ar = ar; }
        public String name(boolean arabic) { return arabic ? ar : en; }
    }

    public static final int STICK = 100, COAL = 101, IRON = 102, GOLD = 103, DIAMOND = 104,
            APPLE = 105, MEAT = 106, STEAK = 107, BREAD = 108, WOOL = 109, BONE = 110,
            CORE_GEM = 111;
    /** Tool ids: BASE + material*10 + kind (0 pickaxe, 1 axe, 2 shovel, 3 sword). */
    public static final int TOOL_BASE = 200;
    /** Armor ids: BASE + material*10 + slot (0 helmet, 1 chest, 2 legs, 3 boots). */
    public static final int ARMOR_BASE = 300;

    private static final Item[] ALL = new Item[400];

    private static Item add(int id, String en, String ar, int color) {
        Item it = new Item(id, en, ar);
        it.color = color;
        ALL[id] = it;
        return it;
    }

    static {
        String[][] blocks = {
            {"Grass", "عشب"}, {"Dirt", "تراب"}, {"Stone", "حجر"}, {"Sand", "رمل"}, {"Water", "ماء"},
            {"Log", "جذع"}, {"Leaves", "أوراق"}, {"Planks", "ألواح"}, {"Cobblestone", "حصى"},
            {"Coal Ore", "خام الفحم"}, {"Iron Ore", "خام الحديد"}, {"Gold Ore", "خام الذهب"},
            {"Diamond Ore", "خام الألماس"}, {"Snow", "ثلج"}, {"Bedrock", "صخر الأساس"},
            {"Glass", "زجاج"}, {"Torch", "مشعل"}, {"Crafting Table", "طاولة الصنع"},
            {"Furnace", "فرن"}, {"Door", "باب"}, {"Open Door", "باب مفتوح"}, {"Cactus", "صبار"},
            {"Flower", "زهرة"}, {"Bed", "سرير"}, {"Bricks", "طوب"}, {"Boss Altar", "مذبح الزعيم"}
        };
        for (int i = 0; i < blocks.length; i++) add(i + 1, blocks[i][0], blocks[i][1], 0xFF888888);
        add(STICK, "Stick", "عصا", 0xFF9C7A45);
        add(COAL, "Coal", "فحم", 0xFF333333);
        add(IRON, "Iron Ingot", "سبيكة حديد", 0xFFD8D8D8);
        add(GOLD, "Gold Ingot", "سبيكة ذهب", 0xFFF2C53D);
        add(DIAMOND, "Diamond", "ألماس", 0xFF4FE0DA);
        add(APPLE, "Apple", "تفاحة", 0xFFD93636).food = 4;
        add(MEAT, "Raw Meat", "لحم نيء", 0xFFE88A8A).food = 3;
        add(STEAK, "Cooked Meat", "لحم مطهو", 0xFF8A4B2A).food = 8;
        add(BREAD, "Bread", "خبز", 0xFFC79245).food = 5;
        add(WOOL, "Wool", "صوف", 0xFFEEEEEE);
        add(BONE, "Bone", "عظم", 0xFFE8E4D0);
        add(CORE_GEM, "Titan Core", "قلب العملاق", 0xFFB455E0);

        String[][] mats = {{"Wood", "خشب"}, {"Stone", "حجر"}, {"Iron", "حديد"}, {"Diamond", "ألماس"}};
        int[] matColor = {0xFF9C7A45, 0xFF8C8C8C, 0xFFE0E0E0, 0xFF4FE0DA};
        String[][] kinds = {{"Pickaxe", "معول"}, {"Axe", "فأس"}, {"Shovel", "مجرفة"}, {"Sword", "سيف"}};
        Tool[] tools = {Tool.PICKAXE, Tool.AXE, Tool.SHOVEL, Tool.SWORD};
        for (int m = 0; m < 4; m++) {
            for (int k = 0; k < 4; k++) {
                Item it = add(TOOL_BASE + m * 10 + k, mats[m][0] + " " + kinds[k][0],
                        kinds[k][1] + " " + mats[m][1], matColor[m]);
                it.maxStack = 1;
                it.tier = m + 1;
                it.tool = tools[k];
                it.damage = tools[k] == Tool.SWORD ? 4 + m * 2 : 2 + m;
            }
        }
        String[][] armorNames = {{"Helmet", "خوذة"}, {"Chestplate", "درع الصدر"}, {"Leggings", "سروال درع"}, {"Boots", "حذاء"}};
        int[] points = {2, 5, 4, 2};
        for (int m = 2; m < 4; m++) {
            for (int s = 0; s < 4; s++) {
                Item it = add(ARMOR_BASE + m * 10 + s, mats[m][0] + " " + armorNames[s][0],
                        armorNames[s][1] + " " + mats[m][1], matColor[m]);
                it.maxStack = 1;
                it.armorSlot = s;
                it.armor = points[s] + (m == 3 ? 1 : 0);
            }
        }
    }

    public static Item get(int id) { return id > 0 && id < ALL.length ? ALL[id] : null; }

    public static boolean isBlock(int id) { return id > 0 && id < Blocks.COUNT; }
}
