package com.terravox.core;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * LAN multiplayer. The host owns the world and mobs; clients send their position, block
 * edits, chat and hits. Sockets run on their own threads; the game thread only calls update().
 */
public final class Net {
    public static final int PORT = 25570;
    private static final int PROTOCOL = 1, MAX_PEERS = 7;
    private static final byte HELLO = 1, WELCOME = 2, POS = 3, BLOCK = 4, CHAT = 5, MOBS = 6,
            HIT = 7, HURT = 8, LOOT = 9, LEAVE = 10;

    public interface Chat { void line(String text); }

    private static final class Link {
        final Socket socket;
        final DataInputStream in;
        final DataOutputStream out;
        final LinkedBlockingQueue<byte[]> outbox = new LinkedBlockingQueue<>(2000);
        final int id;
        volatile boolean open = true;
        volatile boolean ready; // broadcasts wait until the handshake is queued

        Link(Socket s, int id) throws IOException {
            socket = s;
            this.id = id;
            s.setTcpNoDelay(true);
            in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
            out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
        }

        void send(byte[] packet) {
            if (open && !outbox.offer(packet)) close();
        }

        void close() {
            open = false;
            try { socket.close(); } catch (IOException ignored) { /* already closed */ }
        }
    }

    private interface Writer { void write(DataOutputStream o) throws IOException; }

    private static byte[] packet(byte type, Writer w) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream o = new DataOutputStream(bytes);
            o.writeByte(type);
            w.write(o);
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private final ConcurrentLinkedQueue<Object[]> inbox = new ConcurrentLinkedQueue<>();
    private final List<Link> links = new CopyOnWriteArrayList<>();
    private ServerSocket server;
    private Game game;
    private final String name;
    private Chat chat;
    private float sendTimer;
    private int nextId = 1;
    private volatile boolean closed;

    private Net(String name) { this.name = name; }

    public boolean isHost() { return server != null; }

    public int playerCount() { return 1 + (game == null ? 0 : game.peers.size()); }

    public boolean connected() { return !closed && (server != null || (!links.isEmpty() && links.get(0).open)); }

    public static Net host(Game g, String name, int port, Chat chat) throws IOException {
        Net n = new Net(name);
        n.server = new ServerSocket(port);
        n.attach(g, chat);
        thread("accept", () -> {
            while (!n.closed) {
                try {
                    Socket s = n.server.accept();
                    if (n.links.size() >= MAX_PEERS) {
                        s.close();
                        continue;
                    }
                    n.start(new Link(s, n.nextId++));
                } catch (IOException e) {
                    if (!n.closed) n.close();
                }
            }
        });
        return n;
    }

    /** Blocking: call from a background thread. Returns once the world seed is known. */
    public static Net join(String address, int port, String name, Chat chat) throws IOException {
        Net n = new Net(name);
        Socket s = new Socket();
        s.connect(new InetSocketAddress(address, port), 5000);
        s.setSoTimeout(5000);
        Link link = new Link(s, 0);
        byte[] hello = packet(HELLO, o -> {
            o.writeInt(PROTOCOL);
            o.writeUTF(name);
        });
        link.out.writeInt(hello.length);
        link.out.write(hello);
        link.out.flush();
        DataInputStream p = new DataInputStream(new ByteArrayInputStream(readPacket(link.in)));
        if (p.readByte() != WELCOME) throw new IOException("Host refused the connection");
        Game g = new Game(p.readLong(), p.readBoolean());
        g.time = p.readDouble();
        int edits = p.readInt();
        for (int i = 0; i < edits; i++) g.world.applyEdit(p.readInt(), p.readByte());
        g.remoteMobs = true;
        g.mobs.clear();
        s.setSoTimeout(0);
        n.attach(g, chat);
        link.ready = true;
        n.start(link);
        return n;
    }

    public Game game() { return game; }

    public void setChat(Chat c) { chat = c; }

    private void attach(Game g, Chat c) {
        game = g;
        chat = c;
        g.hooks = new Game.RemoteHooks() {
            public void hitMob(int mobId, float damage) {
                broadcast(packet(HIT, o -> {
                    o.writeInt(mobId);
                    o.writeFloat(damage);
                }), null);
            }

            public void hurtPeer(int peerId, float damage) {
                for (Link l : links) if (l.id == peerId) l.send(packet(HURT, o -> o.writeFloat(damage)));
            }
        };
    }

    private static void thread(String name, Runnable r) {
        Thread t = new Thread(r, "net-" + name);
        t.setDaemon(true);
        t.start();
    }

    private static byte[] readPacket(DataInputStream in) throws IOException {
        int n = in.readInt();
        if (n <= 0 || n > 4_000_000) throw new IOException("Bad packet size");
        byte[] data = new byte[n];
        in.readFully(data);
        return data;
    }

    private void start(Link l) {
        links.add(l);
        thread("read", () -> {
            try {
                while (l.open) inbox.add(new Object[] {l, readPacket(l.in)});
            } catch (IOException e) {
                // Connection ended.
            }
            l.close();
            inbox.add(new Object[] {l, null});
        });
        thread("write", () -> {
            try {
                while (l.open) {
                    byte[] p = l.outbox.poll(200, TimeUnit.MILLISECONDS);
                    if (p == null) continue;
                    l.out.writeInt(p.length);
                    l.out.write(p);
                    if (l.outbox.isEmpty()) l.out.flush();
                }
            } catch (IOException | InterruptedException e) {
                l.close();
            }
        });
    }

    private void broadcast(byte[] p, Link except) {
        for (Link l : links) if (l != except && l.ready) l.send(p);
    }

    public void sendBlock(int index, int block) {
        broadcast(packet(BLOCK, o -> {
            o.writeInt(index);
            o.writeByte(block);
        }), null);
    }

