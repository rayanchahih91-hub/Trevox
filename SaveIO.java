package com.terravox.core;

import java.io.*;
import java.util.Map;

/** Compact world saves: seed, player state and block edits. */
public final class SaveIO {
    private static final int MAGIC = 0x54565831;

    public static void save(Game g, File file) throws IOException {
        File tmp = new File(file.getPath() + ".tmp");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(tmp)))) {
            out.writeInt(MAGIC);
            out.writeLong(g.world.seed);
            out.writeBoolean(g.creative);
            out.writeDouble(g.time);
            for (double d : new double[] {g.player.x, g.player.y, g.player.z, g.spawnX, g.spawnY, g.spawnZ}) out.writeDouble(d);
            out.writeFloat(g.player.yaw);
            out.writeFloat(g.pitch);
            out.writeFloat(g.player.health);
            out.writeFloat(g.hunger);
            out.writeInt(g.xp);
            for (int i = 0; i < Inventory.SIZE; i++) {
                out.writeInt(g.inv.id[i]);
                out.writeInt(g.inv.count[i]);
            }
            for (int a : g.inv.armor) out.writeInt(a);
            out.writeInt(g.inv.selected);
            out.writeInt(g.world.edits.size());
            for (Map.Entry<Integer, Integer> e : g.world.edits.entrySet()) {
                out.writeInt(e.getKey());
                out.writeByte(e.getValue());
            }
        }
        // Replace only after a complete write, so a crash cannot corrupt the old save.
        if (!tmp.renameTo(file)) {
            if (!file.delete() || !tmp.renameTo(file)) throw new IOException("Could not replace save");
        }
    }

    public static Game load(File file) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file)))) {
            if (in.readInt() != MAGIC) throw new IOException("Not a Terravox save");
            Game g = new Game(in.readLong(), in.readBoolean());
            g.time = in.readDouble();
            g.player.x = in.readDouble();
            g.player.y = in.readDouble();
            g.player.z = in.readDouble();
            g.spawnX = in.readDouble();
            g.spawnY = in.readDouble();
            g.spawnZ = in.readDouble();
            g.player.yaw = in.readFloat();
            g.pitch = in.readFloat();
            g.player.health = in.readFloat();
            g.hunger = in.readFloat();
            g.xp = in.readInt();
            for (int i = 0; i < Inventory.SIZE; i++) {
                g.inv.id[i] = in.readInt();
                g.inv.count[i] = in.readInt();
            }
            for (int i = 0; i < 4; i++) g.inv.armor[i] = in.readInt();
            g.inv.selected = in.readInt();
            int n = in.readInt();
            for (int i = 0; i < n; i++) g.world.applyEdit(in.readInt(), in.readByte());
            if (g.player.dead()) g.respawn();
            return g;
        }
    }
}
