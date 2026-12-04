package com.assamconverter.scanner;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Locale;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * The link to a computer (assamconverter.com/scan open in a browser).
 * The QR holds: link id, phone token and a 256-bit key made by the browser. Files are locked with
 * AES-GCM using that key before they leave the phone, so the website only ever passes on locked data.
 */
final class Link {
    static final String[] HOSTS = {"assamconverter.com", "www.assamconverter.com"};
    static final String DEFAULT_BASE = "https://www.assamconverter.com/scan/";
    private static final int CHUNK = 1536 * 1024;
    private static final SecureRandom RNG = new SecureRandom();

    /** server said the computer page is closed */
    static final class AwayException extends IOException { AwayException(String m) { super(m); } }
    /** server said the link has ended */
    static final class GoneException extends IOException { GoneException(String m) { super(m); } }

    static final class Code { String base, sid, pt; byte[] key; }

    private static SharedPreferences sp(Context c) { return c.getSharedPreferences("link", Context.MODE_PRIVATE); }

    static boolean linked(Context c) { return !sp(c).getString("sid", "").isEmpty(); }
    static long linkedAt(Context c) { return sp(c).getLong("at", 0); }

    static void forget(Context c) { sp(c).edit().clear().apply(); }

    /** Read a code from the QR text or from an acscan://link/… address. Returns null if it isn't ours. */
    static Code parse(String raw) {
        if (raw == null) return null;
        raw = raw.trim();
        String base = DEFAULT_BASE, payload;
        if (raw.startsWith("acscan://link/")) {
            payload = raw.substring("acscan://link/".length());
        } else {
            Uri u;
            try { u = Uri.parse(raw); } catch (Exception e) { return null; }
            if (u == null || !"https".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) return null;
            boolean ok = false;
            for (String h : HOSTS) if (h.equalsIgnoreCase(u.getHost())) ok = true;
            if (!ok) return null;
            String path = u.getPath() == null ? "/" : u.getPath();
            base = "https://" + u.getHost().toLowerCase(Locale.ROOT) + path.substring(0, path.lastIndexOf('/') + 1);
            payload = u.getFragment();
        }
        if (payload == null) return null;
        String[] p = payload.split("\\.");
        if (p.length != 4 || !"ACS1".equals(p[0])) return null;
        for (int i = 1; i < 4; i++) if (!p[i].matches("[A-Za-z0-9_-]{16,64}")) return null;
        Code c = new Code();
        c.base = base; c.sid = p[1]; c.pt = p[2];
        try { c.key = Base64.decode(p[3], Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP); } catch (Exception e) { return null; }
        if (c.key == null || c.key.length != 32) return null;
        return c;
    }

    static String deviceName() {
        String m = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.trim();
        String model = Build.MODEL == null ? "Phone" : Build.MODEL.trim();
        if (!m.isEmpty() && !model.toLowerCase(Locale.ROOT).startsWith(m.toLowerCase(Locale.ROOT)))
            model = Character.toUpperCase(m.charAt(0)) + m.substring(1) + " " + model;
        return model;
    }

    /** Link with the computer. Runs on a background thread. */
    static void pair(Context c, Code code) throws IOException {
        JSONObject r = call(code.base, "pair", "sid=" + enc(code.sid) + "&pt=" + enc(code.pt) + "&device=" + enc(deviceName()), null, null);
        if (!r.optBoolean("ok")) throw new IOException(r.optString("error", "Could not link."));
        sp(c).edit()
             .putString("base", code.base).putString("sid", code.sid).putString("pt", code.pt)
             .putString("key", Base64.encodeToString(code.key, Base64.NO_WRAP))
             .putLong("at", System.currentTimeMillis()).apply();
    }

    /** Is the computer page still open? Returns the server's answer (alive, got[]). */
    static JSONObject ping(Context c) throws IOException {
        SharedPreferences s = sp(c);
        JSONObject r = call(s.getString("base", DEFAULT_BASE), "ping", null, "sid=" + enc(s.getString("sid", "")) + "&pt=" + enc(s.getString("pt", "")), null);
        if (!r.optBoolean("ok")) {
            if (r.optBoolean("gone")) { forget(c); throw new GoneException(r.optString("error", "The link has ended.")); }
            throw new IOException(r.optString("error", "No answer from the website."));
        }
        return r;
    }

    static void bye(Context c) {
        SharedPreferences s = sp(c);
        try { call(s.getString("base", DEFAULT_BASE), "bye", "sid=" + enc(s.getString("sid", "")) + "&pt=" + enc(s.getString("pt", "")), null, null); }
        catch (Exception ignored) {}
        forget(c);
    }

