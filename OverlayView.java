package com.terravox.android;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

import com.terravox.core.App;
import com.terravox.core.Atlas;
import com.terravox.core.Painter;

/** Draws HUD and menus and forwards every finger to the game. */
@SuppressLint("ViewConstructor")
public class OverlayView extends View implements Painter {
    private final App app;
    private final Paint fill = new Paint();
    private final Paint round = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pixel = new Paint();
    private final Bitmap atlas;
    private final Rect source = new Rect();
    private final RectF target = new RectF();
    private Canvas canvas;

    public OverlayView(Context context, App app) {
        super(context);
        this.app = app;
        atlas = Bitmap.createBitmap(Atlas.pixels(), Atlas.SIZE, Atlas.SIZE, Bitmap.Config.ARGB_8888);
        text.setTextAlign(Paint.Align.CENTER);
        text.setTypeface(Typeface.DEFAULT_BOLD);
        pixel.setFilterBitmap(false);
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        synchronized (app) { app.resize(w, h); }
    }

    @Override
    protected void onDraw(Canvas c) {
        canvas = c;
        synchronized (app) { app.draw(this); }
        postInvalidateOnAnimation();
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        synchronized (app) {
            int i = e.getActionIndex();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN:
                    app.pointerDown(e.getPointerId(i), e.getX(i), e.getY(i));
                    break;
                case MotionEvent.ACTION_MOVE:
                    for (int k = 0; k < e.getPointerCount(); k++) {
                        app.pointerMove(e.getPointerId(k), e.getX(k), e.getY(k));
                    }
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                    app.pointerUp(e.getPointerId(i), e.getX(i), e.getY(i));
                    break;
                case MotionEvent.ACTION_CANCEL:
                    app.pointerCancel();
                    break;
                default:
                    break;
            }
        }
        return true;
    }

    @Override
    public void rect(float x, float y, float w, float h, int color) {
        fill.setColor(color);
        canvas.drawRect(x, y, x + w, y + h, fill);
    }

    @Override
    public void circle(float cx, float cy, float r, int color) {
        round.setColor(color);
        canvas.drawCircle(cx, cy, r, round);
    }

    @Override
    public void text(String s, float cx, float cy, float size, int color, float maxWidth) {
        text.setTextSize(size);
        float width = text.measureText(s);
        if (width > maxWidth) text.setTextSize(size * maxWidth / width);
        float baseline = cy - (text.ascent() + text.descent()) / 2;
        text.setColor(0xB0000000);
        canvas.drawText(s, cx + 2, baseline + 2, text);
        text.setColor(color);
        canvas.drawText(s, cx, baseline, text);
    }

    @Override
    public void tile(int tile, float x, float y, float size) {
        int sx = tile % Atlas.GRID * Atlas.TILE, sy = tile / Atlas.GRID * Atlas.TILE;
        source.set(sx, sy, sx + Atlas.TILE, sy + Atlas.TILE);
        target.set(x, y, x + size, y + size);
        canvas.drawBitmap(atlas, source, target, pixel);
    }
}
