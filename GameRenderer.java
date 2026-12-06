package com.terravox.android;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.util.Log;

import com.terravox.core.App;
import com.terravox.core.Atlas;
import com.terravox.core.Camera;
import com.terravox.core.FloatList;
import com.terravox.core.Game;
import com.terravox.core.Mesher;
import com.terravox.core.Mob;
import com.terravox.core.World;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Queue;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/** OpenGL ES 2.0 world renderer with per-chunk vertex buffers, daylight and fog. */
public class GameRenderer implements GLSurfaceView.Renderer {
    private static final String VERTEX =
            "uniform mat4 uMatrix; uniform vec3 uEye; uniform float uDay;\n"
            + "attribute vec3 aPos; attribute vec2 aUv; attribute vec2 aLight;\n"
            + "varying vec2 vUv; varying float vLight; varying float vDist;\n"
            + "void main() {\n"
            + "  gl_Position = uMatrix * vec4(aPos, 1.0);\n"
            + "  vUv = aUv;\n"
            + "  vLight = 0.06 + 0.94 * max(aLight.x * uDay, aLight.y);\n"
            + "  vDist = length(aPos.xz - uEye.xz);\n"
            + "}\n";
    private static final String FRAGMENT =
            "precision mediump float;\n"
            + "uniform sampler2D uAtlas; uniform vec3 uSky; uniform float uFar;\n"
            + "varying vec2 vUv; varying float vLight; varying float vDist;\n"
            + "void main() {\n"
            + "  vec4 c = texture2D(uAtlas, vUv);\n"
            + "  if (c.a < 0.1) discard;\n"
            + "  vec3 lit = c.rgb * min(vLight, 1.2) * vec3(1.04, 1.0, 0.96);\n"
            + "  float fog = clamp((vDist - uFar * 0.6) / (uFar * 0.4), 0.0, 1.0);\n"
            + "  gl_FragColor = vec4(mix(lit, uSky, fog), c.a);\n"
            + "}\n";
    /** Chunk rebuilds allowed per frame, to avoid stutter on slow devices. */
    private static final int REBUILDS_PER_FRAME = 2;

    private static final class Chunk {
        final int[] vbo = new int[2];
        final int[] count = new int[2];
        boolean built;
    }

    private final App app;
    private final Queue<Runnable> queue;
    private final Chunk[] chunks = new Chunk[World.CX * World.CZ];
    private final FloatList solid = new FloatList(), water = new FloatList(), moving = new FloatList();
    private FloatBuffer scratch = floats(1 << 16);
    private Game shown;
    private int program, aPos, aUv, aLight, uMatrix, uEye, uDay, uSky, uFar;
    private float aspect = 1.7f;
    private long last;

    public GameRenderer(App app, Queue<Runnable> queue) {
        this.app = app;
        this.queue = queue;
    }

    private static FloatBuffer floats(int n) {
        return ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    private static int compile(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) Log.e("Terravox", GLES20.glGetShaderInfoLog(shader));
        return shader;
    }

