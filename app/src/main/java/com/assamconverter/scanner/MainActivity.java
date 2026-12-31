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

    private static final String MODE_DOC = "doc", MODE_FRONT = "front", MODE_BACK = "back", MODE_ADD = "add", MODE_RETAKE = "retake";

    private final ExecutorService work = Executors.newSingleThreadExecutor();   // making PDFs
    private final ExecutorService net = Executors.newSingleThreadExecutor();    // talking to the website
    private final Handler ui = new Handler(Looper.getMainLooper());

    private FrameLayout root;
    private AlertDialog busy;

    private String mode = MODE_DOC;
    private String frontPath;              // ID card: the front side, waiting for the back

    // pages scanned but not saved yet (the "Check your pages" screen)
    private final List<Review.Page> review = new ArrayList<>();
    private Review reviewUi;
    private Editor editorUi;
    private int retakeIndex = -1;
    private int topInset;
    private final androidx.activity.OnBackPressedCallback backCb = new androidx.activity.OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() {
            if (editorUi != null) closeEditor();
            else if (reviewUi != null) askDiscard();
        }
    };
    private String pendingDownloadsCopy;   // Android 9 and older: copy after the permission is given
    private Boolean computerAlive;         // last answer from the website (null = not asked yet)

    private File readyApk;                 // downloaded update waiting for "allow installs"
    private boolean installAfterPermission, updateDialogShown, checkingUpdate;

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
        getOnBackPressedDispatcher().addCallback(this, backCb);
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
        if (installAfterPermission && readyApk != null && Updater.canInstall(this)) { installAfterPermission = false; Updater.install(this, readyApk); }
        else checkForUpdate(false);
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

    private Screen screen;
    private final List<Scans.Item> shown = new ArrayList<>();

    private void buildScreen() {
        // draw behind the status bar so the glass background reaches the top edge
        int top = 0;
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(0x00000000);
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
            if (Build.VERSION.SDK_INT >= 23 && !Glass.night(this)) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            getWindow().getDecorView().setSystemUiVisibility(flags);
            int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
            top = id > 0 ? getResources().getDimensionPixelSize(id) : dp(24);
        }
        topInset = top;
        screen = new Screen(this, new Screen.Actions() {
            @Override public void scanDocument() { startDocScan(); }
            @Override public void scanIdCard() { startIdScan(); }
            @Override public void settings() { showSettings(); }
            @Override public void readQr() { MainActivity.this.readQr(); }
            @Override public void link() { scanLinkCode(); }
            @Override public void unlink() { net.execute(() -> { Link.bye(MainActivity.this); ui.post(() -> { computerAlive = null; drawLinkBox(); refreshList(); }); }); }
            @Override public void open(int i) { if (i < shown.size()) MainActivity.this.open(shown.get(i)); }
            @Override public void more(View anchor, int i) { if (i < shown.size()) itemMenu(anchor, shown.get(i)); }
        }, top);
        root = (FrameLayout) screen.view();
        setContentView(root);
    }

    private void drawLinkBox() {
        if (screen == null) return;
        boolean on = Link.linked(this);
        screen.setLink(!on ? Screen.LINK_OFF : Boolean.FALSE.equals(computerAlive) ? Screen.LINK_AWAY : Screen.LINK_ON);
    }

    private void refreshList() {
        if (screen == null) return;
        shown.clear();
        shown.addAll(Scans.list(this));
        SimpleDateFormat df = new SimpleDateFormat("d MMM, h:mm a", Locale.getDefault());
        List<Screen.Row> rows = new ArrayList<>();
        for (Scans.Item it : shown) {
            Screen.Row r = new Screen.Row();
            r.name = it.name();
            r.idCard = it.kind().equals("id");
            r.info = (r.idCard ? "ID card · " : it.pages() + (it.pages() == 1 ? " page · " : " pages · "))
                    + Formatter.formatShortFileSize(this, it.pdf.length()) + " · " + df.format(new Date(it.created()));
            r.status = it.sent();
            r.when = it.created();
            r.thumb = it.thumb().isFile() ? BitmapFactory.decodeFile(it.thumb().getAbsolutePath()) : null;
            rows.add(r);
        }
        screen.setRows(rows);
    }

    // ------------------------------------------------------------------ scanning

    private void startDocScan() {
        mode = MODE_DOC;
        launchScanner(100);
    }

    private void scanMorePages() {
        mode = MODE_ADD;
        launchScanner(Math.max(1, 100 - review.size()));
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
        if (MODE_RETAKE.equals(mode) || MODE_ADD.equals(mode) || MODE_DOC.equals(mode)) {
            String m = mode;
            mode = MODE_DOC;
            if (!pages.isEmpty()) importPages(pages, m);
        }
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

    /** turn the reviewed pages into one A4 PDF (pages keep their order, turns and crops) */
    private void makeDocument(List<Review.Page> pages, String wanted) {
        showBusy("Making your A4 PDF…");
        final boolean hq = high();
        final List<Review.Page> list = new ArrayList<>(pages);
        work.execute(() -> {
            try {
                Pdf pdf = new Pdf();
                Bitmap thumb = null;
                int maxSide = hq ? 2480 : 1754;      // A4 long side at about 210 / 150 dpi
                int q = hq ? 90 : 82;
                for (Review.Page pg : list) {
                    Bitmap bm = Images.turn(Images.load(this, Uri.fromFile(pg.file), maxSide), pg.rot);
                    if (thumb == null) thumb = Images.thumb(bm, 160);
                    int idx = pdf.addImage(Images.jpeg(bm, q), bm.getWidth(), bm.getHeight());
                    pdf.addFullPage(idx);
                    bm.recycle();
                }
                String name = wanted == null || wanted.trim().isEmpty() ? "Scan " + stamp() : wanted.trim();
                pdf.setTitle(name);
                File tmp = new File(getCacheDir(), "making.pdf");
                pdf.write(tmp);
                Scans.Item it = Scans.add(this, tmp, name, pdf.pageCount(), "doc", thumb);
                ui.post(() -> { clearReview(); closeReview(); saved(it); });
            } catch (Throwable e) {
                ui.post(() -> { hideBusy(); alert("Could not make the PDF", String.valueOf(e.getMessage())); });
            }
        });
    }

    // ------------------------------------------------------------------ check your pages

    /** copy the scanner's pictures to our own folder, then show them for checking */
    private void importPages(List<Uri> uris, String how) {
        showBusy(uris.size() > 1 ? "Getting your " + uris.size() + " pages ready…" : "Getting the page ready…");
        work.execute(() -> {
            List<Review.Page> got = new ArrayList<>();
            File dir = new File(getCacheDir(), "review");
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
            for (Uri u : uris) {
                File f = new File(dir, "p" + System.nanoTime() + ".jpg");
                if (!copyUri(u, f)) continue;
                Review.Page p = new Review.Page();
                p.file = f;
                try { p.thumb = Images.load(this, Uri.fromFile(f), 520); } catch (Exception ignored) {}
                got.add(p);
            }
            ui.post(() -> {
                hideBusy();
                if (got.isEmpty()) { alert("Could not read the scan", "Please try again."); return; }
                if (MODE_RETAKE.equals(how) && retakeIndex >= 0 && retakeIndex < review.size()) {
                    Review.Page old = review.set(retakeIndex, got.get(0));
                    //noinspection ResultOfMethodCallIgnored
                    old.file.delete();
                    closeEditor();
                    retakeIndex = -1;
                } else {
                    if (MODE_DOC.equals(how)) clearReview();
                    review.addAll(got);
                }
                showReview();
                if (MODE_ADD.equals(how)) Snackbar.make(root, got.size() + (got.size() == 1 ? " page added" : " pages added"), Snackbar.LENGTH_SHORT).show();
            });
        });
    }

    private void showReview() {
        if (reviewUi == null) {
            reviewUi = new Review(this, review, "Scan " + stamp(), topInset, new Review.Actions() {
                @Override public void back() { askDiscard(); }
                @Override public void addPages() { scanMorePages(); }
                @Override public void edit(int i) { openEditor(i); }
                @Override public void delete(int i) { deletePage(i); }
                @Override public void save(String name) {
                    if (review.isEmpty()) return;
                    View f = getCurrentFocus();
                    if (f != null) ((android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(f.getWindowToken(), 0);
                    makeDocument(review, name);
                }
            });
            root.addView(reviewUi.view(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        } else reviewUi.update();
        backCb.setEnabled(true);
    }

    private void closeReview() {
        closeEditor();
        if (reviewUi != null) { root.removeView(reviewUi.view()); reviewUi = null; }
        backCb.setEnabled(false);
    }

    private void clearReview() {
        for (Review.Page p : review) //noinspection ResultOfMethodCallIgnored
            p.file.delete();
        review.clear();
    }

    private void askDiscard() {
        if (review.isEmpty()) { closeReview(); return; }
        new AlertDialog.Builder(this)
                .setTitle("Discard this scan?")
                .setMessage(review.size() + (review.size() == 1 ? " page has" : " pages have") + " not been saved yet.")
                .setPositiveButton("Keep editing", null)
                .setNegativeButton("Discard", (d, w) -> { clearReview(); closeReview(); })
                .show();
    }

    private void deletePage(int i) {
        if (i < 0 || i >= review.size()) return;
        closeEditor();
        Review.Page gone = review.remove(i);
        if (reviewUi != null) reviewUi.update();
        Snackbar.make(root, "Page " + (i + 1) + " deleted", Snackbar.LENGTH_LONG)
                .setAction("Undo", v -> { review.add(Math.min(i, review.size()), gone); if (reviewUi != null) reviewUi.update(); })
                .addCallback(new Snackbar.Callback() {
                    @Override public void onDismissed(Snackbar sb, int ev) {
                        if (ev != DISMISS_EVENT_ACTION && !review.contains(gone)) //noinspection ResultOfMethodCallIgnored
                            gone.file.delete();
                    }
                }).show();
    }

    private void openEditor(int i) {
        if (i < 0 || i >= review.size() || editorUi != null) return;
        Review.Page p = review.get(i);
        showBusy("Opening the page…");
        work.execute(() -> {
            Bitmap big = null;
            try { big = Images.turn(Images.load(this, Uri.fromFile(p.file), 1600), p.rot); } catch (Exception ignored) {}
            Bitmap pic = big;
            ui.post(() -> {
                hideBusy();
                if (pic == null) { alert("Could not open the page", "Please try again."); return; }
                editorUi = new Editor(this, pic, "Page " + (i + 1) + " of " + review.size(), topInset, new Editor.Actions() {
                    @Override public void cancel() { closeEditor(); }
                    @Override public void retake() { retakeIndex = review.indexOf(p); mode = MODE_RETAKE; launchScanner(1); }
                    @Override public void delete() { deletePage(review.indexOf(p)); }
                    @Override public void done(Editor.Result r) { applyEdit(p, r); }
                });
                root.addView(editorUi.view(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                backCb.setEnabled(true);
            });
        });
    }

    private void closeEditor() {
        if (editorUi != null) { root.removeView(editorUi.view()); editorUi = null; }
    }

    /** keep a turn as a number; bake a crop, colour look, brightness / contrast and removed marks into a new picture */
    private void applyEdit(Review.Page p, Editor.Result r) {
        int rot = (p.rot + r.turns * 90) % 360;
        if (!r.changesPixels()) {
            p.rot = rot;
            closeEditor();
            if (reviewUi != null) reviewUi.update();
            return;
        }
        showBusy("Saving your changes…");
        work.execute(() -> {
            try {
                Bitmap bm = Images.turn(Images.load(this, Uri.fromFile(p.file), 3200), rot);
                // 1. colour look
                if (r.look != Filters.ORIGINAL) { Bitmap f = Filters.apply(bm, r.look); bm.recycle(); bm = f; }
                // 2. removed marks (painted in the paper colour, on the whole turned page)
                if (!r.strokes.isEmpty()) {
                    if (!bm.isMutable()) { Bitmap m = bm.copy(Bitmap.Config.ARGB_8888, true); bm.recycle(); bm = m; }
                    CropView.paint(new android.graphics.Canvas(bm), r.strokes, bm.getWidth(), bm.getHeight());
                }
                // 3. brightness / contrast
                bm = Filters.bakeAdjust(bm, r.brightness, r.contrast);
                // 4. crop
                Bitmap cut = bm;
                if (r.cropped) {
                    android.graphics.RectF crop = r.crop;
                    int x = Math.round(crop.left * bm.getWidth()), y = Math.round(crop.top * bm.getHeight());
                    int w = Math.max(1, Math.min(bm.getWidth() - x, Math.round(crop.width() * bm.getWidth())));
                    int h = Math.max(1, Math.min(bm.getHeight() - y, Math.round(crop.height() * bm.getHeight())));
                    cut = Bitmap.createBitmap(bm, x, y, w, h);
                }
                File f = new File(p.file.getParentFile(), "p" + System.nanoTime() + ".jpg");
                try (OutputStream o = new FileOutputStream(f)) { cut.compress(Bitmap.CompressFormat.JPEG, 94, o); }
                Bitmap th = Images.thumb(cut, 520);
                if (cut != bm) cut.recycle();
                bm.recycle();
                ui.post(() -> {
                    //noinspection ResultOfMethodCallIgnored
                    p.file.delete();
                    p.file = f; p.rot = 0; p.thumb = th;
                    hideBusy(); closeEditor();
                    if (reviewUi != null) reviewUi.update();
                });
            } catch (Throwable e) {
                ui.post(() -> { hideBusy(); alert("Could not save the changes", String.valueOf(e.getMessage())); });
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
                .addOnSuccessListener(b -> {
                    String raw = b.getRawValue();
                    if (Link.parse(raw) != null) onLinkCode(raw);
                    else showQr(Qr.read(raw), "This isn't a computer link code. On the computer, open assamconverter.com/scan. Here is what this code says:");
                })
                .addOnFailureListener(e -> alert("Code reader not ready",
                        "The code reader comes from Google Play services and may still be downloading. Check the internet and try again in a minute.\n\n(" + e.getMessage() + ")"));
    }

    // ------------------------------------------------------------------ reading any QR code

    /** Read any QR code or barcode and show what it holds before anything is opened. */
    private void readQr() {
        GmsBarcodeScannerOptions o = new GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE, Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A,
                        Barcode.FORMAT_UPC_E, Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39, Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_AZTEC, Barcode.FORMAT_PDF417)
                .enableAutoZoom()
                .build();
        GmsBarcodeScanning.getClient(this, o).startScan()
                .addOnSuccessListener(b -> {
                    String raw = b.getRawValue();
                    if (raw != null && Link.parse(raw) != null) { onLinkCode(raw); return; }
                    showQr(Qr.read(raw), null);
                })
                .addOnFailureListener(e -> alert("Code reader not ready",
                        "The code reader comes from Google Play services and may still be downloading. Check the internet and try again in a minute.\n\n(" + e.getMessage() + ")"));
    }

    private void showQr(Qr.Info info, String heading) {
        if (isFinishing()) return;
        com.google.android.material.bottomsheet.BottomSheetDialog d = new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        View v = QrResult.build(this, info, heading, new QrResult.Actions() {
            @Override public void open(Qr.Info i) { d.dismiss(); openCode(i); }
            @Override public void copy(Qr.Info i) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText(i.title, i.copy));
                Toast.makeText(MainActivity.this, "Copied", Toast.LENGTH_SHORT).show();
            }
            @Override public void share(Qr.Info i) {
                Intent s = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, i.raw);
                startActivity(Intent.createChooser(s, "Share"));
            }
            @Override public void close() { d.dismiss(); }
        });
        int pad = dp(10);
        v.setPadding(pad, 0, pad, pad);
        ScrollView sv = new ScrollView(this);
        sv.addView(v);
        d.setContentView(sv);
        d.setOnShowListener(x -> {
            View sheet = d.findViewById(com.google.android.material.R.id.design_bottom_sheet);
            if (sheet != null) {
                sheet.setBackgroundColor(0x00000000);
                com.google.android.material.bottomsheet.BottomSheetBehavior.from(sheet).setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
            }
        });
        d.show();
    }

    private void openCode(Qr.Info i) {
        if (i.open == null) return;
        Intent v = new Intent(Intent.ACTION_VIEW, Uri.parse(i.open)).addCategory(Intent.CATEGORY_BROWSABLE);
        if (Qr.UPI.equals(i.kind)) v = Intent.createChooser(new Intent(Intent.ACTION_VIEW, Uri.parse(i.open)), "Pay with");
        try { startActivity(v); }
        catch (ActivityNotFoundException e) {
            Toast.makeText(this, Qr.UPI.equals(i.kind) ? "No UPI app found on this phone." : "No app on this phone can open it. Use Copy instead.", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "Could not open it. Use Copy instead.", Toast.LENGTH_LONG).show();
        }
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

    // ------------------------------------------------------------------ app updates

    /** Ask assamconverter.com for a newer version (at most every 3 hours unless asked). */
    private void checkForUpdate(boolean byHand) {
        if (checkingUpdate || updateDialogShown) return;
        SharedPreferences p = prefs();
        boolean mustAsk = p.getInt("upd_required", 0) > BuildConfig.VERSION_CODE;
        if (!byHand && !mustAsk && System.currentTimeMillis() - p.getLong("upd_checked", 0) < 3 * 3600_000L) return;
        checkingUpdate = true;
        if (byHand) showBusy("Checking for updates…");
        net.execute(() -> {
            Updater.Info info = null; String err = null;
            try { info = Updater.check(); } catch (Exception e) { err = e.getMessage(); }
            final Updater.Info fi = info; final String fe = err;
            p.edit().putLong("upd_checked", System.currentTimeMillis()).putInt("upd_required", info != null && info.required() ? info.minCode : 0).apply();
            ui.post(() -> {
                checkingUpdate = false;
                if (byHand) hideBusy();
                if (isFinishing()) return;
                if (fi == null) {
                    Updater.cleanup(this);
                    if (byHand) alert(fe != null ? "Couldn't check" : "You're up to date", fe != null ? fe + " Check the internet and try again." : "AC Scanner " + BuildConfig.VERSION_NAME + " is the latest version.");
                    return;
                }
                if (!byHand && !fi.required() && p.getInt("upd_skip", 0) == fi.code) return;
                showUpdate(fi);
            });
        });
    }

    private void showUpdate(Updater.Info info) {
        updateDialogShown = true;
        StringBuilder m = new StringBuilder("Version " + info.name + " is ready (you have " + BuildConfig.VERSION_NAME + ").");
        if (info.notes != null && !info.notes.trim().isEmpty()) {
            m.append("\n\nWhat's new:");
            for (String line : info.notes.trim().split("\n")) if (!line.trim().isEmpty()) m.append("\n• ").append(line.trim().replaceFirst("^[-•*]\\s*", ""));
        }
        m.append("\n\n").append(Formatter.formatShortFileSize(this, info.size)).append(" download. Your scans stay as they are.");
        if (info.required()) m.append("\n\nThis update is needed to keep using AC Scanner.");
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Update available")
                .setMessage(m.toString())
                .setCancelable(!info.required())
                .setPositiveButton("Update now", (d, w) -> downloadUpdate(info));
        if (!info.required()) {
            b.setNegativeButton("Later", null);
            b.setNeutralButton("Skip this version", (d, w) -> prefs().edit().putInt("upd_skip", info.code).apply());
        }
        AlertDialog d = b.create();
        d.setOnDismissListener(x -> updateDialogShown = false);
        d.show();
    }

    private void downloadUpdate(Updater.Info info) {
        LinearLayout l = Ui.col(this);
        l.setPadding(dp(24), dp(20), dp(24), dp(8));
        TextView t = Ui.text(this, "Downloading version " + info.name + "…", 15, c(R.color.ink), false);
        l.addView(t);
        ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        Ui.margins(bar, 0, 14, 0, 6);
        l.addView(bar);
        TextView pct = Ui.text(this, "0%", 13, c(R.color.ink3), false);
        l.addView(pct);
        final boolean[] stop = {false};
        AlertDialog dl = new AlertDialog.Builder(this).setTitle("Updating AC Scanner").setView(l).setCancelable(false)
                .setNegativeButton("Cancel", (d, w) -> stop[0] = true).create();
        dl.show();
        net.execute(() -> {
            try {
                File f = Updater.download(this, info, new Updater.Progress() {
                    long last;
                    @Override public void at(long done, long total) {
                        long now = System.currentTimeMillis();
                        if (now - last < 120 && done < total) return;
                        last = now;
                        int k = total > 0 ? (int) (1000 * done / total) : 0;
                        ui.post(() -> { bar.setProgress(k); pct.setText((k / 10) + "%  ·  " + Formatter.formatShortFileSize(MainActivity.this, done)
                                + (total > 0 ? " of " + Formatter.formatShortFileSize(MainActivity.this, total) : "")); });
                    }
                    @Override public boolean cancelled() { return stop[0]; }
                });
                ui.post(() -> { try { dl.dismiss(); } catch (Exception ignored) {} readyApk = f; installUpdate(info); });
            } catch (Exception e) {
                ui.post(() -> {
                    try { dl.dismiss(); } catch (Exception ignored) {}
                    if (stop[0]) { if (info.required()) showUpdate(info); return; }
                    new AlertDialog.Builder(this).setTitle("Update didn't download")
                            .setMessage((e.getMessage() != null ? e.getMessage() : "Network problem.") + "\n\nCheck the internet and try again.")
                            .setPositiveButton("Try again", (d, w) -> downloadUpdate(info))
                            .setNegativeButton(info.required() ? "Close" : "Later", (d, w) -> { if (info.required()) finish(); })
                            .setCancelable(!info.required()).show();
                });
            }
        });
    }

    private void installUpdate(Updater.Info info) {
        if (readyApk == null) return;
        if (Updater.canInstall(this)) { Updater.install(this, readyApk); return; }
        new AlertDialog.Builder(this)
                .setTitle("One-time permission")
                .setMessage("To install updates, Android needs you to allow AC Scanner to \"install unknown apps\".\n\nOn the next screen, turn on \"Allow from this source\", then come back — the update will install.")
                .setCancelable(!info.required())
                .setPositiveButton("Open settings", (d, w) -> { installAfterPermission = true; Updater.askInstallPermission(this); })
                .setNegativeButton(info.required() ? "Close" : "Later", (d, w) -> { if (info.required()) finish(); })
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

        TextView upd = Ui.button(this, "Check for updates", false);
        Ui.margins(upd, 0, 18, 0, 0);
        upd.setOnClickListener(v -> checkForUpdate(true));
        l.addView(upd);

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
