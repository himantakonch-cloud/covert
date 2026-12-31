package com.assamconverter.scanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Edit one page (1.5.1). Four tabs:
 *  Crop    – crop frame, turn left / right, full page, scan again, delete
 *  Colour  – Original, Clean, Grey, Black & white, Bright colour
 *  Adjust  – brightness and contrast
 *  Remove  – paint over marks, stains, fingers or pen lines in the paper colour
 */
final class Editor {
    /** what to do to the page when Done is pressed */
    static final class Result {
        int turns;              // quarter turns clockwise (0–3) on top of what was shown
        RectF crop;             // fractions of the turned picture
        boolean cropped;
        int look;               // Filters.ORIGINAL …
        int brightness, contrast;
        List<CropView.Stroke> strokes;
        boolean changesPixels() { return cropped || look != Filters.ORIGINAL || brightness != 0 || contrast != 0 || !strokes.isEmpty(); }
    }

    interface Actions {
        void cancel();
        void done(Result r);
        void retake();
        void delete();
    }

    private static final int CROP = 0, COLOUR = 1, ADJUST = 2, REMOVE = 3;
    private static final int BG = 0xFF101114, BAR = 0xFF17181C, LINE = 0x1FFFFFFF, ORANGE = 0xFFFF8A4C;

    private final Context c;
    private final FrameLayout root;
    private final CropView crop;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private Bitmap base;        // the page as it is now, turned as shown
    private Bitmap looked;      // base with the chosen colour look
    private int turns = 0, look = Filters.ORIGINAL, brightness = 0, contrast = 0;
    private int job = 0;

    private final TextView[] tabs = new TextView[4];
    private final FrameLayout panel;
    private final TextView hint;
    private final View[] panels = new View[4];
    private final List<View> lookCards = new ArrayList<>();
    private TextView undoBtn;