    @Override
    public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, compile(GLES20.GL_VERTEX_SHADER, VERTEX));
        GLES20.glAttachShader(program, compile(GLES20.GL_FRAGMENT_SHADER, FRAGMENT));
        GLES20.glLinkProgram(program);
        aPos = GLES20.glGetAttribLocation(program, "aPos");
        aUv = GLES20.glGetAttribLocation(program, "aUv");
        aLight = GLES20.glGetAttribLocation(program, "aLight");
        uMatrix = GLES20.glGetUniformLocation(program, "uMatrix");
        uEye = GLES20.glGetUniformLocation(program, "uEye");
        uDay = GLES20.glGetUniformLocation(program, "uDay");
        uSky = GLES20.glGetUniformLocation(program, "uSky");
        uFar = GLES20.glGetUniformLocation(program, "uFar");

        int[] texture = new int[1];
        GLES20.glGenTextures(1, texture, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture[0]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
        // Uploaded as raw bytes to keep straight (not premultiplied) alpha.
        ByteBuffer rgba = ByteBuffer.allocateDirect(Atlas.SIZE * Atlas.SIZE * 4).order(ByteOrder.nativeOrder());
        for (int c : Atlas.pixels()) rgba.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) (c >>> 24));
        rgba.position(0);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, Atlas.SIZE, Atlas.SIZE, 0,
                GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, rgba);
        shown = null; // a new GL context invalidates every buffer
        java.util.Arrays.fill(chunks, null);
        last = 0;
    }

    @Override
    public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        aspect = (float) width / Math.max(1, height);
    }

    @Override
    public void onDrawFrame(GL10 gl) {
        long now = System.nanoTime();
        float dt = last == 0 ? 0.016f : (now - last) / 1e9f;
        last = now;
        synchronized (app) {
            Runnable work;
            while ((work = queue.poll()) != null) work.run();
            app.frame(dt);
            render(app.game);
        }
    }

    private void forget() {
        for (Chunk c : chunks) if (c != null) GLES20.glDeleteBuffers(2, c.vbo, 0);
        java.util.Arrays.fill(chunks, null);
    }

    private void render(Game game) {
        if (game != shown) {
            forget();
            shown = game;
            if (game != null) game.world.markAll();
        }
        float day = game == null ? 1 : game.daylight();
        float[] sky = Camera.sky(day);
        GLES20.glClearColor(sky[0], sky[1], sky[2], 1);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        if (game == null) return;

        float far = app.settings.renderDistance * World.CHUNK;
        double ex = game.player.x, ey = game.eyeY(), ez = game.player.z;
        rebuild(game.world, ex, ez, far);

        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(program);
        float fov = game.sprinting ? 1.32f : 1.22f;
        GLES20.glUniformMatrix4fv(uMatrix, 1, false,
                Camera.viewProjection(aspect, fov, far + 64, ex, ey, ez, game.player.yaw, game.pitch), 0);
        GLES20.glUniform3f(uEye, (float) ex, (float) ey, (float) ez);
        GLES20.glUniform1f(uDay, day);
        GLES20.glUniform3f(uSky, sky[0], sky[1], sky[2]);
        GLES20.glUniform1f(uFar, far);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aUv);
        GLES20.glEnableVertexAttribArray(aLight);

        draw(0, ex, ez, far);

        moving.clear();
        for (Mob m : game.mobs) {
            if (Math.hypot(m.x - ex, m.z - ez) < far) Mesher.mob(moving, game.world, m);
        }
        for (Game.Peer p : game.peers) Mesher.peer(moving, game.world, p);
        if (game.target != null) {
            Mesher.outline(moving, game.target[0], game.target[1], game.target[2], game.breakProgress);
        }
        drawMoving();

        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        draw(1, ex, ez, far);
        GLES20.glDepthMask(true);
    }

    private static double distance(int index, double ex, double ez) {
        return Math.hypot((index % World.CX + 0.5) * World.CHUNK - ex, (index / World.CX + 0.5) * World.CHUNK - ez);
    }

    private void rebuild(World world, double ex, double ez, float far) {
        for (int n = 0; n < REBUILDS_PER_FRAME; n++) {
            int best = -1;
            double nearest = far + World.CHUNK;
            for (int i = 0; i < chunks.length; i++) {
                double d = distance(i, ex, ez);
                if (d < nearest && (world.dirty[i] || chunks[i] == null || !chunks[i].built)) {
                    best = i;
                    nearest = d;
                }
            }
            if (best < 0) return;
            Chunk c = chunks[best];
            if (c == null) {
                c = chunks[best] = new Chunk();
                GLES20.glGenBuffers(2, c.vbo, 0);
            }
            Mesher.chunk(world, best % World.CX, best / World.CX, solid, water);
            upload(c, 0, solid);
            upload(c, 1, water);
            c.built = true;
            world.dirty[best] = false;
        }
    }

    private FloatBuffer fill(FloatList data) {
        if (scratch.capacity() < data.size) scratch = floats(data.size * 2);
        scratch.clear();
        scratch.put(data.data, 0, data.size);
        scratch.position(0);
        return scratch;
    }

    private void upload(Chunk c, int layer, FloatList data) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, c.vbo[layer]);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, fill(data), GLES20.GL_STATIC_DRAW);
        c.count[layer] = data.size / Mesher.STRIDE;
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    private void draw(int layer, double ex, double ez, float far) {
        int stride = Mesher.STRIDE * 4;
        for (int i = 0; i < chunks.length; i++) {
            Chunk c = chunks[i];
            if (c == null || c.count[layer] == 0 || distance(i, ex, ez) > far + World.CHUNK) continue;
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, c.vbo[layer]);
            GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, 0);
            GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, stride, 12);
            GLES20.glVertexAttribPointer(aLight, 2, GLES20.GL_FLOAT, false, stride, 20);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, c.count[layer]);
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
    }

    private void drawMoving() {
        if (moving.size == 0) return;
        int stride = Mesher.STRIDE * 4;
        FloatBuffer b = fill(moving);
        b.position(0);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, b);
        b.position(3);
        GLES20.glVertexAttribPointer(aUv, 2, GLES20.GL_FLOAT, false, stride, b);
        b.position(5);
        GLES20.glVertexAttribPointer(aLight, 2, GLES20.GL_FLOAT, false, stride, b);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, moving.size / Mesher.STRIDE);
    }
}
