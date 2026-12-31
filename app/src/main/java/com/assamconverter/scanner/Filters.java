package com.assamconverter.scanner;

import android.graphics.Bitmap;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;

/**
 * Page colour looks (1.5.1): Original, Clean (shadows and grey paper become white),
 * Grey, Black & white, Bright colour. Plus brightness / contrast as a colour matrix.
 * The page is first "flattened": each pixel is divided by the paper brightness around it,
 * so shadows, uneven light and yellow paper turn white while the ink stays.
 */
final class Filters {
    private Filters() {}

    static final int ORIGINAL = 0, CLEAN = 1, GREY = 2, BW = 3, VIVID = 4;
    static final String[] NAMES = {"Original", "Clean", "Grey", "Black & white", "Bright colour"};

    /** a new bitmap with the look applied (the source is not changed); ORIGINAL returns a copy */
    static Bitmap apply(Bitmap src, int look) {
        Bitmap out = src.copy(Bitmap.Config.ARGB_8888, true);
        if (look == ORIGINAL) return out;
        int w = out.getWidth(), h = out.getHeight();
        // paper brightness map: shrink hard (ink disappears into the average), then brighten a little
        int bw = Math.max(2, w / 28), bh = Math.max(2, h / 28);
        Bitmap small = Bitmap.createScaledBitmap(src, bw, bh, true);
        int[] bg = new int[bw * bh];
        small.getPixels(bg, 0, bw, 0, 0, bw, bh);
        small.recycle();
        maxBlur(bg, bw, bh);

        int[] row = new int[w];
        float sx = (bw - 1f) / Math.max(1, w - 1), sy = (bh - 1f) / Math.max(1, h - 1);
        for (int y = 0; y < h; y++) {
            out.getPixels(row, 0, w, 0, y, w, 1);
            float fy = y * sy; int y0 = (int) fy, y1 = Math.min(bh - 1, y0 + 1); float ty = fy - y0;
            for (int x = 0; x < w; x++) {
                float fx = x * sx; int x0 = (int) fx, x1 = Math.min(bw - 1, x0 + 1); float tx = fx - x0;
                int a = bg[y0 * bw + x0], b = bg[y0 * bw + x1], c = bg[y1 * bw + x0], d = bg[y1 * bw + x1];
                float br = lerp2((a >> 16) & 255, (b >> 16) & 255, (c >> 16) & 255, (d >> 16) & 255, tx, ty);
                float bgg = lerp2((a >> 8) & 255, (b >> 8) & 255, (c >> 8) & 255, (d >> 8) & 255, tx, ty);
                float bb = lerp2(a & 255, b & 255, c & 255, d & 255, tx, ty);
                int p = row[x];
                float r = ((p >> 16) & 255) * 255f / Math.max(40f, br);
                float g = ((p >> 8) & 255) * 255f / Math.max(40f, bgg);
                float bl = (p & 255) * 255f / Math.max(40f, bb);
                // push near-white to white, keep ink dark
                r = curve(r); g = curve(g); bl = curve(bl);
                int R, G, B;
                switch (look) {
                    case GREY: {
                        int l = clamp(0.299f * r + 0.587f * g + 0.114f * bl);
                        R = G = B = l; break;
                    }
                    case BW: {
                        float l = 0.299f * r + 0.587f * g + 0.114f * bl;
                        int v = l >= 205 ? 255 : l <= 165 ? 0 : clamp((l - 165) * 255f / 40f);
                        R = G = B = v; break;
                    }
                    case VIVID: {
                        float l = 0.299f * r + 0.587f * g + 0.114f * bl;
                        R = clamp(l + (r - l) * 1.45f); G = clamp(l + (g - l) * 1.45f); B = clamp(l + (bl - l) * 1.45f);
                        break;
                    }
                    default: R = clamp(r); G = clamp(g); B = clamp(bl);
                }
                row[x] = 0xFF000000 | (R << 16) | (G << 8) | B;
            }
            out.setPixels(row, 0, w, 0, y, w, 1);
        }
        return out;
    }

