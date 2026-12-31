package com.assamconverter.scanner;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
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

    // ---- "Remove marks": strokes painted in the paper colour, kept as fractions of the picture
    static final class Stroke {
        final java.util.ArrayList<float[]> pts = new java.util.ArrayList<>();   // {x, y} as fractions 0–1
        final float size;   // brush width as a fraction of the picture's longer side
        final int color;
        Stroke(float size, int color) { this.size = size; this.color = color; }
    }
    final java.util.ArrayList<Stroke> strokes = new java.util.ArrayList<>();
    private boolean erase = false;
    private float brush = 0.035f;
    private int paperColor = 0xFFFFFFFF;
    private ColorFilter look;
    private Stroke cur;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float ringX = -1, ringY = -1;

    void setErase(boolean on) { erase = on; ringX = -1; invalidate(); }
    void setBrush(float fraction) { brush = fraction; }
    void setPaper(int color) { paperColor = color; }
    void setLook(ColorFilter f) { look = f; pic.setColorFilter(f); invalidate(); }
    boolean undoStroke() { if (strokes.isEmpty()) return false; strokes.remove(strokes.size() - 1); invalidate(); return true; }

    /** paint the strokes onto a picture of size w × h (the same turned picture the fractions refer to) */
    static void paint(Canvas cv, java.util.List<Stroke> list, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND);
        float side = Math.max(w, h);
        for (Stroke s : list) {
            p.setColor(s.color);
            p.setStrokeWidth(Math.max(1f, s.size * side));
            if (s.pts.size() == 1) {
                p.setStyle(Paint.Style.FILL);
                cv.drawCircle(s.pts.get(0)[0] * w, s.pts.get(0)[1] * h, s.size * side / 2, p);
                p.setStyle(Paint.Style.STROKE);
                continue;
            }
            Path path = new Path();
            for (int i = 0; i < s.pts.size(); i++) {
                float[] q = s.pts.get(i);
                if (i == 0) path.moveTo(q[0] * w, q[1] * h); else path.lineTo(q[0] * w, q[1] * h);
            }
            cv.drawPath(path, p);
        }
    }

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
        for (Stroke st : strokes) for (float[] q : st.pts) {
            float x = q[0], y = q[1];
            if (right) { q[0] = 1 - y; q[1] = x; } else { q[0] = y; q[1] = 1 - x; }
        }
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
        if (!strokes.isEmpty()) {
            c.save();
            c.clipRect(img);
            c.translate(img.left, img.top);
            ink.setColorFilter(look);
            paintLive(c);
            c.restore();
        }
        RectF f = frameRect();
        if (erase) {
            // only a thin frame while removing marks, plus the brush ring under the finger
            frame.setAlpha(110);
            c.drawRect(f, frame);
            frame.setAlpha(255);
            if (ringX >= 0) {
                ring.setStyle(Paint.Style.STROKE); ring.setStrokeWidth(2 * d); ring.setColor(0xFFFF8A3D);
                c.drawCircle(ringX, ringY, brush * Math.max(img.width(), img.height()) / 2, ring);
            }
            return;
        }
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

    private void paintLive(Canvas c) {
        ink.setStyle(Paint.Style.STROKE); ink.setStrokeCap(Paint.Cap.ROUND); ink.setStrokeJoin(Paint.Join.ROUND);
        float w = img.width(), h = img.height(), side = Math.max(w, h);
        for (Stroke s : strokes) {
            ink.setColor(s.color);
            if (s.pts.size() == 1) {
                ink.setStyle(Paint.Style.FILL);
                c.drawCircle(s.pts.get(0)[0] * w, s.pts.get(0)[1] * h, s.size * side / 2, ink);
                ink.setStyle(Paint.Style.STROKE);
                continue;
            }
            ink.setStrokeWidth(Math.max(1f, s.size * side));
            Path path = new Path();
            for (int i = 0; i < s.pts.size(); i++) {
                float[] q = s.pts.get(i);
                if (i == 0) path.moveTo(q[0] * w, q[1] * h); else path.lineTo(q[0] * w, q[1] * h);
            }
            c.drawPath(path, ink);
        }
    }

    private boolean eraseTouch(MotionEvent e) {
        float x = e.getX(), y = e.getY();
        float fx = (x - img.left) / img.width(), fy = (y - img.top) / img.height();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                cur = new Stroke(brush, paperColor);
                cur.pts.add(new float[]{fx, fy});
                strokes.add(cur);
                break;
            case MotionEvent.ACTION_MOVE:
                if (cur != null) cur.pts.add(new float[]{fx, fy});
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                cur = null; ringX = -1;
                invalidate();
                if (onChange != null) onChange.run();
                return true;
        }
        ringX = x; ringY = y;
        invalidate();
        return true;
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (bm == null || img.isEmpty()) return false;
        if (erase) return eraseTouch(e);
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