    Editor(Context c, Bitmap picture, String title, int topInset, Actions a) {
        this.c = c;
        base = picture;
        looked = picture;
        crop = new CropView(c);
        crop.setBitmap(looked);
        crop.setPaper(0xFFFFFFFF);
        work.execute(() -> { int p = Filters.paper(picture); ui.post(() -> crop.setPaper(p)); });

        root = new FrameLayout(c);
        root.setBackgroundColor(BG);
        root.setClickable(true);
        LinearLayout col = Ui.col(c);
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // top: close · title · done
        LinearLayout top = Ui.row(c);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(8), dp(8) + topInset, dp(12), dp(8));
        ImageView x = Ui.icon(c, R.drawable.ic_close, 0xFFFFFFFF, 24);
        x.setPadding(dp(12), dp(12), dp(12), dp(12));
        x.setLayoutParams(Ui.lp(dp(48), dp(48)));
        x.setBackground(Ui.press(c, 0x00000000, 0, 24));
        x.setContentDescription("Cancel");
        x.setClickable(true);
        x.setOnClickListener(v -> { work.shutdownNow(); a.cancel(); });
        top.addView(x);
        TextView t = Ui.text(c, title, 16, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        top.addView(t, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView doneBtn = Ui.text(c, "Done", 15, 0xFFFFFFFF, true);
        doneBtn.setGravity(Gravity.CENTER);
        doneBtn.setPadding(dp(20), dp(10), dp(20), dp(10));
        doneBtn.setBackground(Glass.orange(c, 20));
        doneBtn.setClickable(true);
        doneBtn.setOnClickListener(v -> {
            Result r = new Result();
            r.turns = turns; r.crop = new RectF(crop.crop); r.cropped = crop.cropped();
            r.look = look; r.brightness = brightness; r.contrast = contrast;
            r.strokes = new ArrayList<>(crop.strokes);
            work.shutdownNow();
            a.done(r);
        });
        top.addView(doneBtn);
        col.addView(top);

        col.addView(crop, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        hint = Ui.text(c, "", 13, 0xB3FFFFFF, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(dp(16), 0, dp(16), dp(8));
        col.addView(hint, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // bottom: the tool panel, then the tabs
        LinearLayout bottom = Ui.col(c);
        bottom.setBackgroundColor(BAR);
        panel = new FrameLayout(c);
        panel.setMinimumHeight(dp(96));
        bottom.addView(panel, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        panels[CROP] = cropPanel(a);
        panels[COLOUR] = colourPanel();
        panels[ADJUST] = adjustPanel();
        panels[REMOVE] = removePanel();
        for (View p : panels) panel.addView(p, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL));

        View rule = new View(c);
        rule.setBackgroundColor(LINE);
        bottom.addView(rule, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        LinearLayout tabRow = Ui.row(c);
        tabRow.setPadding(dp(10), dp(8), dp(10), dp(10));
        String[] names = {"Crop", "Colour", "Adjust", "Remove"};
        for (int i = 0; i < 4; i++) {
            final int k = i;
            TextView tb = Ui.text(c, names[i], 13.5f, 0xB3FFFFFF, true);
            tb.setGravity(Gravity.CENTER);
            tb.setPadding(0, dp(9), 0, dp(10));
            tb.setClickable(true);
            tb.setOnClickListener(v -> show(k));
            tabs[i] = tb;
            tabRow.addView(tb, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        bottom.addView(tabRow);
        col.addView(bottom);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(bottom, (v, ins) -> {
            int b = ins.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(0, 0, 0, b);
            return ins;
        });
        crop.setOnChange(this::refreshUndo);
        show(CROP);
        makeLookThumbs();
    }

    View view() { return root; }
    CropView cropView() { return crop; }

    /** for the screenshot test: open a tab and apply a look right away */
    void tab(int which) { show(which); }
    void lookNow(int k) {
        look = k; markLook();
        looked = Filters.apply(base, k);
        for (int i = 0; i < Filters.NAMES.length; i++)
            ((ImageView) ((LinearLayout) lookCards.get(i)).getChildAt(0)).setImageBitmap(Filters.apply(Images.thumb(base, 150), i));
        crop.setBitmap(looked);
    }

    // ------------------------------------------------------------------ tabs

    private void show(int which) {
        for (int i = 0; i < 4; i++) {
            boolean on = i == which;
            panels[i].setVisibility(on ? View.VISIBLE : View.GONE);
            tabs[i].setTextColor(on ? 0xFF15161A : 0xB3FFFFFF);
            tabs[i].setBackground(on ? Ui.round(c, 0xFFF0EEE9, 0, 18) : null);
        }
        crop.setErase(which == REMOVE);
        String[] h = {
                "Drag the orange corners to crop",
                "Clean makes shadows and grey paper white",
                "Change brightness and contrast",
                "Paint over a mark, stain or finger to remove it"};
        hint.setText(h[which]);
    }

    // ------------------------------------------------------------------ crop

    private View cropPanel(Actions a) {
        LinearLayout bar = Ui.row(c);
        bar.setPadding(dp(6), dp(10), dp(6), dp(8));
        bar.addView(tool(R.drawable.ic_rotate_l, "Turn left", v -> turn(false)), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(tool(R.drawable.ic_rotate_r, "Turn right", v -> turn(true)), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(tool(R.drawable.ic_crop, "Full page", v -> crop.reset()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(tool(R.drawable.ic_camera, "Scan again", v -> { work.shutdownNow(); a.retake(); }), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(tool(R.drawable.ic_delete, "Delete", v -> { work.shutdownNow(); a.delete(); }), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        return bar;
    }

    private void turn(boolean right) {
        Matrix m = new Matrix();
        m.postRotate(right ? 90 : -90);
        base = Bitmap.createBitmap(base, 0, 0, base.getWidth(), base.getHeight(), m, true);
        looked = look == Filters.ORIGINAL ? base : Bitmap.createBitmap(looked, 0, 0, looked.getWidth(), looked.getHeight(), m, true);
        crop.turnFrame(right);
        crop.setBitmap(looked);
        turns = (turns + (right ? 1 : 3)) % 4;
    }

    // ------------------------------------------------------------------ colour

    private View colourPanel() {
        HorizontalScrollView hs = new HorizontalScrollView(c);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = Ui.row(c);
        row.setPadding(dp(12), dp(12), dp(12), dp(10));
        for (int i = 0; i < Filters.NAMES.length; i++) {
            final int k = i;
            LinearLayout card = Ui.col(c);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(4), dp(4), dp(4), dp(6));
            ImageView th = new ImageView(c);
            th.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.setBackground(Ui.round(c, 0xFF2A2C33, 0, 10));
            th.setClipToOutline(true);
            card.addView(th, Ui.lp(dp(60), dp(76)));
            TextView l = Ui.text(c, Filters.NAMES[i], 12, 0xD9FFFFFF, true);
            l.setGravity(Gravity.CENTER);
            l.setSingleLine(true);
            LinearLayout.LayoutParams lp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(6);
            card.addView(l, lp);
            card.setClickable(true);
            card.setContentDescription(Filters.NAMES[i]);
            card.setOnClickListener(v -> setLook(k));
            lookCards.add(card);
            LinearLayout.LayoutParams cp = Ui.lp(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.rightMargin = dp(6);
            row.addView(card, cp);
        }
        hs.addView(row);
        markLook();
        return hs;
    }

    private void makeLookThumbs() {
        final Bitmap src = Images.thumb(base, 150);
        work.execute(() -> {
            for (int i = 0; i < Filters.NAMES.length; i++) {
                Bitmap b = Filters.apply(src, i);
                final int k = i;
                ui.post(() -> {
                    View card = lookCards.get(k);
                    ((ImageView) ((LinearLayout) card).getChildAt(0)).setImageBitmap(b);
                });
            }
        });
    }

    private void markLook() {
        for (int i = 0; i < lookCards.size(); i++) {
            View th = ((LinearLayout) lookCards.get(i)).getChildAt(0);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(dp(10));
            g.setColor(0xFF2A2C33);
            if (i == look) g.setStroke(dp(2.5f), ORANGE);
            th.setBackground(g);
            th.setPadding(i == look ? dp(3) : 0, i == look ? dp(3) : 0, i == look ? dp(3) : 0, i == look ? dp(3) : 0);
        }
    }

    private void setLook(int k) {
        if (k == look) return;
        look = k;
        markLook();
        final int my = ++job;
        final Bitmap src = base;
        if (k == Filters.ORIGINAL) { looked = base; crop.setBitmap(looked); repaper(); return; }
        hint.setText("Applying " + Filters.NAMES[k] + "…");
        work.execute(() -> {
            Bitmap out;
            try { out = Filters.apply(src, k); } catch (Throwable e) { out = null; }
            final Bitmap res = out;
            ui.post(() -> {
                if (my != job || res == null) return;
                looked = res;
                crop.setBitmap(looked);
                hint.setText("Clean makes shadows and grey paper white");
                repaper();
            });
        });
    }

    private void repaper() {
        final Bitmap b = looked;
        work.execute(() -> { int p = Filters.paper(b); ui.post(() -> crop.setPaper(p)); });
    }

    // ------------------------------------------------------------------ adjust

    private View adjustPanel() {
        LinearLayout col = Ui.col(c);
        col.setPadding(dp(18), dp(10), dp(18), dp(6));
        col.addView(slider("Brightness", v -> { brightness = v; crop.setLook(Filters.adjust(brightness, contrast)); }));
        col.addView(slider("Contrast", v -> { contrast = v; crop.setLook(Filters.adjust(brightness, contrast)); }));
        return col;
    }

    private interface IntCb { void on(int v); }

    private View slider(String label, IntCb cb) {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView l = Ui.text(c, label, 13, 0xD9FFFFFF, true);
        r.addView(l, Ui.lp(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT));
        SeekBar sb = new SeekBar(c);
        sb.setMax(200);
        sb.setProgress(100);
        sb.getProgressDrawable().setTint(ORANGE);
        sb.getThumb().setTint(ORANGE);
        TextView val = Ui.text(c, "0", 13, 0xB3FFFFFF, false);
        val.setGravity(Gravity.END);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean user) { int v = p - 100; val.setText(v > 0 ? "+" + v : String.valueOf(v)); cb.on(v); }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        r.addView(sb, Ui.lp(0, dp(40), 1));
        val.setOnClickListener(v -> sb.setProgress(100));
        r.addView(val, Ui.lp(dp(40), ViewGroup.LayoutParams.WRAP_CONTENT));
        return r;
    }

    // ------------------------------------------------------------------ remove marks

    private View removePanel() {
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(16), dp(12), dp(16), dp(10));
        TextView lab = Ui.text(c, "Brush", 13, 0xD9FFFFFF, true);
        r.addView(lab, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final float[] sizes = {0.018f, 0.035f, 0.07f};
        final String[] names = {"Small", "Medium", "Large"};
        final List<TextView> chips = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            final int k = i;
            TextView ch = Ui.text(c, names[i], 12.5f, 0xD9FFFFFF, true);
            ch.setPadding(dp(12), dp(7), dp(12), dp(8));
            ch.setClickable(true);
            ch.setOnClickListener(v -> {
                crop.setBrush(sizes[k]);
                for (int j = 0; j < 3; j++) {
                    chips.get(j).setTextColor(j == k ? 0xFF15161A : 0xD9FFFFFF);
                    chips.get(j).setBackground(j == k ? Ui.round(c, 0xFFF0EEE9, 0, 16) : Ui.round(c, 0x00000000, 0x33FFFFFF, 16));
                }
            });
            chips.add(ch);
            LinearLayout.LayoutParams lp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(8);
            r.addView(ch, lp);
        }
        chips.get(1).performClick();
        View sp = new View(c);
        r.addView(sp, Ui.lp(0, 1, 1));
        undoBtn = Ui.text(c, "Undo", 13.5f, 0xFFFFFFFF, true);
        undoBtn.setPadding(dp(14), dp(8), dp(14), dp(9));
        undoBtn.setBackground(Ui.round(c, 0x26FFFFFF, 0, 18));
        undoBtn.setClickable(true);
        undoBtn.setOnClickListener(v -> { crop.undoStroke(); refreshUndo(); });
        r.addView(undoBtn);
        refreshUndo();
        return r;
    }

    private void refreshUndo() {
        if (undoBtn != null) undoBtn.setAlpha(crop.strokes.isEmpty() ? 0.35f : 1f);
    }

    // ------------------------------------------------------------------ bits

    private View tool(int icon, String label, View.OnClickListener l) {
        LinearLayout b = Ui.col(c);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, dp(8), 0, dp(8));
        b.setBackground(Ui.press(c, 0x00000000, 0, 14));
        b.setClickable(true); b.setFocusable(true);
        b.setContentDescription(label);
        b.addView(Ui.icon(c, icon, 0xFFFFFFFF, 24));
        TextView t = Ui.text(c, label, 11.5f, 0xD9FFFFFF, false);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        Ui.margins(t, 0, 6, 0, 0);
        b.addView(t);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(float v) { return Ui.dp(c, v); }
}
