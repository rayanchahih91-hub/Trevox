package com.terravox.core;

import java.util.ArrayList;
import java.util.List;

/** List-based crafting: pick a recipe, the ingredients are consumed. */
public final class Recipes {
    public enum Station { HAND, TABLE, FURNACE }

    public static final class Recipe {
        public final int out, n;
        public final Station station;
        public final int[] in; // pairs of (item, count)
        Recipe(int out, int n, Station station, int... in) {
            this.out = out;
            this.n = n;
            this.station = station;
            this.in = in;
        }
    }

    public static final List<Recipe> ALL = new ArrayList<>();

    private static void add(int out, int n, Station s, int... in) { ALL.add(new Recipe(out, n, s, in)); }

    static {
        add(Blocks.PLANKS, 4, Station.HAND, Blocks.LOG, 1);
        add(Items.STICK, 4, Station.HAND, Blocks.PLANKS, 2);
        add(Blocks.TABLE, 1, Station.HAND, Blocks.PLANKS, 4);
        add(Blocks.TORCH, 4, Station.HAND, Items.COAL, 1, Items.STICK, 1);
        add(Blocks.DOOR, 1, Station.TABLE, Blocks.PLANKS, 6);
        add(Blocks.BED, 1, Station.TABLE, Items.WOOL, 3, Blocks.PLANKS, 3);
        add(Blocks.FURNACE, 1, Station.TABLE, Blocks.COBBLE, 8);
        add(Blocks.BRICK, 4, Station.TABLE, Blocks.STONE, 4);
        add(Items.BREAD, 1, Station.TABLE, Blocks.FLOWER, 3);
        add(Blocks.ALTAR, 1, Station.TABLE, Items.GOLD, 4, Items.BONE, 4, Blocks.BRICK, 4);
        add(Items.IRON, 1, Station.FURNACE, Blocks.IRON_ORE, 1, Items.COAL, 1);
        add(Items.GOLD, 1, Station.FURNACE, Blocks.GOLD_ORE, 1, Items.COAL, 1);
        add(Items.STEAK, 1, Station.FURNACE, Items.MEAT, 1, Items.COAL, 1);
        add(Blocks.GLASS, 1, Station.FURNACE, Blocks.SAND, 1, Items.COAL, 1);
        add(Blocks.STONE, 1, Station.FURNACE, Blocks.COBBLE, 1, Items.COAL, 1);
        add(Items.COAL, 1, Station.FURNACE, Blocks.LOG, 2);

        int[] material = {Blocks.PLANKS, Blocks.COBBLE, Items.IRON, Items.DIAMOND};
        int[] heads = {3, 3, 1, 2};
        for (int m = 0; m < 4; m++) {
            for (int k = 0; k < 4; k++) {
                add(Items.TOOL_BASE + m * 10 + k, 1, Station.TABLE,
                        material[m], heads[k], Items.STICK, k == 3 ? 1 : 2);
            }
        }
        int[] cost = {5, 8, 7, 4};
        for (int m = 2; m < 4; m++) {
            for (int s = 0; s < 4; s++) {
                add(Items.ARMOR_BASE + m * 10 + s, 1, Station.TABLE, material[m], cost[s]);
            }
        }
    }

    public static boolean canCraft(Inventory inv, Recipe r, boolean table, boolean furnace) {
        if (r.station == Station.TABLE && !table) return false;
        if (r.station == Station.FURNACE && !furnace) return false;
        for (int i = 0; i < r.in.length; i += 2) if (inv.total(r.in[i]) < r.in[i + 1]) return false;
        return inv.hasRoom(r.out, r.n);
    }

    public static boolean craft(Inventory inv, Recipe r, boolean table, boolean furnace) {
        if (!canCraft(inv, r, table, furnace)) return false;
        for (int i = 0; i < r.in.length; i += 2) inv.remove(r.in[i], r.in[i + 1]);
        inv.add(r.out, r.n);
        return true;
    }
}
