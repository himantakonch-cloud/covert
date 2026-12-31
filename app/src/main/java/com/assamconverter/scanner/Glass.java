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
 * The glass look (1.5.0 "Graphite + orange"): a calm grey background with a soft warm glow,
 * see-through panels on top, graphite for the main actions and Assam Converter orange as the one accent.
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

    /** a quiet glass icon: neutral frosted square with a coloured symbol (ink by default) */
    static FrameLayout mono(Context c, int res, int glyphColor, int sizeDp, int glyphDp) {
        boolean n = night(c);
        FrameLayout f = new FrameLayout(c);
        f.setBackground(layers(c, sizeDp * 0.3f,
                new int[]{n ? 0x1FFFFFFF : 0x1A1E2028, n ? 0x0FFFFFFF : 0x0D1E2028},
                new int[]{n ? 0x1AFFFFFF : 0x80FFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                n ? 0x26FFFFFF : 0xA6FFFFFF));
        ImageView i = new ImageView(c);
        i.setImageResource(res);
        i.setColorFilter(glyphColor);
        f.addView(i, new FrameLayout.LayoutParams(Ui.dp(c, glyphDp), Ui.dp(c, glyphDp), Gravity.CENTER));
        f.setLayoutParams(Ui.lp(Ui.dp(c, sizeDp), Ui.dp(c, sizeDp)));
        return f;
    }

    /** graphite glass, always dark: the big Scan card and the app logo */
    static Drawable graphite(Context c, float radiusDp) { return graphite(c, radiusDp, true); }

    static Drawable graphite(Context c, float radiusDp, boolean glowOn) {
        boolean n = night(c);
        Drawable g = layers(c, radiusDp,
                new int[]{n ? 0xFF33363F : 0xFF2E313A, n ? 0xFF1E2026 : 0xFF1A1C22},
                new int[]{0x24FFFFFF, 0x05FFFFFF, 0x00FFFFFF},
                n ? 0x2EFFFFFF : 0x33FFFFFF);
        if (!glowOn) return g;
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setColors(new int[]{0x55FF8A4C, 0x00FF8A4C});
        glow.setGradientCenter(1f, 0f);
        glow.setGradientRadius(Ui.dp(c, 230));
        glow.setCornerRadius(Ui.dp(c, radiusDp));
        return new LayerDrawable(new Drawable[]{g, glow});
    }

    /** the main button colour: graphite in light mode, soft white in dark mode */
    static Drawable primary(Context c, float radiusDp) {
        return night(c)
                ? layers(c, radiusDp, new int[]{0xFFF4F2EE, 0xFFDDDBD6}, new int[]{0x66FFFFFF, 0x00FFFFFF, 0x00FFFFFF}, 0x80FFFFFF)
                : layers(c, radiusDp, new int[]{0xFF2E313A, 0xFF17191E}, new int[]{0x26FFFFFF, 0x05FFFFFF, 0x00FFFFFF}, 0x33FFFFFF);
    }

    /** brand orange pill: the one accent ("Start scan") */
    static Drawable orange(Context c, float radiusDp) {
        return layers(c, radiusDp, new int[]{0xFFFF9A5C, 0xFFEC4F35}, new int[]{0x59FFFFFF, 0x0AFFFFFF, 0x00FFFFFF}, 0x66FFFFFF);
    }

    /** drawing for the Scan card: a white page inside orange corner frames with a glowing scan line */
    static final class DocArt extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float d;
        DocArt(Context c) { d = c.getResources().getDisplayMetrics().density; }
        @Override public void draw(Canvas cv) {
            Rect b = getBounds();
            float w = b.width(), h = b.height(), x0 = b.left, y0 = b.top;
            // page
            cv.save();
            cv.rotate(-5, x0 + w / 2, y0 + h / 2);
            float px = x0 + w * 0.15f, py = y0 + h * 0.10f, pw = w * 0.70f, ph = h * 0.80f;
            p.setStyle(Paint.Style.FILL);
            p.setShader(null);
            p.setColor(0x40000000);
            cv.drawRoundRect(px + 2 * d, py + 6 * d, px + pw + 2 * d, py + ph + 6 * d, 8 * d, 8 * d, p);
            p.setColor(0xFFFCFBF9);
            cv.drawRoundRect(px, py, px + pw, py + ph, 8 * d, 8 * d, p);
            float lx = px + pw * 0.13f, lw = pw * 0.74f, ly = py + ph * 0.13f;
            p.setColor(0xFFF3B08E);
            cv.drawRoundRect(lx, ly, lx + lw * 0.55f, ly + 5 * d, 3 * d, 3 * d, p);
            p.setColor(0xFFE4E3E8);
            float[] len = {1f, 1f, 0.8f, 1f, 0.6f, 1f, 0.75f};
            for (int i = 0; i < len.length; i++) {
                float y = ly + 11 * d + i * 7.5f * d;
                if (y > py + ph - 8 * d) break;
                cv.drawRoundRect(lx, y, lx + lw * len[i], y + 3.5f * d, 2 * d, 2 * d, p);
            }
            cv.restore();
            // orange corner frames
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(2.6f * d);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0xFFFF9A5C);
            float k = 14 * d, i = 2 * d;
            float l = x0 + i, t = y0 + i, r = x0 + w - i, bt = y0 + h - i;
            cv.drawLine(l, t, l + k, t, p); cv.drawLine(l, t, l, t + k, p);
            cv.drawLine(r, t, r - k, t, p); cv.drawLine(r, t, r, t + k, p);
            cv.drawLine(l, bt, l + k, bt, p); cv.drawLine(l, bt, l, bt - k, p);
            cv.drawLine(r, bt, r - k, bt, p); cv.drawLine(r, bt, r, bt - k, p);
            // glowing scan line
            float sy = y0 + h * 0.44f;
            p.setStyle(Paint.Style.FILL);
            p.setShader(new LinearGradient(0, sy - 9 * d, 0, sy + 9 * d, new int[]{0x00FF8A4C, 0x66FF8A4C, 0x00FF8A4C}, null, Shader.TileMode.CLAMP));
            cv.drawRect(x0 + 3 * d, sy - 9 * d, x0 + w - 3 * d, sy + 9 * d, p);
            p.setShader(null);
            p.setColor(0xFFFFB487);
            cv.drawRoundRect(x0 + 3 * d, sy - 1.3f * d, x0 + w - 3 * d, sy + 1.3f * d, 2 * d, 2 * d, p);
        }
        @Override public void setAlpha(int a) {}
        @Override public void setColorFilter(ColorFilter f) {}
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** the screen background: a gentle gradient with big soft colour blobs (looks like light behind frosted glass) */
    static final class Backdrop extends Drawable {
        private final boolean night;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Backdrop(Context c) { night = night(c); }

        @Override public void draw(Canvas cv) {
            Rect b = getBounds();
            float w = b.width(), h = b.height();
            p.setShader(new LinearGradient(0, 0, w * 0.3f, h, night ? 0xFF0E0F13 : 0xFFF4F3F1, night ? 0xFF0B0C0F : 0xFFEDEDEF, Shader.TileMode.CLAMP));
            cv.drawRect(b, p);
            if (night) {
                blob(cv, w * 0.05f, h * 0.04f, w * 0.85f, 0x26FF7A3C);
                blob(cv, w * 1.0f, h * 0.32f, w * 0.80f, 0x663A3E4A);
                blob(cv, w * 0.05f, h * 0.66f, w * 0.85f, 0x5C333743);
                blob(cv, w * 0.95f, h * 0.98f, w * 0.70f, 0x14FF8A4C);
            } else {
                blob(cv, w * 0.05f, h * 0.04f, w * 0.85f, 0x52FF9A5C);
                blob(cv, w * 1.0f, h * 0.30f, w * 0.80f, 0x80C9CBD3);
                blob(cv, w * 0.05f, h * 0.68f, w * 0.85f, 0x70B7BBC6);
                blob(cv, w * 0.95f, h * 0.98f, w * 0.70f, 0x40E8B08F);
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
