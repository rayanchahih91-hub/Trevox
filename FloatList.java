package com.terravox.core;

/** Growable float array used to build vertex data without boxing. */
public final class FloatList {
    public float[] data = new float[4096];
    public int size;

    public void add(float... v) {
        if (size + v.length > data.length) data = java.util.Arrays.copyOf(data, (size + v.length) * 2);
        System.arraycopy(v, 0, data, size, v.length);
        size += v.length;
    }

    public void clear() { size = 0; }
}
