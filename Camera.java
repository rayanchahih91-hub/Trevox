package com.terravox.core;

/** Column-major view-projection matrix, shared by every renderer. */
public final class Camera {
    private Camera() {}

    public static float[] viewProjection(float aspect, float fovY, float far,
            double ex, double ey, double ez, float yaw, float pitch) {
        float f = (float) (1 / Math.tan(fovY / 2)), near = 0.08f;
        float[] proj = new float[16];
        proj[0] = f / aspect;
        proj[5] = f;
        proj[10] = (far + near) / (near - far);
        proj[11] = -1;
        proj[14] = 2 * far * near / (near - far);
        float cy = (float) Math.cos(yaw), sy = (float) Math.sin(yaw);
        float cp = (float) Math.cos(pitch), sp = (float) Math.sin(pitch);
        // view = rotateX(-pitch) * rotateY(yaw) * translate(-eye)
        float[] view = {
            cy, -sp * sy, -cp * sy, 0,
            0, cp, -sp, 0,
            sy, sp * cy, cp * cy, 0,
            0, 0, 0, 1
        };
        for (int r = 0; r < 3; r++) {
            view[12 + r] = (float) -(view[r] * ex + view[4 + r] * ey + view[8 + r] * ez);
        }
        float[] out = new float[16];
        for (int c = 0; c < 4; c++)
            for (int r = 0; r < 4; r++)
                for (int k = 0; k < 4; k++) out[c * 4 + r] += proj[k * 4 + r] * view[c * 4 + k];
        return out;
    }

    /** Sky colour for a daylight value, as {r,g,b}. */
    public static float[] sky(float daylight) {
        float t = (daylight - 0.22f) / 0.78f;
        float dusk = Math.max(0, 1 - Math.abs(t - 0.4f) * 3);
        return new float[] {0.02f + 0.48f * t + 0.35f * dusk, 0.04f + 0.66f * t + 0.05f * dusk, 0.1f + 0.86f * t - 0.1f * dusk};
    }
}