    /** brightness -100…100, contrast -100…100 as a colour matrix (null when both are 0) */
    static ColorMatrixColorFilter adjust(int brightness, int contrast) {
        if (brightness == 0 && contrast == 0) return null;
        float k = contrast >= 0 ? 1f + contrast / 100f : 1f + contrast / 160f;
        float off = 128f * (1 - k) + brightness * 0.9f;
        ColorMatrix m = new ColorMatrix(new float[]{
                k, 0, 0, 0, off,
                0, k, 0, 0, off,
                0, 0, k, 0, off,
                0, 0, 0, 1, 0});
        return new ColorMatrixColorFilter(m);
    }

    /** bake brightness / contrast into the bitmap, row by row (no second full-size copy) */
    static Bitmap bakeAdjust(Bitmap bm, int brightness, int contrast) {
        if (brightness == 0 && contrast == 0) return bm;
        Bitmap out = bm;
        if (!out.isMutable()) { out = bm.copy(Bitmap.Config.ARGB_8888, true); bm.recycle(); }
        float k = contrast >= 0 ? 1f + contrast / 100f : 1f + contrast / 160f;
        float off = 128f * (1 - k) + brightness * 0.9f;
        int[] lut = new int[256];
        for (int v = 0; v < 256; v++) lut[v] = clamp(v * k + off);
        int w = out.getWidth(), h = out.getHeight();
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            out.getPixels(row, 0, w, 0, y, w, 1);
            for (int x = 0; x < w; x++) {
                int p = row[x];
                row[x] = (p & 0xFF000000) | (lut[(p >> 16) & 255] << 16) | (lut[(p >> 8) & 255] << 8) | lut[p & 255];
            }
            out.setPixels(row, 0, w, 0, y, w, 1);
        }
        return out;
    }

    /** the colour of the paper (average of the brightest part of the page) — used to paint over marks */
    static int paper(Bitmap bm) {
        Bitmap s = Bitmap.createScaledBitmap(bm, 48, 64, true);
        int[] px = new int[48 * 64];
        s.getPixels(px, 0, 48, 0, 0, 48, 64);
        if (s != bm) s.recycle();
        int[] lum = new int[px.length];
        for (int i = 0; i < px.length; i++) lum[i] = luma(px[i]);
        int[] sorted = lum.clone();
        java.util.Arrays.sort(sorted);
        int cut = sorted[(int) (sorted.length * 0.70f)];
        long r = 0, g = 0, b = 0; int n = 0;
        for (int i = 0; i < px.length; i++) if (lum[i] >= cut) { r += (px[i] >> 16) & 255; g += (px[i] >> 8) & 255; b += px[i] & 255; n++; }
        if (n == 0) return 0xFFFFFFFF;
        return 0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
    }

    // ---- helpers

    /** spread the brightest nearby paper over darker spots (ink, lines) so the map is paper only */
    private static void maxBlur(int[] a, int w, int h) {
        int[] t = new int[a.length];
        for (int pass = 0; pass < 2; pass++) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int best = a[y * w + x], bl = luma(best);
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                    int xx = x + dx, yy = y + dy;
                    if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                    int v = a[yy * w + xx], l = luma(v);
                    if (l > bl) { bl = l; best = v; }
                }
                t[y * w + x] = best;
            }
            System.arraycopy(t, 0, a, 0, a.length);
        }
        // soften the steps
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int r = 0, g = 0, b = 0, n = 0;
            for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                int xx = x + dx, yy = y + dy;
                if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
                int v = a[yy * w + xx]; r += (v >> 16) & 255; g += (v >> 8) & 255; b += v & 255; n++;
            }
            t[y * w + x] = 0xFF000000 | ((r / n) << 16) | ((g / n) << 8) | (b / n);
        }
        System.arraycopy(t, 0, a, 0, a.length);
    }

    private static float curve(float v) {
        if (v >= 235) return 255;
        if (v <= 0) return 0;
        // gentle S: darker ink, whiter paper
        float t = v / 235f;
        return 255f * (t * t * (3 - 2 * t) * 0.55f + t * 0.45f);
    }

    private static float lerp2(int a, int b, int c, int d, float tx, float ty) {
        float top = a + (b - a) * tx, bot = c + (d - c) * tx;
        return top + (bot - top) * ty;
    }

    private static int luma(int p) { return (((p >> 16) & 255) * 77 + ((p >> 8) & 255) * 150 + (p & 255) * 29) >> 8; }
    private static int clamp(float v) { return v < 0 ? 0 : v > 255 ? 255 : (int) v; }
}
