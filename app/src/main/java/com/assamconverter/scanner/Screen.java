package com.assamconverter.scanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * The home screen. MainActivity fills it; the screenshot test draws it with sample data.
 * Search and the Documents / ID cards filter work here, on the rows already given.
 */
final class Screen {
    static final int LINK_OFF = 0, LINK_ON = 1, LINK_AWAY = 2;
    static final int SHOW_ALL = 0, SHOW_DOCS = 1, SHOW_IDS = 2;

    interface Actions {
        void scanDocument();
        void scanIdCard();
        void readQr();
        void settings();
        void link();
        void unlink();
        void open(int index);
        void more(View anchor, int index);
    }

    /** one saved scan as shown in the list */
    static final class Row {
        String name, info, status;   // status: "", sending, waiting, done, failed
        boolean idCard;
        long when;                   // when it was made (ms)
        Bitmap thumb;
    }

    private final Context c;
    private final Actions a;
    private final FrameLayout root;
    private final ScrollView scroll;
    private final LinearLayout linkBox, listBox, findBox, chips;
    private final TextView count;
    private final EditText search;
    private final ImageView clear;

    private List<Row> rows = new ArrayList<>();
    private String query = "";
    private int filter = SHOW_ALL;

    // glass icon colours
    static final int[] ORANGE = {0xFFFF9A5C, 0xFFF0453A};
    static final int[] BLUE = {0xFF6A9BFF, 0xFF4B62E0};
    static final int[] TEAL = {0xFF34D8C0, 0xFF12A37F};
    static final int[] AMBER = {0xFFFFC155, 0xFFF08A24};
    static final int[] VIOLET = {0xFFB38BFF, 0xFF7C4DFF};

