package com.assamconverter.scanner;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.core.content.FileProvider;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * Updates from assamconverter.com/scan/version.php — the admin uploads a new APK there,
 * the app sees the higher version, downloads it and hands it to Android's installer.
 * (Android always shows its own "Install" confirmation; an app can't update itself silently.)
 */
final class Updater {
    static final String VERSION_URL = Link.DEFAULT_BASE + "version.php";

    static final class Info {
        int code, minCode; long size;
        String name, url, sha256, notes;
        boolean required() { return minCode > BuildConfig.VERSION_CODE; }
    }

    interface Progress { void at(long done, long total); boolean cancelled(); }

    private Updater() {}

    /** Ask the website. Returns the newer version, or null if this app is up to date. */
    static Info check() throws IOException {
        JSONObject j;
        HttpURLConnection h = (HttpURLConnection) new URL(VERSION_URL + "?have=" + BuildConfig.VERSION_CODE).openConnection();
        h.setConnectTimeout(12000);
        h.setReadTimeout(15000);
        h.setUseCaches(false);
        h.setRequestProperty("User-Agent", "ACScanner/" + BuildConfig.VERSION_NAME);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            Scans.pipe(in, b);
            j = new JSONObject(b.toString("UTF-8"));
        } catch (Exception e) {
            throw new IOException("Could not check for updates.");
        } finally { h.disconnect(); }
        if (!j.optBoolean("ok") || !BuildConfig.APPLICATION_ID.equals(j.optString("package"))) return null;
        Info i = new Info();
        i.code = j.optInt("versionCode");
        i.name = j.optString("versionName");
        i.url = j.optString("url");
        i.sha256 = j.optString("sha256").toLowerCase(Locale.ROOT);
        i.size = j.optLong("size");
        i.notes = j.optString("notes");
        i.minCode = j.optInt("minCode");
        if (i.code <= BuildConfig.VERSION_CODE || !i.url.startsWith("https://")) return null;
        return i;
    }

    /** Where the download goes. Android 6 and older need it outside the app's private folder for the installer to read it. */
    static File target(Context c) {
        File d = Build.VERSION.SDK_INT >= 24 ? new File(c.getCacheDir(), "update") : new File(c.getExternalCacheDir() != null ? c.getExternalCacheDir() : c.getCacheDir(), "update");
        if (!d.isDirectory()) //noinspection ResultOfMethodCallIgnored
            d.mkdirs();
        return new File(d, "AC-Scanner-update.apk");
    }

    /** Download and check the file (size, fingerprint, package, version). */
    static File download(Context c, Info info, Progress p) throws IOException {
        File out = target(c), part = new File(out.getPath() + ".part");
        // already downloaded and good? use it
        if (out.isFile() && info.sha256.equals(sha256(out)) && checkApk(c, out, info)) return out;
        HttpURLConnection h = (HttpURLConnection) new URL(info.url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "ACScanner/" + BuildConfig.VERSION_NAME);
        try (InputStream in = h.getInputStream(); OutputStream o = new FileOutputStream(part)) {
            long total = h.getContentLength() > 0 ? h.getContentLength() : info.size, done = 0;
            byte[] buf = new byte[64 * 1024]; int r;
            while ((r = in.read(buf)) > 0) {
                if (p != null && p.cancelled()) throw new IOException("cancelled");
                o.write(buf, 0, r); done += r;
                if (p != null) p.at(done, total);
            }
        } finally { h.disconnect(); }
        if (!info.sha256.isEmpty() && !info.sha256.equals(sha256(part))) { //noinspection ResultOfMethodCallIgnored
            part.delete(); throw new IOException("The download was damaged. Please try again."); }
        //noinspection ResultOfMethodCallIgnored
        out.delete();
        if (!part.renameTo(out)) throw new IOException("Could not save the update.");
        if (Build.VERSION.SDK_INT < 24) //noinspection ResultOfMethodCallIgnored
            out.setReadable(true, false);
        if (!checkApk(c, out, info)) { //noinspection ResultOfMethodCallIgnored
            out.delete(); throw new IOException("The downloaded file is not a newer AC Scanner."); }
        return out;
    }

    @SuppressWarnings("deprecation")
    private static boolean checkApk(Context c, File f, Info info) {
        PackageInfo pi = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
        if (pi == null || !BuildConfig.APPLICATION_ID.equals(pi.packageName)) return false;
        long code = Build.VERSION.SDK_INT >= 28 ? pi.getLongVersionCode() : pi.versionCode;
        return code > BuildConfig.VERSION_CODE;
    }

    /** Android 8+: has the person allowed this app to install updates? */
    static boolean canInstall(Context c) {
        return Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls();
    }

    /** opens the "Install unknown apps → AC Scanner → Allow" setting */
    static void askInstallPermission(Activity a) {
        if (Build.VERSION.SDK_INT < 26) return;
        Intent i = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName()));
        try { a.startActivity(i); } catch (ActivityNotFoundException e) { a.startActivity(new Intent(Settings.ACTION_SECURITY_SETTINGS)); }
    }

    /** hand the file to Android's installer (it asks the person to confirm) */
    @SuppressWarnings("deprecation")
    static void install(Activity a, File apk) {
        Intent i;
        if (Build.VERSION.SDK_INT >= 24) {
            Uri u = FileProvider.getUriForFile(a, a.getPackageName() + ".files", apk);
            i = new Intent(Intent.ACTION_INSTALL_PACKAGE).setData(u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } else {
            i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(apk), "application/vnd.android.package-archive");
        }
        i.putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true);
        i.putExtra(Intent.EXTRA_RETURN_RESULT, false);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        a.startActivity(i);
    }

    static void cleanup(Context c) {
        File f = target(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        //noinspection ResultOfMethodCallIgnored
        new File(f.getPath() + ".part").delete();
    }

    private static String sha256(File f) {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[64 * 1024]; int r;
            while ((r = in.read(buf)) > 0) md.update(buf, 0, r);
            StringBuilder s = new StringBuilder();
            for (byte b : md.digest()) s.append(String.format(Locale.US, "%02x", b));
            return s.toString();
        } catch (Exception e) { return ""; }
    }
}
