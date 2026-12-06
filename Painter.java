package com.terravox.core;

/** The few drawing operations a platform must provide for menus and the HUD. Colours are ARGB. */
public interface Painter {
    void rect(float x, float y, float w, float h, int color);

    void circle(float cx, float cy, float r, int color);

    /** Text centred on (cx, cy), shrunk if wider than maxWidth. */
    void text(String s, float cx, float cy, float size, int color, float maxWidth);

    /** One atlas tile scaled to a square. */
    void tile(int tile, float x, float y, float size);
}
