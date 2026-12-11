package com.assamconverter.scanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Reading the scanner's pictures at a sensible size and turning them into JPEG for the PDF. */
final class Images {
    private Images() {}

    /** Decode a picture so its longer side is about maxSide pixels (never upscaled). */
    static Bitmap load(Context c, Uri uri, int maxSide) throws IOException {
        BitmapFactory.Options b = new BitmapFactory.Options();
        b.inJustDecodeBounds = true;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(in, null, b); }
        if (b.outWidth <= 0 || b.outHeight <= 0) throw new IOException("Could not read the scanned picture.");
        int sample = 1;
        while (Math.max(b.outWidth, b.outHeight) / (sample * 2) >= maxSide) sample *= 2;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap bm;
        try (InputStream in = c.getContentResolver().openInputStream(uri)) { bm = BitmapFactory.decodeStream(in, null, o); }
        if (bm == null) throw new IOException("Could not read the scanned picture.");
        int long0 = Math.max(bm.getWidth(), bm.getHeight());
        if (long0 > maxSide) {
            float k = maxSide / (float) long0;
            Bitmap s = Bitmap.createScaledBitmap(bm, Math.max(1, Math.round(bm.getWidth() * k)), Math.max(1, Math.round(bm.getHeight() * k)), true);
            if (s != bm) bm.recycle();
            bm = s;
        }
        return bm;
    }

    /** JPEG bytes with a white background (a PDF picture has no see-through parts). */
    static byte[] jpeg(Bitmap bm, int quality) {
        Bitmap src = bm;
        if (bm.hasAlpha()) {
            src = Bitmap.createBitmap(bm.getWidth(), bm.getHeight(), Bitmap.Config.ARGB_8888);
            Canvas cv = new Canvas(src);
            cv.drawColor(Color.WHITE);
            cv.drawBitmap(bm, 0, 0, new Paint(Paint.FILTER_BITMAP_FLAG));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64 * 1024, bm.getWidth() * bm.getHeight() / 4));
        src.compress(Bitmap.CompressFormat.JPEG, quality, out);
        if (src != bm) src.recycle();
        return out.toByteArray();
    }

    /** turn a picture clockwise by 0, 90, 180 or 270 degrees (the old one is recycled) */
    static Bitmap turn(Bitmap bm, int degrees) {
        int d = ((degrees % 360) + 360) % 360;
        if (d == 0) return bm;
        android.graphics.Matrix m = new android.graphics.Matrix();
        m.postRotate(d);
        Bitmap r = Bitmap.createBitmap(bm, 0, 0, bm.getWidth(), bm.getHeight(), m, true);
        if (r != bm) bm.recycle();
        return r;
    }

    /** a small preview for the list */
    static Bitmap thumb(Bitmap bm, int width) {
        float k = width / (float) bm.getWidth();
        return Bitmap.createScaledBitmap(bm, width, Math.max(1, Math.round(bm.getHeight() * k)), true);
    }
}
