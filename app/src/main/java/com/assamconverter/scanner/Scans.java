package com.assamconverter.scanner;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Saved scans, kept inside the app: NAME.pdf, a small NAME.jpg preview and NAME.json with details
 * (pages, kind, when, and whether it reached the computer).
 */
final class Scans {
    static final String DL_FOLDER = "AC Scanner";

    static final class Item {
        final File pdf; final JSONObject meta;
        Item(File pdf, JSONObject meta) { this.pdf = pdf; this.meta = meta; }
        String name() { String n = pdf.getName(); return n.substring(0, n.length() - 4); }
        File thumb() { return new File(pdf.getParentFile(), name() + ".jpg"); }
        File json() { return new File(pdf.getParentFile(), name() + ".json"); }
        int pages() { return meta.optInt("pages", 1); }
        String kind() { return meta.optString("kind", "doc"); }
        long created() { return meta.optLong("created", pdf.lastModified()); }
        String sent() { return meta.optString("sent", ""); }
    }

    private Scans() {}

    static File dir(Context c) {
        File d = new File(c.getFilesDir(), "scans");
        if (!d.isDirectory()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return d;
    }

    static List<Item> list(Context c) {
        File[] fs = dir(c).listFiles((d, n) -> n.toLowerCase().endsWith(".pdf"));
        List<Item> out = new ArrayList<>();
        if (fs == null) return out;
        for (File f : fs) out.add(new Item(f, readMeta(new File(f.getParentFile(), f.getName().replaceAll("(?i)\\.pdf$", ".json")))));
        java.util.Collections.sort(out, (a, b) -> Long.compare(b.created(), a.created()));
        return out;
    }

    static Item get(Context c, String name) {
        File f = new File(dir(c), name + ".pdf");
        return f.isFile() ? new Item(f, readMeta(new File(dir(c), name + ".json"))) : null;
    }

    static JSONObject readMeta(File f) {
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[(int) Math.min(f.length(), 65536)];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8));
        } catch (Exception e) { return new JSONObject(); }
    }

    static synchronized void writeMeta(Item it) {
        try (OutputStream o = new FileOutputStream(it.json())) { o.write(it.meta.toString().getBytes(StandardCharsets.UTF_8)); }
        catch (IOException ignored) {}
    }

    static synchronized void setSent(Context c, String name, String state) {
        Item it = get(c, name);
        if (it == null) return;
        try { it.meta.put("sent", state); } catch (Exception ignored) {}
        writeMeta(it);
    }

    /** A file name that is safe and not yet used. */
    static String freeName(Context c, String want) {
        String base = want.replaceAll("[\\\\/:*?\"<>|\\n\\r\\t]+", " ").replaceAll("\\s+", " ").trim();
        if (base.isEmpty()) base = "Scan";
        if (base.length() > 80) base = base.substring(0, 80).trim();
        String n = base; int i = 2;
        while (new File(dir(c), n + ".pdf").exists()) n = base + " (" + (i++) + ")";
        return n;
    }

    /** Move a freshly written PDF into the scans folder with its preview and details. */
    static Item add(Context c, File tmpPdf, String name, int pages, String kind, Bitmap thumb) throws IOException {
        name = freeName(c, name);
        File pdf = new File(dir(c), name + ".pdf");
        if (!tmpPdf.renameTo(pdf)) { copy(tmpPdf, pdf); //noinspection ResultOfMethodCallIgnored
            tmpPdf.delete(); }
        JSONObject m = new JSONObject();
        try { m.put("pages", pages); m.put("kind", kind); m.put("created", System.currentTimeMillis()); m.put("sent", ""); } catch (Exception ignored) {}
        Item it = new Item(pdf, m);
        writeMeta(it);
        if (thumb != null) try (OutputStream o = new FileOutputStream(it.thumb())) { thumb.compress(Bitmap.CompressFormat.JPEG, 80, o); }
        return it;
    }

    static Item rename(Context c, Item it, String want) {
        String n = want.replaceAll("(?i)\\.pdf$", "");
        if (n.trim().equals(it.name())) return it;
        n = freeName(c, n);
        File pdf = new File(dir(c), n + ".pdf");
        if (!it.pdf.renameTo(pdf)) return it;
        //noinspection ResultOfMethodCallIgnored
        it.thumb().renameTo(new File(dir(c), n + ".jpg"));
        //noinspection ResultOfMethodCallIgnored
        it.json().renameTo(new File(dir(c), n + ".json"));
        return get(c, n);
    }

    static void delete(Item it) {
        for (File f : Arrays.asList(it.pdf, it.thumb(), it.json())) //noinspection ResultOfMethodCallIgnored
            f.delete();
    }

    static void copy(File a, File b) throws IOException {
        try (InputStream in = new FileInputStream(a); OutputStream o = new FileOutputStream(b)) { pipe(in, o); }
    }

    static void pipe(InputStream in, OutputStream o) throws IOException {
        byte[] buf = new byte[64 * 1024]; int r;
        while ((r = in.read(buf)) > 0) o.write(buf, 0, r);
    }

    static byte[] readAll(File f) throws IOException {
        if (f.length() > 200L * 1048576) throw new IOException("File too big");
        byte[] b = new byte[(int) f.length()];
        try (InputStream in = new FileInputStream(f)) {
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
        }
        return b;
    }

    /**
     * Put a copy in the phone's Downloads/AC Scanner folder so it shows in the Files app.
     * Android 10+: no permission needed. Older phones: needs the storage permission (asked once).
     */
    static boolean copyToDownloads(Context c, Item it) {
        String display = it.name() + ".pdf";
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver r = c.getContentResolver();
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, display);
                v.put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf");
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DL_FOLDER);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri u = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) return false;
                try (OutputStream o = r.openOutputStream(u); InputStream in = new FileInputStream(it.pdf)) {
                    if (o == null) return false;
                    pipe(in, o);
                }
                v.clear();
                v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                r.update(u, v, null, null);
                return true;
            } else {
                File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DL_FOLDER);
                if (!d.isDirectory() && !d.mkdirs()) return false;
                File out = new File(d, display);
                int i = 2;
                while (out.exists()) out = new File(d, it.name() + " (" + (i++) + ").pdf");
                copy(it.pdf, out);
                android.media.MediaScannerConnection.scanFile(c, new String[]{out.getAbsolutePath()}, new String[]{"application/pdf"}, null);
                return true;
            }
        } catch (Exception e) {
            return false;
        }
    }
}
