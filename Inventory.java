package com.terravox.core;

/** 36 slots (the first 9 are the hotbar) plus 4 armor slots. */
public final class Inventory {
    public static final int SIZE = 36, HOTBAR = 9;
    public final int[] id = new int[SIZE];
    public final int[] count = new int[SIZE];
    public final int[] armor = new int[4];
    public int selected = 0;

    public int heldId() { return count[selected] > 0 ? id[selected] : 0; }

    /** Adds items and returns how many did not fit. */
    public int add(int item, int n) {
        Items.Item def = Items.get(item);
        if (def == null || n <= 0) return n;
        for (int i = 0; i < SIZE && n > 0; i++) {
            if (count[i] > 0 && id[i] == item && count[i] < def.maxStack) {
                int move = Math.min(n, def.maxStack - count[i]);
                count[i] += move;
                n -= move;
            }
        }
        for (int i = 0; i < SIZE && n > 0; i++) {
            if (count[i] == 0) {
                int move = Math.min(n, def.maxStack);
                id[i] = item;
                count[i] = move;
                n -= move;
            }
        }
        return n;
    }

    public int total(int item) {
        int sum = 0;
        for (int i = 0; i < SIZE; i++) if (count[i] > 0 && id[i] == item) sum += count[i];
        return sum;
    }

    public boolean remove(int item, int n) {
        if (total(item) < n) return false;
        for (int i = SIZE - 1; i >= 0 && n > 0; i--) {
            if (count[i] > 0 && id[i] == item) {
                int move = Math.min(n, count[i]);
                count[i] -= move;
                n -= move;
                if (count[i] == 0) id[i] = 0;
            }
        }
        return true;
    }

    public void consumeHeld() {
        if (count[selected] > 0 && --count[selected] == 0) id[selected] = 0;
    }

    public void swap(int a, int b) {
        int i = id[a], c = count[a];
        id[a] = id[b];
        count[a] = count[b];
        id[b] = i;
        count[b] = c;
    }

    /** Wears the armor in this slot, putting any previous piece back into it. */
    public boolean equip(int slot) {
        Items.Item it = count[slot] > 0 ? Items.get(id[slot]) : null;
        if (it == null || it.armorSlot < 0) return false;
        int previous = armor[it.armorSlot];
        armor[it.armorSlot] = it.id;
        id[slot] = previous;
        count[slot] = previous == 0 ? 0 : 1;
        return true;
    }

    public int armorPoints() {
        int p = 0;
        for (int a : armor) if (a != 0) p += Items.get(a).armor;
        return p;
    }

    public boolean hasRoom(int item, int n) {
        int max = Items.get(item).maxStack, room = 0;
        for (int i = 0; i < SIZE; i++) {
            if (count[i] == 0) room += max;
            else if (id[i] == item) room += max - count[i];
        }
        return room >= n;
    }
}