    public void sendChat(String text) {
        String line = name + ": " + (text.length() > 120 ? text.substring(0, 120) : text);
        if (chat != null) chat.line(line);
        broadcast(packet(CHAT, o -> o.writeUTF(line)), null);
    }

    private Game.Peer peer(int id) {
        for (Game.Peer p : game.peers) if (p.id == id) return p;
        Game.Peer p = new Game.Peer();
        p.id = id;
        game.peers.add(p);
        return p;
    }

    private byte[] position(int id, String who, Entity e) {
        return packet(POS, o -> {
            o.writeInt(id);
            o.writeUTF(who);
            o.writeDouble(e.x);
            o.writeDouble(e.y);
            o.writeDouble(e.z);
            o.writeFloat(e.yaw);
            o.writeFloat(e.health);
        });
    }

    /** Applies everything received and sends our own state ten times a second. */
    public void update(float dt) {
        Object[] msg;
        while ((msg = inbox.poll()) != null) {
            Link from = (Link) msg[0];
            if (msg[1] == null) {
                drop(from);
                continue;
            }
            try {
                handle(from, new DataInputStream(new ByteArrayInputStream((byte[]) msg[1])));
            } catch (IOException | RuntimeException e) {
                from.close(); // malformed data from a peer must not crash the game
            }
        }
        sendTimer += dt;
        if (sendTimer < 0.1f) return;
        sendTimer = 0;
        broadcast(position(0, name, game.player), null);
        if (isHost()) {
            List<Mob> snapshot = new ArrayList<>(game.mobs);
            broadcast(packet(MOBS, o -> {
                o.writeDouble(game.time);
                o.writeInt(snapshot.size());
                for (Mob m : snapshot) {
                    o.writeInt(m.id);
                    o.writeByte(m.type.ordinal());
                    o.writeFloat((float) m.x);
                    o.writeFloat((float) m.y);
                    o.writeFloat((float) m.z);
                    o.writeFloat(m.yaw);
                    o.writeFloat(m.health);
                    o.writeFloat(m.walkPhase);
                }
            }), null);
        }
    }

    private void drop(Link l) {
        if (!links.remove(l)) return;
        if (isHost()) {
            game.peers.removeIf(p -> p.id == l.id);
            broadcast(packet(LEAVE, o -> o.writeInt(l.id)), null);
        } else {
            game.peers.clear();
            if (chat != null && !closed) chat.line("Disconnected from host");
        }
    }

    private void handle(Link from, DataInputStream in) throws IOException {
        byte type = in.readByte();
        if (type == HELLO && isHost()) {
            if (in.readInt() != PROTOCOL) {
                from.close();
                return;
            }
            peer(from.id).name = in.readUTF();
            Map<Integer, Integer> edits = new HashMap<>(game.world.edits);
            from.send(packet(WELCOME, o -> {
                o.writeLong(game.world.seed);
                o.writeBoolean(game.creative);
                o.writeDouble(game.time);
                o.writeInt(edits.size());
                for (Map.Entry<Integer, Integer> e : edits.entrySet()) {
                    o.writeInt(e.getKey());
                    o.writeByte(e.getValue());
                }
            }));
            from.ready = true;
        } else if (type == POS) {
            int id = in.readInt();
            if (isHost()) id = from.id; // never trust a client-chosen id
            Game.Peer p = peer(id == 0 ? -1 : id);
            p.name = in.readUTF();
            p.walkPhase += (float) 0.5;
            p.x = in.readDouble();
            p.y = in.readDouble();
            p.z = in.readDouble();
            p.yaw = in.readFloat();
            p.health = in.readFloat();
            if (isHost()) broadcast(position(id, p.name, p), from);
        } else if (type == BLOCK) {
            int index = in.readInt(), block = in.readByte();
            game.world.applyEdit(index, block);
            if (isHost()) broadcast(packet(BLOCK, o -> {
                o.writeInt(index);
                o.writeByte(block);
            }), from);
        } else if (type == CHAT) {
            String line = in.readUTF();
            if (chat != null) chat.line(line);
            if (isHost()) broadcast(packet(CHAT, o -> o.writeUTF(line)), from);
        } else if (type == HIT && isHost()) {
            int mobId = in.readInt();
            float dmg = Math.max(0, Math.min(20, in.readFloat()));
            Game.Peer p = peer(from.id);
            for (Mob m : game.mobs) {
                if (m.id == mobId && m.distance(p) < 6 && game.hurtMob(m, dmg, p)) {
                    int kind = m.type.ordinal();
                    from.send(packet(LOOT, o -> o.writeByte(kind)));
                }
            }
        } else if (type == HURT && !isHost()) {
            game.damage(in.readFloat(), true);
        } else if (type == LOOT && !isHost()) {
            game.loot(Mob.Type.values()[in.readByte()]);
        } else if (type == LEAVE && !isHost()) {
            int id = in.readInt();
            game.peers.removeIf(p -> p.id == id);
        } else if (type == MOBS && !isHost()) {
            game.time = in.readDouble();
            int n = in.readInt();
            List<Mob> next = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                int id = in.readInt();
                Mob m = new Mob(Mob.Type.values()[in.readByte()], id, in.readFloat(), in.readFloat(), in.readFloat());
                m.yaw = in.readFloat();
                m.health = in.readFloat();
                m.walkPhase = in.readFloat();
                next.add(m);
            }
            game.mobs.clear();
            game.mobs.addAll(next);
        }
    }

    public void close() {
        closed = true;
        for (Link l : links) l.close();
        links.clear();
        if (game != null) game.peers.clear();
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
            // nothing left to release
        }
    }
}
