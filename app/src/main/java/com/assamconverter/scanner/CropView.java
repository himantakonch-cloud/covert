package com.assamconverter.scanner;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Shows one page with a crop frame. Drag a corner or an edge to change the frame,
 * drag inside it to move it. The frame is kept as fractions (0–1) of the picture.
 */
final class CropView extends View {
    private Bitmap bm;
    /** crop frame as fractions of the picture: left, top, right, bottom */
    final RectF crop = new RectF(0, 0, 1, 1);
    private final RectF img = new RectF();
    private final Paint pic = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint dim = new Paint(), frame = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(Paint.ANTI_ALIAS_FLAG), knob = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private int grab = 0;           // which part is being dragged: bit 1 left, 2 top, 4 right, 8 bottom, 16 whole frame
    private float lastX, lastY;
    private Runnable onChange;

    CropView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        dim.setColor(0x99000000);
        frame.setColor(0xFFFFFFFF); frame.setStyle(Paint.Style.STROKE); frame.setStrokeWidth(2 * d);
        grid.setColor(0x66FFFFFF); grid.setStrokeWidth(1 * d);
        knob.setColor(0xFFFF8A3D); knob.setStyle(Paint.Style.STROKE); knob.setStrokeWidth(4 * d); knob.setStrokeCap(Paint.Cap.ROUND);
        setContentDescription("Page with crop frame. Drag the corners to crop.");
    }

    void setBitmap(Bitmap b) { bm = b; requestLayout(); invalidate(); }
    void setOnChange(Runnable r) { onChange = r; }
    boolean cropped() { return crop.left > .005f || crop.top > .005f || crop.right < .995f || crop.bottom < .995f; }
    void reset() { crop.set(0, 0, 1, 1); invalidate(); if (onChange != null) onChange.run(); }

    /** turn the frame together with the picture (90° clockwise or anticlockwise) */
    void turnFrame(boolean right) {
        RectF r = new RectF(crop);
        if (right) crop.set(1 - r.bottom, r.left, 1 - r.top, r.right);
        else crop.set(r.top, 1 - r.right, r.bottom, 1 - r.left);
    }

    private void layoutImage() {
        img.setEmpty();
        if (bm == null || getWidth() == 0) return;
        float pad = 22 * d;
        float aw = getWidth() - 2 * pad, ah = getHeight() - 2 * pad;
        float k = Math.min(aw / bm.getWidth(), ah / bm.getHeight());
        float w = bm.getWidth() * k, h = bm.getHeight() * k;
        img.set((getWidth() - w) / 2, (getHeight() - h) / 2, (getWidth() + w) / 2, (getHeight() + h) / 2);
    }

    private RectF frameRect() {
        return new RectF(img.left + crop.left * img.width(), img.top + crop.top * img.height(),
                img.left + crop.right * img.width(), img.top + crop.bottom * img.height());
    }

    @Override protected void onDraw(Canvas c) {
        layoutImage();
        if (bm == null || img.isEmpty()) return;
        c.drawBitmap(bm, null, img, pic);
        RectF f = frameRect();
        // dim what will be cut away
        c.drawRect(img.left, img.top, img.right, f.top, dim);
        c.drawRect(img.left, f.bottom, img.right, img.bottom, dim);
        c.drawRect(img.left, f.top, f.left, f.bottom, dim);
        c.drawRect(f.right, f.top, img.right, f.bottom, dim);
        // thirds
        for (int i = 1; i < 3; i++) {
            float x = f.left + f.width() * i / 3, y = f.top + f.height() * i / 3;
            c.drawLine(x, f.top, x, f.bottom, grid);
            c.drawLine(f.left, y, f.right, y, grid);
        }
        c.drawRect(f, frame);
        // corner and edge handles
        float L = Math.min(22 * d, Math.min(f.width(), f.height()) / 3);
        Path p = new Path();
        p.moveTo(f.left, f.top + L); p.lineTo(f.left, f.top); p.lineTo(f.left + L, f.top);
        p.moveTo(f.right - L, f.top); p.lineTo(f.right, f.top); p.lineTo(f.right, f.top + L);
        p.moveTo(f.right, f.bottom - L); p.lineTo(f.right, f.bottom); p.lineTo(f.right - L, f.bottom);
        p.moveTo(f.left + L, f.bottom); p.lineTo(f.left, f.bottom); p.lineTo(f.left, f.bottom - L);
        float cx = f.centerX(), cy = f.centerY(), m = L / 2;
        p.moveTo(cx - m, f.top); p.lineTo(cx + m, f.top);
        p.moveTo(cx - m, f.bottom); p.lineTo(cx + m, f.bottom);
        p.moveTo(f.left, cy - m); p.lineTo(f.left, cy + m);
        p.moveTo(f.right, cy - m); p.lineTo(f.right, cy + m);
        c.drawPath(p, knob);
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (bm == null || img.isEmpty()) return false;
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                RectF f = frameRect();
                float t = 28 * d;
                grab = 0;
                if (Math.abs(x - f.left) < t && y > f.top - t && y < f.bottom + t) grab |= 1;
                if (Math.abs(x - f.right) < t && y > f.top - t && y < f.bottom + t) grab |= 4;
                if (Math.abs(y - f.top) < t && x > f.left - t && x < f.right + t) grab |= 2;
                if (Math.abs(y - f.bottom) < t && x > f.left - t && x < f.right + t) grab |= 8;
                if ((grab & 5) == 5) grab &= Math.abs(x - f.left) < Math.abs(x - f.right) ? ~4 : ~1;
                if ((grab & 10) == 10) grab &= Math.abs(y - f.top) < Math.abs(y - f.bottom) ? ~8 : ~2;
                if (grab == 0 && f.contains(x, y)) grab = 16;
                lastX = x; lastY = y;
                if (grab != 0 && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                return grab != 0;
            }
            case MotionEvent.ACTION_MOVE: {
                if (grab == 0) return false;
                float dx = (x - lastX) / img.width(), dy = (y - lastY) / img.height();
                lastX = x; lastY = y;
                float min = 0.1f;
                if (grab == 16) {
                    dx = Math.max(-crop.left, Math.min(1 - crop.right, dx));
                    dy = Math.max(-crop.top, Math.min(1 - crop.bottom, dy));
                    crop.offset(dx, dy);
                } else {
                    if ((grab & 1) != 0) crop.left = Math.max(0, Math.min(crop.right - min, crop.left + dx));
                    if ((grab & 4) != 0) crop.right = Math.min(1, Math.max(crop.left + min, crop.right + dx));
                    if ((grab & 2) != 0) crop.top = Math.max(0, Math.min(crop.bottom - min, crop.top + dy));
                    if ((grab & 8) != 0) crop.bottom = Math.min(1, Math.max(crop.top + min, crop.bottom + dy));
                }
                invalidate();
                return true;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (grab != 0 && onChange != null) onChange.run();
                grab = 0;
                return true;
        }
        return false;
    }
}
