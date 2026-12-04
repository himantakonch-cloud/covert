package com.assamconverter.scanner;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;

/**
 * The glass look: a soft colourful background with see-through panels on top.
 * Each panel = a light see-through fill + a shine across the top + a thin bright edge.
 */
final class Glass {
    private Glass() {}

    static boolean night(Context c) {
        return (c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    /** see-through panel for cards, rows and buttons */
    static Drawable panel(Context c, float radiusDp) {
        boolean n = night(c);
        return layers(c, radiusDp,
                new int[]{n ? 0x1FFFFFFF : 0xA6FFFFFF, n ? 0x12FFFFFF : 0x8CFFFFFF},
                new int[]{n ? 0x1AFFFFFF : 0x80FFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                n ? 0x2EFFFFFF : 0xE6FFFFFF);
    }

    /** coloured glass, e.g. the main Scan button and the icon tiles */
    static Drawable tinted(Context c, int from, int to, float radiusDp) {
        return layers(c, radiusDp,
                new int[]{from, to},
                new int[]{0x66FFFFFF, 0x14FFFFFF, 0x00FFFFFF},
                0x73FFFFFF);
    }

    /** small coloured chip (status labels) */
    static Drawable chip(Context c, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setColor((color & 0x00FFFFFF) | (night(c) ? 0x33000000 : 0x24000000));
        g.setCornerRadius(Ui.dp(c, 20));
        g.setStroke(Ui.dp(c, 1), (color & 0x00FFFFFF) | 0x40000000);
        return g;
    }

    private static Drawable layers(Context c, float radiusDp, int[] fill, int[] shine, int edge) {
        float r = Ui.dp(c, radiusDp);
        GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TL_BR, fill);
        base.setCornerRadius(r);
        GradientDrawable top = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, shine);
        top.setCornerRadius(r);
        GradientDrawable rim = new GradientDrawable();
        rim.setColor(0x00000000);
        rim.setCornerRadius(r);
        rim.setStroke(Math.max(1, Ui.dp(c, 1)), edge);
        return new LayerDrawable(new Drawable[]{base, top, rim});
    }

    /** a glass icon: coloured rounded square with a shine and a white symbol */
    static FrameLayout icon(Context c, int res, int from, int to, int sizeDp, int glyphDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(tinted(c, from, to, sizeDp * 0.3f));
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setColorFilter(0xFFFFFFFF);
        f.addView(i, new FrameLayout.LayoutParams(Ui.dp(c, glyphDp), Ui.dp(c, glyphDp), Gravity.CENTER));
        f.setLayoutParams(Ui.lp(Ui.dp(c, sizeDp), Ui.dp(c, sizeDp)));
        return f;
    }

    /** the screen background: a gentle gradient with big soft colour blobs (looks like light behind frosted glass) */
    static final class Backdrop extends Drawable {
        private final boolean night;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Backdrop(Context c) { night = night(c); }

        @Override public void draw(Canvas cv) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            p.setShader(new LinearGradient(0, 0, w * 0.3f, h, night ? 0xFF130F0C : 0xFFFFF5EC, night ? 0xFF15111D : 0xFFF5F0FA, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            if (night) {
                blob(cv, w * 0.05f, h * 0.05f, w * 0.85f, 0x66FF6B2D);
                blob(cv, w * 1.0f, h * 0.30f, w * 0.75f, 0x4DB0407A);
                blob(cv, w * 0.10f, h * 0.70f, w * 0.85f, 0x401F8A7A);
                blob(cv, w * 0.95f, h * 0.98f, w * 0.70f, 0x403D4FB0);
            } else {
                blob(cv, w * 0.05f, h * 0.04f, w * 0.85f, 0x80FF8A4C);
                blob(cv, w * 1.0f, h * 0.30f, w * 0.75f, 0x66FF9EC4);
                blob(cv, w * 0.10f, h * 0.72f, w * 0.85f, 0x5582D9C8);
                blob(cv, w * 0.95f, h * 0.98f, w * 0.70f, 0x59FFC46B);
            }
        }

        private void blob(Canvas cv, float x, float y, float r, int color) {
            p.setShader(new RadialGradient(x, y, r, new int[]{color, (color & 0x00FFFFFF) | ((color >>> 25) << 24), color & 0x00FFFFFF}, new float[]{0f, 0.45f, 1f}, Shader.TileMode.CLAMP));
            cv.drawCircle(x, y, r, p);
        }

        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }
}