    interface Progress { void at(int percent); }

    /** Lock the file with the link key and pass it to the computer in pieces. Returns the file id. */
    static String send(Context c, byte[] file, JSONObject meta, Progress pr) throws Exception {
        SharedPreferences s = sp(c);
        if (!linked(c)) throw new IOException("Not linked to a computer.");
        byte[] key = Base64.decode(s.getString("key", ""), Base64.NO_WRAP);
        String base = s.getString("base", DEFAULT_BASE);
        String id = "sid=" + enc(s.getString("sid", "")) + "&pt=" + enc(s.getString("pt", ""));
        byte[] locked = lock(key, file);
        String metaB64 = Base64.encodeToString(lock(key, meta.toString().getBytes(StandardCharsets.UTF_8)), Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        byte[] fidb = new byte[12]; RNG.nextBytes(fidb);
        String fid = Base64.encodeToString(fidb, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP);
        int pieces = Math.max(1, (locked.length + CHUNK - 1) / CHUNK);
        for (int n = 0; n < pieces; n++) {
            int from = n * CHUNK, len = Math.min(CHUNK, locked.length - from);
            byte[] part = new byte[len];
            System.arraycopy(locked, from, part, 0, len);
            String q = id + "&fid=" + fid + "&n=" + n + "&last=" + (n == pieces - 1 ? "1" : "0");
            JSONObject r = null; IOException last = null;
            for (int tries = 0; tries < 4 && r == null; tries++) {
                try { r = call(base, "put", null, q, part, metaB64); }
                catch (IOException e) { last = e; Thread.sleep(1200L * (tries + 1)); }
            }
            if (r == null) throw last != null ? last : new IOException("Network problem.");
            if (!r.optBoolean("ok")) {
                if (r.optBoolean("away")) throw new AwayException(r.optString("error"));
                if (r.optBoolean("gone")) { forget(c); throw new GoneException(r.optString("error")); }
                throw new IOException(r.optString("error", "The website did not accept the file."));
            }
            if (pr != null) pr.at((int) (100L * (n + 1) / pieces));
        }
        return fid;
    }

    static boolean gotBy(JSONObject ping, String fid) {
        JSONArray a = ping.optJSONArray("got");
        if (a == null) return false;
        for (int i = 0; i < a.length(); i++) if (fid.equals(a.optString(i))) return true;
        return false;
    }

    static byte[] lock(byte[] key, byte[] plain) throws Exception {
        byte[] iv = new byte[12]; RNG.nextBytes(iv);
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        byte[] ct = ci.doFinal(plain);
        byte[] out = new byte[12 + ct.length];
        System.arraycopy(iv, 0, out, 0, 12);
        System.arraycopy(ct, 0, out, 12, ct.length);
        return out;
    }

    private static String enc(String s) {
        try { return URLEncoder.encode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private static JSONObject call(String base, String action, String form, String query, byte[] body) throws IOException {
        return call(base, action, form, query, body, null);
    }

    /** POST to link_api.php. form = url-encoded fields; body = raw bytes (then query carries the fields). */
    private static JSONObject call(String base, String action, String form, String query, byte[] body, String meta) throws IOException {
        String url = base + "link_api.php?a=" + action + (query != null ? "&" + query : "");
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(body != null ? 60000 : 20000);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "ACScanner/" + BuildConfig.VERSION_NAME + " (Android " + Build.VERSION.RELEASE + ")");
        h.setRequestMethod("POST");
        h.setDoOutput(true);
        byte[] out;
        if (body != null) {
            out = body;
            h.setRequestProperty("Content-Type", "application/octet-stream");
            if (meta != null) h.setRequestProperty("X-ACS-Meta", meta);
        } else {
            out = ("a=" + action + (form != null ? "&" + form : "")).getBytes(StandardCharsets.UTF_8);
            h.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        }
        h.setFixedLengthStreamingMode(out.length);
        try {
            try (OutputStream o = h.getOutputStream()) { o.write(out); }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            String txt = in == null ? "" : read(in);
            try { return new JSONObject(txt); }
            catch (Exception e) { throw new IOException(code >= 500 ? "The website has a problem right now (" + code + "). Try again." : "Unexpected answer from the website."); }
        } finally { h.disconnect(); }
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192]; int r;
            while ((r = i.read(buf)) > 0) b.write(buf, 0, r);
            return b.toString("UTF-8");
        }
    }
}
