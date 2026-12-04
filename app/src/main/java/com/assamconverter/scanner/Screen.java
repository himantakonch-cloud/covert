package com.assamconverter.scanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** The home screen, glass style. MainActivity fills it; the screenshot test draws it with sample data. */
final class Screen {
    static final int LINK_OFF = 0, LINK_ON = 1, LINK_AWAY = 2;

    interface Actions {
        void scanDocument();
        void scanIdCard();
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
        Bitmap thumb;
    }

    private final Context c;
    private final Actions a;
    private final FrameLayout root;
    private final LinearLayout linkBox, listBox;
    private final TextView count;

    // glass icon colours
    static final int[] ORANGE = {0xFFFF9A5C, 0xFFF0453A};
    static final int[] BLUE = {0xFF6A9BFF, 0xFF7C4DFF};
    static final int[] TEAL = {0xFF34D8C0, 0xFF12A37F};
    static final int[] AMBER = {0xFFFFC155, 0xFFF08A24};

    Screen(Context c, Actions a, int topInsetPx) {
        this.c = c; this.a = a;
        root = new FrameLayout(c);
        root.setBackground(new Glass.Backdrop(c));
        ScrollView sv = new ScrollView(c);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        LinearLayout page = Ui.col(c);
        page.setPadding(dp(18), dp(14) + topInsetPx, dp(18), dp(32));
        sv.addView(page);
        root.addView(sv);

        // title
        LinearLayout top = Ui.row(c);
        FrameLayout logo = Glass.icon(c, R.drawable.ic_doc, ORANGE[0], ORANGE[1], 44, 22);
        top.addView(logo);
        top.addView(Ui.gap(c, 12));
        LinearLayout titles = Ui.col(c);
        titles.addView(Ui.serif(c, c.getString(R.string.app_name), 24, ink()));
        titles.addView(Ui.text(c, "Assam Converter · free, no login", 12.5f, ink3(), false));
        top.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        FrameLayout gear = new FrameLayout(c);
        gear.setBackground(Glass.panel(c, 22));
        gear.addView(Ui.icon(c, R.drawable.ic_settings, ink2(), 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        gear.setContentDescription("Settings");
        gear.setClickable(true);
        gear.setFocusable(true);
        fg(gear, ripple());
        gear.setOnClickListener(v -> a.settings());
        top.addView(gear, Ui.lp(dp(44), dp(44)));
        page.addView(top);

        // the two scan buttons
        LinearLayout tiles = Ui.row(c);
        tiles.setGravity(Gravity.TOP);
        tiles.setBaselineAligned(false);
        tiles.addView(tile(true, R.drawable.ic_doc, "Scan document", "Takes the picture by itself and cuts out the page", v -> a.scanDocument()),
                Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        tiles.addView(Ui.gap(c, 12));
        tiles.addView(tile(false, R.drawable.ic_id, "Scan ID card", "Front and back on one A4 page", v -> a.scanIdCard()),
                Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Ui.margins(tiles, 0, 20, 0, 0);
        page.addView(tiles);

        linkBox = Ui.col(c);
        Ui.margins(linkBox, 0, 14, 0, 0);
        page.addView(linkBox);

        LinearLayout head = Ui.row(c);
        head.addView(Ui.serif(c, "Your scans", 19, ink()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        count = Ui.text(c, "", 13, ink3(), false);
        head.addView(count);
        Ui.margins(head, 4, 26, 4, 10);
        page.addView(head);
        listBox = Ui.col(c);
        page.addView(listBox);
        setLink(LINK_OFF);
    }

    View view() { return root; }

    /** pressed-state ripple on top of glass (View.setForeground exists for all views only from Android 6) */
    private static void fg(View v, android.graphics.drawable.Drawable d) {
        if (v instanceof FrameLayout || android.os.Build.VERSION.SDK_INT >= 23) v.setForeground(d);
    }

    private int dp(float v) { return Ui.dp(c, v); }
    private int ink() { return Ui.col(c, R.color.ink); }
    private int ink2() { return Ui.col(c, R.color.ink2); }
    private int ink3() { return Ui.col(c, R.color.ink3); }
    private android.graphics.drawable.Drawable ripple() {
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Glass.night(c) ? 0x33FFFFFF : 0x1F000000), null,
                Ui.round(c, 0xFFFFFFFF, 0, 22));
    }
    private android.graphics.drawable.Drawable ripple(float r) {
        return new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Glass.night(c) ? 0x33FFFFFF : 0x1F000000), null,
                Ui.round(c, 0xFFFFFFFF, 0, r));
    }

    private View tile(boolean main, int icon, String title, String sub, View.OnClickListener l) {
        LinearLayout t = Ui.col(c);
        t.setPadding(dp(16), dp(16), dp(16), dp(18));
        t.setBackground(main ? Glass.tinted(c, 0xF2FF8146, 0xF0D9381E, 24) : Glass.panel(c, 24));
        t.setMinimumHeight(dp(168));
        FrameLayout ic = main ? Glass.icon(c, icon, 0x59FFFFFF, 0x26FFFFFF, 48, 24) : Glass.icon(c, icon, BLUE[0], BLUE[1], 48, 24);
        t.addView(ic);
        TextView tt = Ui.text(c, title, 17, main ? 0xFFFFFFFF : ink(), true);
        Ui.margins(tt, 0, 16, 0, 3);
        t.addView(tt);
        t.addView(Ui.text(c, sub, 12.5f, main ? 0xEBFFFFFF : ink2(), false));
        t.setClickable(true);
        t.setFocusable(true);
        fg(t, ripple(24));
        t.setContentDescription(title);
        t.setOnClickListener(l);
        return t;
    }

    private TextView glassButton(String s, boolean main) {
        TextView b = Ui.text(c, s, 15, main ? 0xFFFFFFFF : ink(), true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(main ? Glass.tinted(c, 0xF2FF8146, 0xF0D9381E, 16) : Glass.panel(c, 16));
        b.setPadding(dp(18), dp(12), dp(18), dp(12));
        b.setClickable(true);
        b.setFocusable(true);
        fg(b, ripple(16));
        return b;
    }

    void setLink(int state) {
        linkBox.removeAllViews();
        LinearLayout card = Ui.col(c);
        card.setPadding(dp(16), dp(16), dp(16), dp(16));
        card.setBackground(Glass.panel(c, 22));

        LinearLayout r = Ui.row(c);
        int[] col = state == LINK_ON ? TEAL : state == LINK_AWAY ? AMBER : TEAL;
        r.addView(Glass.icon(c, R.drawable.ic_computer, col[0], col[1], 42, 22));
        r.addView(Ui.gap(c, 12));
        LinearLayout tx = Ui.col(c);
        String title = state == LINK_ON ? "Linked to computer" : state == LINK_AWAY ? "Computer page is closed" : "Send scans to a computer";
        String sub = state == LINK_ON ? "New scans download on the computer as soon as you save them."
                : state == LINK_AWAY ? "Open assamconverter.com/scan and link again. Your scans are still here."
                : "Open assamconverter.com/scan on the computer and scan the code on that page.";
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
        Ui.margins(btns, 0, 14, 0, 0);
        if (state == LINK_OFF) {
            TextView b = glassButton("Link to computer", true);
            b.setCompoundDrawablePadding(dp(8));
            android.graphics.drawable.Drawable qr = androidx.core.content.ContextCompat.getDrawable(c, R.drawable.ic_qr);
            if (qr != null) { qr = qr.mutate(); qr.setBounds(0, 0, dp(20), dp(20)); qr.setTint(0xFFFFFFFF); b.setCompoundDrawables(qr, null, null, null); }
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

    void setRows(List<Row> rows) {
        listBox.removeAllViews();
        count.setText(rows.isEmpty() ? "" : rows.size() + (rows.size() == 1 ? " file" : " files"));
        if (rows.isEmpty()) {
            LinearLayout e = Ui.col(c);
            e.setGravity(Gravity.CENTER_HORIZONTAL);
            e.setPadding(dp(20), dp(26), dp(20), dp(26));
            e.setBackground(Glass.panel(c, 22));
            FrameLayout ic = Glass.icon(c, R.drawable.ic_doc, AMBER[0], AMBER[1], 46, 22);
            e.addView(ic);
            TextView t1 = Ui.text(c, "No scans yet", 15.5f, ink(), true);
            t1.setGravity(Gravity.CENTER);
            Ui.margins(t1, 0, 12, 0, 4);
            e.addView(t1);
            TextView t2 = Ui.text(c, "Your PDFs are kept here on your phone, and copied to Downloads › AC Scanner.", 13, ink2(), false);
            t2.setGravity(Gravity.CENTER);
            e.addView(t2);
            listBox.addView(e);
            return;
        }
        for (int i = 0; i < rows.size(); i++) listBox.addView(row(rows.get(i), i));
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
        TextView chip = chip(it.status);
        if (chip != null) {
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.topMargin = dp(7);
            tx.addView(chip, cp);
        }
        r.addView(tx, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        ImageView more = Ui.icon(c, R.drawable.ic_more, ink2(), 24);
        more.setPadding(dp(10), dp(10), dp(10), dp(10));
        more.setLayoutParams(Ui.lp(dp(44), dp(44)));
        more.setBackground(ripple());
        more.setContentDescription("More options for " + it.name);
        more.setOnClickListener(v -> a.more(v, index));
        r.addView(more);

        r.setOnClickListener(v -> a.open(index));
        r.setOnLongClickListener(v -> { a.more(more, index); return true; });
        return r;
    }

    private TextView chip(String s) {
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
