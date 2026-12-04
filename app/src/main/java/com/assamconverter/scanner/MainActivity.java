package com.assamconverter.scanner;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.google.android.material.snackbar.Snackbar;
import com.google.mlkit.vision.barcode.common.Barcode;
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions;
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning;
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning;
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {

    private static final String MODE_DOC = "doc", MODE_FRONT = "front", MODE_BACK = "back";

    private final ExecutorService work = Executors.newSingleThreadExecutor();   // making PDFs
    private final ExecutorService net = Executors.newSingleThreadExecutor();    // talking to the website
    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private LinearLayout linkBox, listBox;
    private TextView countText;
    private AlertDialog busy;

    private String mode = MODE_DOC;
    private String frontPath;              // ID card: the front side, waiting for the back
    private String pendingDownloadsCopy;   // Android 9 and older: copy after the permission is given
    private Boolean computerAlive;         // last answer from the website (null = not asked yet)

    private ActivityResultLauncher<IntentSenderRequest> scanLauncher;
    private ActivityResultLauncher<String> storagePermission;

    // ------------------------------------------------------------------ setup

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (saved != null) { mode = saved.getString("mode", MODE_DOC); frontPath = saved.getString("front"); }

        scanLauncher = registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(),
                r -> onScanned(r.getResultCode(), r.getData()));
        storagePermission = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            if (granted && pendingDownloadsCopy != null) {
                Scans.Item it = Scans.get(this, pendingDownloadsCopy);
                if (it != null) work.execute(() -> Scans.copyToDownloads(this, it));
            }
            pendingDownloadsCopy = null;
        });

        buildScreen();
        refreshList();
        handleLinkIntent(getIntent());
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString("mode", mode);
        out.putString("front", frontPath);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleLinkIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshList();
        checkComputer();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (busy != null) busy.dismiss();
    }

    private SharedPreferences prefs() { return getSharedPreferences("settings", MODE_PRIVATE); }
    private int c(int id) { return Ui.col(this, id); }
    private int dp(float v) { return Ui.dp(this, v); }

    // ------------------------------------------------------------------ screen

    private void buildScreen() {
        root = new FrameLayout(this);
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        LinearLayout page = Ui.col(this);
        page.setPadding(dp(18), dp(14), dp(18), dp(28));
        sv.addView(page);
        root.addView(sv);
        setContentView(root);

        // title row
        LinearLayout top = Ui.row(this);
        LinearLayout titles = Ui.col(this);
        titles.addView(Ui.serif(this, getString(R.string.app_name), 26, c(R.color.ink)));
        TextView sub = Ui.text(this, "by Assam Converter · free, no login", 12.5f, c(R.color.ink3), false);
        titles.addView(sub);
        top.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView gear = Ui.icon(this, R.drawable.ic_settings, c(R.color.ink2), 24);
        gear.setPadding(dp(8), dp(8), dp(8), dp(8));
        gear.setLayoutParams(Ui.lp(dp(44), dp(44)));
        gear.setBackground(Ui.press(this, 0x00000000, 0, 22));
        gear.setContentDescription("Settings");
        gear.setOnClickListener(v -> showSettings());
        top.addView(gear);
        page.addView(top);

        // two big scan buttons
        LinearLayout tiles = Ui.row(this);
        tiles.setGravity(Gravity.TOP);
        tiles.addView(tile(R.drawable.ic_doc, "Scan document", "Auto capture · auto crop · A4 PDF", true, v -> startDocScan()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tiles.addView(Ui.gap(this, 12));
        tiles.addView(tile(R.drawable.ic_id, "Scan ID card", "Front and back on one A4 page", false, v -> startIdScan()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Ui.margins(tiles, 0, 18, 0, 0);
        page.addView(tiles);

        // link to computer
        linkBox = Ui.col(this);
        Ui.margins(linkBox, 0, 14, 0, 0);
        page.addView(linkBox);
        drawLinkBox();

        // list
        LinearLayout head = Ui.row(this);
        head.addView(Ui.serif(this, "Your scans", 19, c(R.color.ink)), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        countText = Ui.text(this, "", 13, c(R.color.ink3), false);
        head.addView(countText);
        Ui.margins(head, 2, 26, 2, 8);
        page.addView(head);
        listBox = Ui.col(this);
        page.addView(listBox);
    }

    private View tile(int icon, String title, String sub, boolean main, View.OnClickListener l) {
        LinearLayout t = Ui.col(this);
        t.setPadding(dp(16), dp(16), dp(16), dp(16));
        t.setBackground(main ? Ui.press(this, c(R.color.accent), 0, 20) : Ui.press(this, c(R.color.card), c(R.color.line), 20));
        t.setMinimumHeight(dp(138));
        FrameLayout ic = new FrameLayout(this);
        ic.setBackground(Ui.round(this, main ? 0x33FFFFFF : c(R.color.blueSoft), 0, 12));
        ImageView i = Ui.icon(this, icon, main ? 0xFFFFFFFF : c(R.color.blue), 24);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER);
        ic.addView(i, ip);
        t.addView(ic, Ui.lp(dp(44), dp(44)));
        TextView tt = Ui.text(this, title, 16.5f, main ? 0xFFFFFFFF : c(R.color.ink), true);
        Ui.margins(tt, 0, 14, 0, 2);
        t.addView(tt);
        t.addView(Ui.text(this, sub, 12.5f, main ? 0xE6FFFFFF : c(R.color.ink3), false));
        t.setClickable(true);
        t.setFocusable(true);
        t.setContentDescription(title);
        t.setOnClickListener(l);
        return t;
    }

    private void drawLinkBox() {
        linkBox.removeAllViews();
        boolean on = Link.linked(this);
        LinearLayout card = Ui.col(this);
        card.setPadding(dp(16), dp(14), dp(16), dp(16));
        boolean away = on && Boolean.FALSE.equals(computerAlive);
        card.setBackground(Ui.round(this, on ? (away ? c(R.color.amberSoft) : c(R.color.greenSoft)) : c(R.color.card), on ? 0 : c(R.color.line), 18));

        LinearLayout r = Ui.row(this);
        if (on) {
            View dot = new View(this);
            dot.setBackground(Ui.round(this, away ? c(R.color.amber) : c(R.color.green), 0, 6));
            r.addView(dot, Ui.lp(dp(11), dp(11)));
            r.addView(Ui.gap(this, 10));
        } else {
            r.addView(Ui.icon(this, R.drawable.ic_computer, c(R.color.ink2), 22));
            r.addView(Ui.gap(this, 10));
        }
        LinearLayout tx = Ui.col(this);
        tx.addView(Ui.text(this, on ? (away ? "Computer page is closed" : "Linked to computer") : "Get scans on your computer", 15.5f, c(R.color.ink), true));
        String s = on
                ? (away ? "Open assamconverter.com/scan on the computer and link again. Scans stay saved here."
                        : "Every new scan downloads on the computer by itself.")
                : "Open assamconverter.com/scan on the computer, then scan the code shown there. No login.";
        TextView st = Ui.text(this, s, 13, c(R.color.ink2), false);
        Ui.margins(st, 0, 2, 0, 0);
        tx.addView(st);
        r.addView(tx, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(r);

        LinearLayout btns = Ui.row(this);
        Ui.margins(btns, 0, 12, 0, 0);
        if (on) {
            if (away) {
                TextView again = Ui.button(this, "Link again", true);
                again.setOnClickListener(v -> scanLinkCode());
                btns.addView(again, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                btns.addView(Ui.gap(this, 10));
            }
            TextView un = Ui.button(this, "Unlink", false);
            un.setOnClickListener(v -> { net.execute(() -> { Link.bye(this); ui.post(() -> { computerAlive = null; drawLinkBox(); refreshList(); }); }); });
            btns.addView(un, Ui.lp(away ? 0 : ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, away ? 1 : 0));
        } else {
            TextView link = Ui.button(this, "Link to computer", true);
            link.setCompoundDrawablePadding(dp(8));
            android.graphics.drawable.Drawable qr = ContextCompat.getDrawable(this, R.drawable.ic_qr);
            if (qr != null) { qr = qr.mutate(); qr.setBounds(0, 0, dp(20), dp(20)); qr.setTint(0xFFFFFFFF); link.setCompoundDrawables(qr, null, null, null); }
            link.setOnClickListener(v -> scanLinkCode());
            btns.addView(link, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        card.addView(btns);
        linkBox.addView(card);
    }

    private void refreshList() {
        if (listBox == null) return;
        listBox.removeAllViews();
        List<Scans.Item> items = Scans.list(this);
        countText.setText(items.isEmpty() ? "" : items.size() + (items.size() == 1 ? " file" : " files"));
        if (items.isEmpty()) {
            TextView e = Ui.text(this, "No scans yet.\nTap Scan document or Scan ID card to start. Your PDFs are kept here on your phone and in Downloads › AC Scanner.", 14, c(R.color.ink3), false);
            e.setGravity(Gravity.CENTER);
            e.setPadding(dp(18), dp(26), dp(18), dp(26));
            e.setBackground(Ui.round(this, 0x00000000, c(R.color.line), 16));
            listBox.addView(e);
            return;
        }
        SimpleDateFormat df = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault());
        for (Scans.Item it : items) listBox.addView(row(it, df));
    }

    private View row(Scans.Item it, SimpleDateFormat df) {
        LinearLayout r = Ui.row(this);
        r.setPadding(dp(10), dp(10), dp(4), dp(10));
        r.setBackground(Ui.press(this, c(R.color.card), c(R.color.line), 16));
        Ui.margins(r, 0, 0, 0, 8);

        ImageView th = new ImageView(this);
        th.setScaleType(ImageView.ScaleType.CENTER_CROP);
        th.setBackground(Ui.round(this, 0xFFFFFFFF, c(R.color.line), 6));
        th.setPadding(dp(1), dp(1), dp(1), dp(1));
        Bitmap b = it.thumb().isFile() ? BitmapFactory.decodeFile(it.thumb().getAbsolutePath()) : null;
        if (b != null) th.setImageBitmap(b); else { th.setImageResource(R.drawable.ic_doc); th.setColorFilter(c(R.color.ink3)); th.setScaleType(ImageView.ScaleType.CENTER_INSIDE); }
        th.setClipToOutline(true);
        r.addView(th, Ui.lp(dp(46), dp(60)));
        r.addView(Ui.gap(this, 12));

        LinearLayout tx = Ui.col(this);
        TextView name = Ui.text(this, it.name(), 15, c(R.color.ink), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(name);
        String info = (it.kind().equals("id") ? "ID card · " : it.pages() + (it.pages() == 1 ? " page · " : " pages · "))
                + Formatter.formatShortFileSize(this, it.pdf.length()) + " · " + df.format(new Date(it.created()));
        tx.addView(Ui.text(this, info, 12.5f, c(R.color.ink3), false));
        TextView chip = statusChip(it.sent());
        if (chip != null) {
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(6);
            tx.addView(chip, cp);
        }
        r.addView(tx, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView more = Ui.icon(this, R.drawable.ic_more, c(R.color.ink2), 24);
        more.setPadding(dp(10), dp(10), dp(10), dp(10));
        more.setLayoutParams(Ui.lp(dp(44), dp(44)));
        more.setBackground(Ui.press(this, 0x00000000, 0, 22));
        more.setContentDescription("More for " + it.name());
        more.setOnClickListener(v -> itemMenu(v, it));
        r.addView(more);

        r.setOnClickListener(v -> open(it));
        r.setOnLongClickListener(v -> { itemMenu(more, it); return true; });
        return r;
    }

    private TextView statusChip(String s) {
        String t; int fg, bg;
        if (s == null || s.isEmpty()) return null;
        if (s.equals("sending") || s.startsWith("sending")) { t = "Sending to computer…"; fg = c(R.color.accent); bg = c(R.color.accentSoft); }
        else if (s.startsWith("waiting")) { t = "Sent · waiting for the computer"; fg = c(R.color.amber); bg = c(R.color.amberSoft); }
        else if (s.equals("done")) { t = "✓ On computer"; fg = c(R.color.green); bg = c(R.color.greenSoft); }
        else if (s.startsWith("failed")) { t = "Not sent · tap ⋮ to try again"; fg = c(R.color.amber); bg = c(R.color.amberSoft); }
        else return null;
        TextView chip = Ui.text(this, t, 12, fg, true);
        chip.setPadding(dp(8), dp(3), dp(8), dp(3));
        chip.setBackground(Ui.round(this, bg, 0, 20));
        return chip;
    }

    // ------------------------------------------------------------------ scanning

    private void startDocScan() {
        mode = MODE_DOC;
        launchScanner(100);
    }

    private void startIdScan() {
        new AlertDialog.Builder(this)
                .setTitle("Scan the FRONT of the card")
                .setMessage("Put the card on a plain, darker surface and hold the phone above it. After the front, you'll scan the back. Both sides go on one A4 page at the real card size.")
                .setPositiveButton("Scan front", (d, w) -> { mode = MODE_FRONT; frontPath = null; launchScanner(1); })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchScanner(int pages) {
        GmsDocumentScannerOptions o = new GmsDocumentScannerOptions.Builder()
                .setGalleryImportAllowed(true)
                .setPageLimit(pages)
                .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                .build();
        GmsDocumentScanning.getClient(o).getStartScanIntent(this)
                .addOnSuccessListener(is -> scanLauncher.launch(new IntentSenderRequest.Builder(is).build()))
                .addOnFailureListener(e -> alert("Scanner not ready",
                        "The scanner comes from Google Play services and may still be downloading. Check the internet, wait a minute and try again.\n\n"
                                + "If it keeps failing, update \"Google Play services\" from the Play Store.\n\n(" + e.getMessage() + ")"));
    }

    private void onScanned(int result, Intent data) {
        GmsDocumentScanningResult r = result == Activity.RESULT_OK ? GmsDocumentScanningResult.fromActivityResultIntent(data) : null;
        List<Uri> pages = new ArrayList<>();
        if (r != null && r.getPages() != null) for (GmsDocumentScanningResult.Page p : r.getPages()) pages.add(p.getImageUri());

        if (MODE_FRONT.equals(mode)) {
            if (pages.isEmpty()) return;
            File f = new File(getCacheDir(), "id-front.jpg");
            if (!copyUri(pages.get(0), f)) { alert("Could not save the front", "Please try again."); return; }
            frontPath = f.getAbsolutePath();
            new AlertDialog.Builder(this)
                    .setTitle("Now turn the card over")
                    .setMessage("Scan the BACK side. It goes under the front on the same A4 page.")
                    .setCancelable(false)
                    .setPositiveButton("Scan back", (d, w) -> { mode = MODE_BACK; launchScanner(1); })
                    .setNeutralButton("Front only", (d, w) -> makeIdCard(Uri.fromFile(new File(frontPath)), null))
                    .setNegativeButton("Cancel", (d, w) -> frontPath = null)
                    .show();
            return;
        }
        if (MODE_BACK.equals(mode)) {
            mode = MODE_DOC;
            if (frontPath == null) return;
            Uri front = Uri.fromFile(new File(frontPath));
            if (pages.isEmpty()) {
                new AlertDialog.Builder(this)
                        .setTitle("Back side not scanned")
                        .setMessage("Save the card with the front side only?")
                        .setPositiveButton("Save front only", (d, w) -> makeIdCard(front, null))
                        .setNeutralButton("Scan back again", (d, w) -> { mode = MODE_BACK; launchScanner(1); })
                        .setNegativeButton("Discard", (d, w) -> frontPath = null)
                        .show();
                return;
            }
            makeIdCard(front, pages.get(0));
            return;
        }
        if (!pages.isEmpty()) makeDocument(pages);
    }

    private boolean copyUri(Uri u, File to) {
        try (InputStream in = getContentResolver().openInputStream(u); OutputStream o = new FileOutputStream(to)) {
            if (in == null) return false;
            Scans.pipe(in, o);
            return true;
        } catch (Exception e) { return false; }
    }

    private String stamp() { return new SimpleDateFormat("dd-MM-yyyy HH.mm", Locale.US).format(new Date()); }

    private boolean high() { return prefs().getBoolean("high", false); }

    private void makeDocument(List<Uri> pages) {
        showBusy("Making your A4 PDF…");
        final boolean hq = high();
        work.execute(() -> {
            try {
                Pdf pdf = new Pdf();
                Bitmap thumb = null;
                int maxSide = hq ? 2480 : 1754;      // A4 long side at about 210 / 150 dpi
                int q = hq ? 90 : 82;
                for (Uri u : pages) {
                    Bitmap bm = Images.load(this, u, maxSide);
                    if (thumb == null) thumb = Images.thumb(bm, 160);
                    int idx = pdf.addImage(Images.jpeg(bm, q), bm.getWidth(), bm.getHeight());
                    pdf.addFullPage(idx);
                    bm.recycle();
                }
                String name = "Scan " + stamp();
                pdf.setTitle(name);
                File tmp = new File(getCacheDir(), "making.pdf");
                pdf.write(tmp);
                Scans.Item it = Scans.add(this, tmp, name, pdf.pageCount(), "doc", thumb);
                ui.post(() -> saved(it));
            } catch (Throwable e) {
                ui.post(() -> { hideBusy(); alert("Could not make the PDF", String.valueOf(e.getMessage())); });
            }
        });
    }

    private void makeIdCard(Uri front, Uri back) {
        showBusy("Putting both sides on one A4 page…");
        final boolean big = "big".equals(prefs().getString("idsize", "real"));
        final boolean hq = high();
        work.execute(() -> {
            try {
                Pdf pdf = new Pdf();
                List<Pdf.Place> places = new ArrayList<>();
                // ID-1 card: 85.6 × 54 mm. "Bigger" makes it 1.45× for easier reading.
                double k = big ? 1.45 : 1.0;
                double boxW = 85.6 * k * Pdf.MM, boxH = 54 * k * Pdf.MM;
                double y = 22 * Pdf.MM, gapY = 14 * Pdf.MM;
                Bitmap thumb;
                Uri[] sides = back == null ? new Uri[]{front} : new Uri[]{front, back};
                for (Uri u : sides) {
                    Bitmap bm = Images.load(this, u, hq ? 2000 : 1500);
                    boolean portrait = bm.getHeight() > bm.getWidth();
                    double bw = portrait ? boxH : boxW, bh = portrait ? boxW : boxH;
                    double s = Math.min(bw / bm.getWidth(), bh / bm.getHeight());
                    double w = bm.getWidth() * s, h = bm.getHeight() * s;
                    int idx = pdf.addImage(Images.jpeg(bm, hq ? 92 : 88), bm.getWidth(), bm.getHeight());
                    places.add(new Pdf.Place(idx, (Pdf.A4W - w) / 2, y, w, h));
                    y += h + gapY;
                    bm.recycle();
                }
                pdf.addPage(places);
                String name = "ID card " + stamp();
                pdf.setTitle(name);
                File tmp = new File(getCacheDir(), "making.pdf");
                pdf.write(tmp);
                // preview: draw the page small
                thumb = pagePreview(tmp);
                Scans.Item it = Scans.add(this, tmp, name, 1, "id", thumb);
                ui.post(() -> saved(it));
            } catch (Throwable e) {
                ui.post(() -> { hideBusy(); alert("Could not make the PDF", String.valueOf(e.getMessage())); });
            } finally {
                if (frontPath != null) //noinspection ResultOfMethodCallIgnored
                    new File(frontPath).delete();
                frontPath = null;
            }
        });
    }

    /** first page of a PDF as a small picture (Android 5+ has a built-in PDF renderer) */
    private Bitmap pagePreview(File pdf) {
        try (android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(pdf, android.os.ParcelFileDescriptor.MODE_READ_ONLY);
             android.graphics.pdf.PdfRenderer r = new android.graphics.pdf.PdfRenderer(fd)) {
            android.graphics.pdf.PdfRenderer.Page p = r.openPage(0);
            Bitmap b = Bitmap.createBitmap(160, Math.round(160f * p.getHeight() / p.getWidth()), Bitmap.Config.ARGB_8888);
            b.eraseColor(0xFFFFFFFF);
            p.render(b, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
            p.close();
            return b;
        } catch (Exception e) { return null; }
    }

    private void saved(Scans.Item it) {
        hideBusy();
        refreshList();
        if (prefs().getBoolean("downloads", true)) {
            if (Build.VERSION.SDK_INT < 29 && ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                pendingDownloadsCopy = it.name();
                storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            } else work.execute(() -> Scans.copyToDownloads(this, it));
        }
        String msg = "Saved · " + (it.kind().equals("id") ? "ID card" : it.pages() + (it.pages() == 1 ? " page" : " pages"));
        if (Link.linked(this)) msg += " · sending to computer";
        Snackbar.make(root, msg, Snackbar.LENGTH_LONG).setAction("Rename", v -> rename(it)).show();
        if (Link.linked(this)) send(it);
    }

    // ------------------------------------------------------------------ the computer link

    private void scanLinkCode() {
        GmsBarcodeScannerOptions o = new GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .enableAutoZoom()
                .build();
        GmsBarcodeScanning.getClient(this, o).startScan()
                .addOnSuccessListener(b -> onLinkCode(b.getRawValue()))
                .addOnFailureListener(e -> alert("Code reader not ready",
                        "The code reader comes from Google Play services and may still be downloading. Check the internet and try again in a minute.\n\n(" + e.getMessage() + ")"));
    }

    private void handleLinkIntent(Intent i) {
        if (i == null || i.getData() == null || !"acscan".equals(i.getData().getScheme())) return;
        String raw = i.getData().toString();
        i.setData(null);
        onLinkCode(raw);
    }

    private void onLinkCode(String raw) {
        Link.Code code = Link.parse(raw);
        if (code == null) {
            alert("That's not a link code", "On the computer, open assamconverter.com/scan and scan the code shown on that page.");
            return;
        }
        showBusy("Linking…");
        net.execute(() -> {
            try {
                Link.pair(this, code);
                ui.post(() -> {
                    hideBusy(); computerAlive = true; drawLinkBox(); refreshList();
                    Snackbar.make(root, "Linked ✓ New scans will download on the computer.", Snackbar.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                ui.post(() -> { hideBusy(); alert("Could not link", e.getMessage() != null ? e.getMessage() : "Check the internet and try again."); });
            }
        });
    }

    /** ask the website if the computer page is still open; also catch up on files it has received */
    private void checkComputer() {
        if (!Link.linked(this)) { computerAlive = null; drawLinkBox(); return; }
        net.execute(() -> {
            try {
                JSONObject r = Link.ping(this);
                for (Scans.Item it : Scans.list(this)) {
                    String s = it.sent();
                    if (s.startsWith("waiting:") && Link.gotBy(r, s.substring(8))) Scans.setSent(this, it.name(), "done");
                }
                boolean alive = r.optBoolean("alive");
                ui.post(() -> { computerAlive = alive; drawLinkBox(); refreshList(); });
            } catch (Link.GoneException e) {
                ui.post(() -> { computerAlive = null; drawLinkBox(); Snackbar.make(root, "The link with the computer has ended.", Snackbar.LENGTH_LONG).show(); });
            } catch (Exception ignored) { /* offline: leave as it is */ }
        });
    }

    private void send(Scans.Item it0) {
        final String name = it0.name();
        Scans.setSent(this, name, "sending");
        refreshList();
        net.execute(() -> {
            try {
                Scans.Item it = Scans.get(this, name);
                if (it == null) return;
                JSONObject meta = new JSONObject();
                meta.put("name", it.name() + ".pdf");
                meta.put("pages", it.pages());
                meta.put("kind", it.kind());
                String fid = Link.send(this, Scans.readAll(it.pdf), meta, null);
                Scans.setSent(this, name, "waiting:" + fid);
                ui.post(() -> { computerAlive = true; refreshList(); });
                for (int i = 0; i < 20; i++) {           // the computer collects it within a second or two
                    Thread.sleep(1500);
                    JSONObject r = Link.ping(this);
                    if (Link.gotBy(r, fid)) { Scans.setSent(this, name, "done"); break; }
                }
                ui.post(this::refreshList);
            } catch (Link.AwayException e) {
                Scans.setSent(this, name, "failed:away");
                ui.post(() -> { computerAlive = false; drawLinkBox(); refreshList();
                    Snackbar.make(root, "Saved on your phone. The computer page is closed, so it wasn't sent.", Snackbar.LENGTH_LONG).show(); });
            } catch (Link.GoneException e) {
                Scans.setSent(this, name, "failed:gone");
                ui.post(() -> { computerAlive = null; drawLinkBox(); refreshList();
                    Snackbar.make(root, "Saved on your phone. The link has ended — link again to send it.", Snackbar.LENGTH_LONG).show(); });
            } catch (Exception e) {
                Scans.setSent(this, name, "failed:net");
                ui.post(() -> { refreshList();
                    Snackbar.make(root, "Saved on your phone, but sending failed: " + e.getMessage(), Snackbar.LENGTH_LONG).show(); });
            }
        });
    }

    // ------------------------------------------------------------------ file actions

    private Uri uriFor(Scans.Item it) {
        return FileProvider.getUriForFile(this, getPackageName() + ".files", it.pdf);
    }

    private void open(Scans.Item it) {
        Intent v = new Intent(Intent.ACTION_VIEW).setDataAndType(uriFor(it), "application/pdf")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try { startActivity(v); }
        catch (ActivityNotFoundException e) { Toast.makeText(this, "No PDF viewer on this phone. Use Share to send it to one.", Toast.LENGTH_LONG).show(); }
    }

    private void share(Scans.Item it) {
        Intent s = new Intent(Intent.ACTION_SEND).setType("application/pdf")
                .putExtra(Intent.EXTRA_STREAM, uriFor(it))
                .putExtra(Intent.EXTRA_SUBJECT, it.name())
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(s, "Share " + it.name()));
    }

    private void itemMenu(View anchor, Scans.Item it) {
        PopupMenu m = new PopupMenu(this, anchor);
        Menu mm = m.getMenu();
        mm.add(0, 1, 0, "Open");
        mm.add(0, 2, 1, "Share");
        mm.add(0, 3, 2, Link.linked(this) ? "Send to computer" : "Send to computer (link first)");
        mm.add(0, 4, 3, "Rename");
        mm.add(0, 5, 4, "Save copy to Downloads");
        mm.add(0, 6, 5, "Delete");
        m.setOnMenuItemClickListener(x -> {
            switch (x.getItemId()) {
                case 1: open(it); break;
                case 2: share(it); break;
                case 3: if (Link.linked(this)) send(it); else scanLinkCode(); break;
                case 4: rename(it); break;
                case 5: work.execute(() -> { boolean ok = Scans.copyToDownloads(this, it);
                        ui.post(() -> Toast.makeText(this, ok ? "Saved in Downloads › AC Scanner" : "Could not save to Downloads", Toast.LENGTH_SHORT).show()); }); break;
                case 6: confirmDelete(it); break;
                default: return false;
            }
            return true;
        });
        m.show();
    }

    private void rename(Scans.Item it) {
        EditText e = new EditText(this);
        e.setText(it.name());
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setSelectAllOnFocus(true);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e);
        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle("Rename")
                .setView(box)
                .setPositiveButton("Save", (x, w) -> {
                    String n = e.getText().toString().trim();
                    Scans.Item cur = Scans.get(this, it.name());
                    if (!n.isEmpty() && cur != null) { Scans.rename(this, cur, n); refreshList(); }
                })
                .setNegativeButton("Cancel", null)
                .create();
        d.setOnShowListener(x -> { e.requestFocus(); if (d.getWindow() != null) d.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); });
        d.show();
    }

    private void confirmDelete(Scans.Item it) {
        new AlertDialog.Builder(this)
                .setTitle("Delete this scan?")
                .setMessage(it.name() + "\n\nIt is removed from the app. A copy already saved in Downloads stays there.")
                .setPositiveButton("Delete", (d, w) -> { Scans.delete(it); refreshList(); })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ------------------------------------------------------------------ settings & dialogs

    private void showSettings() {
        LinearLayout l = Ui.col(this);
        l.setPadding(dp(22), dp(10), dp(22), 0);
        CheckBox dl = new CheckBox(this);
        dl.setText("Also save each PDF in Downloads › AC Scanner");
        dl.setChecked(prefs().getBoolean("downloads", true));
        l.addView(dl);

        TextView h1 = Ui.text(this, "PDF quality", 14, c(R.color.ink), true);
        Ui.margins(h1, 0, 16, 0, 4);
        l.addView(h1);
        RadioGroup q = new RadioGroup(this);
        RadioButton q1 = new RadioButton(this); q1.setText("Standard — small files, good for forms"); q1.setId(View.generateViewId());
        RadioButton q2 = new RadioButton(this); q2.setText("High — sharper, bigger files"); q2.setId(View.generateViewId());
        q.addView(q1); q.addView(q2);
        q.check(high() ? q2.getId() : q1.getId());
        l.addView(q);

        TextView h2 = Ui.text(this, "ID card size on the page", 14, c(R.color.ink), true);
        Ui.margins(h2, 0, 16, 0, 4);
        l.addView(h2);
        RadioGroup s = new RadioGroup(this);
        RadioButton s1 = new RadioButton(this); s1.setText("Real size (85.6 × 54 mm), like a photocopy"); s1.setId(View.generateViewId());
        RadioButton s2 = new RadioButton(this); s2.setText("Bigger, easier to read"); s2.setId(View.generateViewId());
        s.addView(s1); s.addView(s2);
        s.check("big".equals(prefs().getString("idsize", "real")) ? s2.getId() : s1.getId());
        l.addView(s);

        TextView about = Ui.text(this, "Your scans are kept only on this phone. When linked, a scan is locked on the phone with a key from the computer's QR code and passed on through assamconverter.com, which deletes it as soon as the computer receives it.\n\nVersion " + BuildConfig.VERSION_NAME, 12.5f, c(R.color.ink3), false);
        Ui.margins(about, 0, 16, 0, 0);
        l.addView(about);

        ScrollView sv = new ScrollView(this);
        sv.addView(l);
        new AlertDialog.Builder(this)
                .setTitle("Settings")
                .setView(sv)
                .setPositiveButton("Done", (d, w) -> prefs().edit()
                        .putBoolean("downloads", dl.isChecked())
                        .putBoolean("high", q.getCheckedRadioButtonId() == q2.getId())
                        .putString("idsize", s.getCheckedRadioButtonId() == s2.getId() ? "big" : "real")
                        .apply())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showBusy(String text) {
        hideBusy();
        LinearLayout l = Ui.row(this);
        l.setPadding(dp(24), dp(22), dp(24), dp(22));
        ProgressBar p = new ProgressBar(this);
        l.addView(p, Ui.lp(dp(36), dp(36)));
        l.addView(Ui.gap(this, 16));
        l.addView(Ui.text(this, text, 15, c(R.color.ink), false));
        busy = new AlertDialog.Builder(this).setView(l).setCancelable(false).create();
        busy.show();
    }

    private void hideBusy() {
        if (busy != null) { try { busy.dismiss(); } catch (Exception ignored) {} busy = null; }
    }

    private void alert(String title, String msg) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this).setTitle(title).setMessage(msg).setPositiveButton("OK", null).show();
    }

}