    Screen(Context c, Actions a, int topInsetPx) {
        this.c = c; this.a = a;
        root = new FrameLayout(c);
        root.setBackground(new Glass.Backdrop(c));
        scroll = new ScrollView(c);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout page = Ui.col(c);
        page.setPadding(dp(18), dp(14) + topInsetPx, dp(18), dp(40));
        scroll.addView(page);
        root.addView(scroll);

        // ---- title
        LinearLayout top = Ui.row(c);
        FrameLayout logo = Glass.mono(c, R.drawable.ic_doc, 0xFFFF8A4C, 42, 21);
        logo.setBackground(Glass.graphite(c, 13, false));
        top.addView(logo);
        top.addView(Ui.gap(c, 12));
        LinearLayout titles = Ui.col(c);
        titles.addView(Ui.serif(c, c.getString(R.string.app_name), 23, ink()));
        titles.addView(Ui.text(c, "by Assam Converter · free, no login", 12.5f, ink3(), false));
        top.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        FrameLayout gear = new FrameLayout(c);
        gear.setBackground(Glass.panel(c, 22));
        gear.addView(Ui.icon(c, R.drawable.ic_settings, ink2(), 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        gear.setContentDescription("Settings");
        gear.setClickable(true);
        gear.setFocusable(true);
        fg(gear, ripple(22));
        gear.setOnClickListener(v -> a.settings());
        top.addView(gear, Ui.lp(dp(44), dp(44)));
        page.addView(top);

        // ---- main action: one big, obvious button
        View hero = hero();
        Ui.margins(hero, 0, 20, 0, 0);
        page.addView(hero);

        // ---- two smaller ones
        LinearLayout tiles = Ui.row(c);
        tiles.setGravity(Gravity.TOP);
        tiles.setBaselineAligned(false);
        tiles.addView(tile(R.drawable.ic_id, BLUE, "ID card", "Both sides on one A4", v -> a.scanIdCard()),
                Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tiles.addView(Ui.gap(c, 12));
        tiles.addView(tile(R.drawable.ic_qr, VIOLET, "Read QR code", "See the link first", v -> a.readQr()),
                Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Ui.margins(tiles, 0, 12, 0, 0);
        page.addView(tiles);

        linkBox = Ui.col(c);
        Ui.margins(linkBox, 0, 12, 0, 0);
        page.addView(linkBox);

        // ---- your scans
        LinearLayout head = Ui.row(c);
        head.addView(Ui.serif(c, "Your scans", 19, ink()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        count = Ui.text(c, "", 13, ink3(), false);
        head.addView(count);
        Ui.margins(head, 4, 26, 4, 10);
        page.addView(head);

        // search + filter (shown once there is something to search)
        findBox = Ui.col(c);
        LinearLayout bar = Ui.row(c);
        bar.setPadding(dp(14), 0, dp(4), 0);
        bar.setBackground(Glass.panel(c, 16));
        bar.setMinimumHeight(dp(50));
        bar.addView(Ui.icon(c, R.drawable.ic_search, ink3(), 20));
        bar.addView(Ui.gap(c, 10));
        search = new EditText(c);
        search.setHint("Search by name or date");
        search.setHintTextColor(ink3());
        search.setTextColor(ink());
        search.setTextSize(15);
        search.setBackground(null);
        search.setSingleLine(true);
        search.setPadding(0, dp(12), 0, dp(12));
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setContentDescription("Search your scans");
        bar.addView(search, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        clear = Ui.icon(c, R.drawable.ic_close, ink2(), 20);
        clear.setPadding(dp(12), dp(12), dp(12), dp(12));
        clear.setLayoutParams(Ui.lp(dp(44), dp(44)));
        clear.setBackground(ripple(22));
        clear.setContentDescription("Clear search");
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> { search.setText(""); hideKeys(); });
        bar.addView(clear);
        findBox.addView(bar);
        chips = Ui.row(c);
        Ui.margins(chips, 0, 10, 0, 4);
        findBox.addView(chips);
        page.addView(findBox);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int co, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int be, int co) {}
            @Override public void afterTextChanged(Editable s) {
                query = s.toString().trim();
                clear.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                drawList();
            }
        });
        search.setOnEditorActionListener((v, id, e) -> {
            if (id == EditorInfo.IME_ACTION_SEARCH || (e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER)) { hideKeys(); return true; }
            return false;
        });

        listBox = Ui.col(c);
        Ui.margins(listBox, 0, 6, 0, 0);
        page.addView(listBox);
        setLink(LINK_OFF);
        setRows(rows);
    }

    View view() { return root; }

    /** for the screenshot test */
    void setQuery(String q) { search.setText(q); }
    void setFilter(int f) { filter = f; drawList(); }

    private void hideKeys() {
        InputMethodManager im = (InputMethodManager) c.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(search.getWindowToken(), 0);
        search.clearFocus();
    }

    /** pressed-state ripple on top of glass (View.setForeground exists for all views only from Android 6) */
    private static void fg(View v, android.graphics.drawable.Drawable d) {
        if (v instanceof FrameLayout || android.os.Build.VERSION.SDK_INT >= 23) v.setForeground(d);
    }

    private int dp(float v) { return Ui.dp(c, v); }
    private int ink() { return Ui.col(c, R.color.ink); }
    private int ink2() { return Ui.col(c, R.color.ink2); }
    private int ink3() { return Ui.col(c, R.color.ink3); }
    private android.graphics.drawable.Drawable ripple(float r) {
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Glass.night(c) ? 0x33FFFFFF : 0x1F000000), null,
                Ui.round(c, 0xFFFFFFFF, 0, r));
    }

    // ------------------------------------------------------------------ buttons

    private View hero() {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(Glass.graphite(c, 26));
        LinearLayout r = Ui.row(c);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(18), dp(18), dp(14), dp(18));
        LinearLayout tx = Ui.col(c);
        TextView t = Ui.text(c, "Scan document", 22, 0xFFFFFFFF, true);
        t.setLetterSpacing(-0.01f);
        tx.addView(t);
        TextView sub = Ui.text(c, "Auto capture, crop and clean-up. Many pages → one A4 PDF.", 13, 0xCCFFFFFF, false);
        Ui.margins(sub, 0, 5, 0, 14);
        tx.addView(sub);
        TextView go = Ui.text(c, "Start scan", 14.5f, 0xFFFFFFFF, true);
        go.setGravity(Gravity.CENTER_VERTICAL);
        go.setPadding(dp(13), dp(9), dp(17), dp(10));
        go.setBackground(Glass.orange(c, 22));
        go.setCompoundDrawablePadding(dp(7));
        android.graphics.drawable.Drawable sc = androidx.core.content.ContextCompat.getDrawable(c, R.drawable.ic_camera);
        if (sc != null) { sc = sc.mutate(); sc.setBounds(0, 0, dp(18), dp(18)); sc.setTint(0xFFFFFFFF); go.setCompoundDrawables(sc, null, null, null); }
        go.setElevation(dp(4));
        tx.addView(go, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        r.addView(tx, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(Ui.gap(c, 10));
        View art = new View(c);
        art.setBackground(new Glass.DocArt(c));
        r.addView(art, Ui.lp(dp(100), dp(126)));
        f.addView(r);
        f.setClickable(true);
        f.setFocusable(true);
        f.setForeground(ripple(26));
        f.setContentDescription("Scan a document");
        f.setOnClickListener(v -> a.scanDocument());
        f.setElevation(dp(6));
        f.setLayoutParams(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return f;
    }

    private View tile(int icon, int[] col, String title, String sub, View.OnClickListener l) {
        LinearLayout t = Ui.col(c);
        t.setPadding(dp(14), dp(14), dp(14), dp(16));
        t.setBackground(Glass.panel(c, 22));
        t.setMinimumHeight(dp(132));
        t.addView(Glass.mono(c, icon, ink(), 42, 21));
        TextView tt = Ui.text(c, title, 16, ink(), true);
        Ui.margins(tt, 0, 14, 0, 2);
        t.addView(tt);
        t.addView(Ui.text(c, sub, 12.5f, ink2(), false));
        t.setClickable(true);
        t.setFocusable(true);
        fg(t, ripple(22));
        t.setContentDescription(title);
        t.setOnClickListener(l);
        return t;
    }

    private TextView glassButton(String s, boolean main) {
        TextView b = Ui.text(c, s, 15, main ? Ui.col(c, R.color.onPrimary) : ink(), true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(main ? Glass.primary(c, 16) : Glass.panel(c, 16));
        b.setPadding(dp(18), dp(12), dp(18), dp(12));
        b.setMinHeight(dp(46));
        b.setClickable(true);
        b.setFocusable(true);
        fg(b, ripple(16));
        return b;
    }

    // ------------------------------------------------------------------ computer link

    void setLink(int state) {
        linkBox.removeAllViews();
        LinearLayout card = Ui.col(c);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setBackground(Glass.panel(c, 22));

        LinearLayout r = Ui.row(c);
        int glyph = state == LINK_ON ? Ui.col(c, R.color.green) : state == LINK_AWAY ? Ui.col(c, R.color.accent) : ink();
        r.addView(Glass.mono(c, R.drawable.ic_computer, glyph, 42, 21));
        r.addView(Ui.gap(c, 12));
        LinearLayout tx = Ui.col(c);
        String title = state == LINK_ON ? "Linked to computer" : state == LINK_AWAY ? "Computer page is closed" : "Send scans to a computer";
        String sub = state == LINK_ON ? "New scans download on the computer as soon as you save them."
                : state == LINK_AWAY ? "Open assamconverter.com/scan and link again. Your scans are still here."
                : "Open assamconverter.com/scan on the computer, then scan the code on that page.";
        LinearLayout tr = Ui.row(c);
        tr.addView(Ui.text(c, title, 15.5f, ink(), true));
        if (state != LINK_OFF) {
            View dot = new View(c);
            dot.setBackground(Ui.round(c, state == LINK_ON ? Ui.col(c, R.color.green) : Ui.col(c, R.color.amber), 0, 5));
            LinearLayout.LayoutParams dl = Ui.lp(dp(9), dp(9));
            dl.leftMargin = dp(8);
            tr.addView(dot, dl);
        }
        tx.addView(tr);
        TextView st = Ui.text(c, sub, 13, ink2(), false);
        Ui.margins(st, 0, 3, 0, 0);
        tx.addView(st);
        r.addView(tx, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(r);

        LinearLayout btns = Ui.row(c);
        Ui.margins(btns, 0, 12, 0, 0);
        if (state == LINK_OFF) {
            TextView b = glassButton("Link to computer", false);
            b.setCompoundDrawablePadding(dp(8));
            android.graphics.drawable.Drawable qr = androidx.core.content.ContextCompat.getDrawable(c, R.drawable.ic_qr);
            if (qr != null) { qr = qr.mutate(); qr.setBounds(0, 0, dp(20), dp(20)); qr.setTint(ink2()); b.setCompoundDrawables(qr, null, null, null); }
            b.setOnClickListener(v -> a.link());
            btns.addView(b, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        } else {
            if (state == LINK_AWAY) {
                TextView again = glassButton("Link again", true);
                again.setOnClickListener(v -> a.link());
                btns.addView(again, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                btns.addView(Ui.gap(c, 10));
            }
            TextView un = glassButton("Unlink", false);
            un.setOnClickListener(v -> a.unlink());
            btns.addView(un, state == LINK_AWAY ? Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1) : Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        card.addView(btns);
        linkBox.addView(card);
    }

    // ------------------------------------------------------------------ the list

    void setRows(List<Row> list) {
        rows = list == null ? new ArrayList<>() : list;
        drawList();
    }

    private boolean matches(Row r) {
        if (filter == SHOW_DOCS && r.idCard) return false;
        if (filter == SHOW_IDS && !r.idCard) return false;
        if (query.isEmpty()) return true;
        String hay = (r.name + " " + r.info + " " + (r.idCard ? "id card aadhaar pan" : "document scan")).toLowerCase(Locale.ROOT);
        for (String word : query.toLowerCase(Locale.ROOT).split("\\s+")) if (!word.isEmpty() && !hay.contains(word)) return false;
        return true;
    }

    private void drawList() {
        listBox.removeAllViews();
        int ids = 0;
        for (Row r : rows) if (r.idCard) ids++;
        int docs = rows.size() - ids;

        findBox.setVisibility(rows.size() >= 2 ? View.VISIBLE : View.GONE);
        chips.removeAllViews();
        chips.addView(chip("All " + rows.size(), filter == SHOW_ALL, SHOW_ALL));
        if (docs > 0 && ids > 0) {
            chips.addView(chip("Documents " + docs, filter == SHOW_DOCS, SHOW_DOCS));
            chips.addView(chip("ID cards " + ids, filter == SHOW_IDS, SHOW_IDS));
        } else if (filter != SHOW_ALL) filter = SHOW_ALL;
        chips.setVisibility(docs > 0 && ids > 0 ? View.VISIBLE : View.GONE);

        if (rows.isEmpty()) {
            count.setText("");
            listBox.addView(empty(R.drawable.ic_doc, AMBER, "No scans yet",
                    "Your PDFs are kept here on your phone, and copied to Downloads › AC Scanner.", null));
            return;
        }

        List<Integer> hit = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) if (matches(rows.get(i))) hit.add(i);
        boolean narrowed = !query.isEmpty() || filter != SHOW_ALL;
        count.setText(narrowed ? hit.size() + " of " + rows.size() : rows.size() + (rows.size() == 1 ? " file" : " files"));

        if (hit.isEmpty()) {
            listBox.addView(empty(R.drawable.ic_search, BLUE, query.isEmpty() ? "Nothing here" : "Nothing matches \"" + query + "\"",
                    "Try part of the name, or a date like \"4 Dec\".", "Clear search"));
            return;
        }

        String lastGroup = null;
        for (int i : hit) {
            Row r = rows.get(i);
            String g = group(r.when);
            if (!g.equals(lastGroup)) {
                TextView gl = Ui.text(c, g.toUpperCase(Locale.ROOT), 11.5f, ink3(), true);
                gl.setLetterSpacing(0.08f);
                Ui.margins(gl, 6, lastGroup == null ? 6 : 14, 6, 8);
                listBox.addView(gl);
                lastGroup = g;
            }
            listBox.addView(row(r, i));
        }
    }

    /** Today / Yesterday / This week / This month / Older */
    static String group(long when) {
        if (when <= 0) return "Older";
        Calendar now = Calendar.getInstance(), t = Calendar.getInstance();
        t.setTimeInMillis(when);
        Calendar start = (Calendar) now.clone();
        start.set(Calendar.HOUR_OF_DAY, 0); start.set(Calendar.MINUTE, 0); start.set(Calendar.SECOND, 0); start.set(Calendar.MILLISECOND, 0);
        long day = 86_400_000L, s = start.getTimeInMillis();
        if (when >= s) return "Today";
        if (when >= s - day) return "Yesterday";
        if (when >= s - 6 * day) return "This week";
        if (t.get(Calendar.YEAR) == now.get(Calendar.YEAR) && t.get(Calendar.MONTH) == now.get(Calendar.MONTH)) return "This month";
        return "Older";
    }

    private View chip(String label, boolean on, int which) {
        TextView t = Ui.text(c, label, 13, on ? Ui.col(c, R.color.onPrimary) : ink2(), true);
        t.setPadding(dp(14), dp(7), dp(14), dp(8));
        t.setBackground(on ? Ui.round(c, Ui.col(c, R.color.primary), 0, 18) : Glass.panel(c, 18));
        t.setClickable(true);
        t.setFocusable(true);
        t.setOnClickListener(v -> { filter = which; drawList(); });
        LinearLayout.LayoutParams p = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.rightMargin = dp(8);
        t.setLayoutParams(p);
        return t;
    }

    private View empty(int icon, int[] col, String title, String sub, String button) {
        LinearLayout e = Ui.col(c);
        e.setGravity(Gravity.CENTER_HORIZONTAL);
        e.setPadding(dp(20), dp(24), dp(20), dp(24));
        e.setBackground(Glass.panel(c, 22));
        e.addView(Glass.mono(c, icon, ink2(), 44, 22));
        TextView t1 = Ui.text(c, title, 15.5f, ink(), true);
        t1.setGravity(Gravity.CENTER);
        Ui.margins(t1, 0, 12, 0, 4);
        e.addView(t1);
        TextView t2 = Ui.text(c, sub, 13, ink2(), false);
        t2.setGravity(Gravity.CENTER);
        e.addView(t2);
        if (button != null) {
            TextView b = glassButton(button, false);
            b.setOnClickListener(v -> { search.setText(""); filter = SHOW_ALL; drawList(); });
            LinearLayout.LayoutParams bp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bp.topMargin = dp(14);
            e.addView(b, bp);
        }
        return e;
    }

    private View row(Row it, int index) {
        LinearLayout r = Ui.row(c);
        r.setPadding(dp(10), dp(10), dp(4), dp(10));
        r.setBackground(Glass.panel(c, 18));
        fg(r, ripple(18));
        LinearLayout.LayoutParams rp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.bottomMargin = dp(10);
        r.setLayoutParams(rp);

        FrameLayout tf = new FrameLayout(c);
        tf.setBackground(Ui.round(c, 0xFFFFFFFF, Glass.night(c) ? 0x33FFFFFF : 0x1A000000, 8));
        tf.setPadding(dp(1), dp(1), dp(1), dp(1));
        ImageView th = new ImageView(c);
        th.setScaleType(ImageView.ScaleType.CENTER_CROP);
        if (it.thumb != null) th.setImageBitmap(it.thumb);
        else { th.setImageResource(R.drawable.ic_doc); th.setColorFilter(0xFFB5A78D); th.setScaleType(ImageView.ScaleType.CENTER_INSIDE); }
        tf.addView(th, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        tf.setClipToOutline(true);
        tf.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(8)); }
        });
        r.addView(tf, Ui.lp(dp(46), dp(60)));
        r.addView(Ui.gap(c, 12));

        LinearLayout tx = Ui.col(c);
        TextView name = Ui.text(c, it.name, 15, ink(), true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tx.addView(name);
        TextView info = Ui.text(c, it.info, 12.5f, ink3(), false);
        Ui.margins(info, 0, 1, 0, 0);
        tx.addView(info);
        TextView chip = status(it.status);
        if (chip != null) {
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(7);
            tx.addView(chip, cp);
        }
        r.addView(tx, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView more = Ui.icon(c, R.drawable.ic_more, ink2(), 24);
        more.setPadding(dp(10), dp(10), dp(10), dp(10));
        more.setLayoutParams(Ui.lp(dp(44), dp(44)));
        more.setBackground(ripple(22));
        more.setContentDescription("More options for " + it.name);
        more.setOnClickListener(v -> a.more(v, index));
        r.addView(more);

        r.setOnClickListener(v -> a.open(index));
        r.setOnLongClickListener(v -> { a.more(more, index); return true; });
        return r;
    }

    private TextView status(String s) {
        if (s == null || s.isEmpty()) return null;
        String t; int col;
        if (s.startsWith("sending")) { t = "Sending to computer…"; col = Ui.col(c, R.color.accent); }
        else if (s.startsWith("waiting")) { t = "Sent · waiting for the computer"; col = Ui.col(c, R.color.amber); }
        else if (s.equals("done")) { t = "✓ On computer"; col = Ui.col(c, R.color.green); }
        else if (s.startsWith("failed")) { t = "Not sent yet"; col = Ui.col(c, R.color.amber); }
        else return null;
        TextView chip = Ui.text(c, t, 12, col, true);
        chip.setTypeface(Typeface.DEFAULT_BOLD);
        chip.setPadding(dp(9), dp(3), dp(9), dp(4));
        chip.setBackground(Glass.chip(c, col));
        return chip;
    }
}
