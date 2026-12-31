package com.assamconverter.scanner;

import android.content.Context;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Map;

/** The card shown after reading a QR code: what it holds, any warnings, and Open / Copy / Share. */
final class QrResult {
    interface Actions {
        void open(Qr.Info info);
        void copy(Qr.Info info);
        void share(Qr.Info info);
        void close();
    }

    private QrResult() {}

    static int icon(String kind) {
        switch (kind) {
            case Qr.LINK: return R.drawable.ic_link;
            case Qr.UPI: return R.drawable.ic_rupee;
            case Qr.WIFI: return R.drawable.ic_wifi;
            case Qr.PHONE: case Qr.CONTACT: case Qr.SMS: return R.drawable.ic_phone;
            case Qr.PRODUCT: return R.drawable.ic_qr;
            default: return R.drawable.ic_text;
        }
    }

    static int[] colours(String kind) {
        switch (kind) {
            case Qr.LINK: return Screen.BLUE;
            case Qr.UPI: return Screen.TEAL;
            case Qr.WIFI: return Screen.VIOLET;
            case Qr.PHONE: case Qr.CONTACT: case Qr.SMS: return Screen.TEAL;
            default: return Screen.AMBER;
        }
    }

    /** @param heading optional line above everything, e.g. "This isn't a computer link code" */
    static View build(Context c, Qr.Info info, String heading, Actions a) {
        int ink = Ui.col(c, R.color.ink), ink2 = Ui.col(c, R.color.ink2), ink3 = Ui.col(c, R.color.ink3);
        boolean night = Glass.night(c);

        LinearLayout card = Ui.col(c);
        card.setPadding(dp(c, 20), dp(c, 18), dp(c, 20), dp(c, 20));
        card.setBackground(Ui.round(c, Ui.col(c, R.color.card), Ui.col(c, R.color.line), 26));

        // grab handle
        View handle = new View(c);
        handle.setBackground(Ui.round(c, Ui.col(c, R.color.line), 0, 3));
        LinearLayout.LayoutParams hp = Ui.lp(dp(c, 40), dp(c, 5));
        hp.gravity = Gravity.CENTER_HORIZONTAL;
        hp.bottomMargin = dp(c, 14);
        card.addView(handle, hp);

        if (heading != null) {
            TextView h = Ui.text(c, heading, 13, Ui.col(c, R.color.amber), true);
            h.setPadding(dp(c, 12), dp(c, 8), dp(c, 12), dp(c, 8));
            h.setBackground(Ui.round(c, Ui.col(c, R.color.amberSoft), 0, 12));
            Ui.margins(h, 0, 0, 0, 14);
            card.addView(h);
        }

        // kind + close
        LinearLayout top = Ui.row(c);
        int[] col = colours(info.kind);
        top.addView(Glass.mono(c, icon(info.kind), Ui.col(c, R.color.ink), 40, 20));
        top.addView(Ui.gap(c, 12));
        TextView kind = Ui.text(c, info.title.toUpperCase(java.util.Locale.ROOT), 12, ink3, true);
        kind.setLetterSpacing(0.08f);
        top.addView(kind, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageView x = Ui.icon(c, R.drawable.ic_close, ink2, 22);
        x.setPadding(dp(c, 9), dp(c, 9), dp(c, 9), dp(c, 9));
        x.setLayoutParams(Ui.lp(dp(c, 40), dp(c, 40)));
        x.setBackground(Ui.press(c, night ? 0x14FFFFFF : 0x0D000000, 0, 20));
        x.setContentDescription("Close");
        x.setOnClickListener(v -> a.close());
        top.addView(x);
        card.addView(top);

        // the big line
        TextView main = Ui.serif(c, info.main, info.main.length() > 60 ? 17 : 23, ink);
        main.setTextIsSelectable(true);
        main.setMaxLines(info.kind.equals(Qr.TEXT) ? 12 : 3);
        main.setEllipsize(TextUtils.TruncateAt.END);
        Ui.margins(main, 0, 14, 0, 0);
        card.addView(main);

        // the full link, exactly as written in the code
        if (info.kind.equals(Qr.LINK)) {
            TextView url = Ui.text(c, info.open, 13.5f, ink2, false);
            url.setTypeface(Typeface.MONOSPACE);
            url.setTextIsSelectable(true);
            url.setMaxLines(4);
            url.setEllipsize(TextUtils.TruncateAt.END);
            url.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
            url.setBackground(Ui.round(c, Ui.col(c, R.color.paper), Ui.col(c, R.color.line), 12));
            Ui.margins(url, 0, 10, 0, 0);
            card.addView(url);
        }

        // details table
        if (!info.rows.isEmpty()) {
            LinearLayout t = Ui.col(c);
            t.setBackground(Ui.round(c, Ui.col(c, R.color.paper), Ui.col(c, R.color.line), 12));
            t.setPadding(dp(c, 12), dp(c, 4), dp(c, 12), dp(c, 4));
            Ui.margins(t, 0, 12, 0, 0);
            for (Map.Entry<String, String> e : info.rows.entrySet()) {
                LinearLayout r = Ui.row(c);
                r.setPadding(0, dp(c, 7), 0, dp(c, 7));
                r.addView(Ui.text(c, e.getKey(), 13, ink3, false), Ui.lp(dp(c, 92), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView v = Ui.text(c, e.getValue(), 14.5f, ink, true);
                v.setTextIsSelectable(true);
                r.addView(v, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                t.addView(r);
            }
            card.addView(t);
        }

        for (String w : info.warnings) {
            LinearLayout wr = Ui.row(c);
            wr.setGravity(Gravity.TOP);
            wr.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
            wr.setBackground(Ui.round(c, Ui.col(c, R.color.amberSoft), 0, 12));
            wr.addView(Ui.icon(c, R.drawable.ic_warn, Ui.col(c, R.color.amber), 18));
            wr.addView(Ui.gap(c, 10));
            wr.addView(Ui.text(c, w, 13.5f, night ? Ui.col(c, R.color.amber) : 0xFF7A3A06, false), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            Ui.margins(wr, 0, 10, 0, 0);
            card.addView(wr);
        }

        if (info.note != null) {
            TextView n = Ui.text(c, info.note, 13, ink3, false);
            Ui.margins(n, 2, 12, 2, 0);
            card.addView(n);
        }

        // buttons
        if (info.open != null) {
            View go = button(c, info.openLabel, R.drawable.ic_open, true);
            go.setOnClickListener(v -> a.open(info));
            Ui.margins(go, 0, 18, 0, 0);
            card.addView(go);
        }
        LinearLayout two = Ui.row(c);
        Ui.margins(two, 0, info.open != null ? 10 : 18, 0, 0);
        View cp = button(c, info.copyLabel, R.drawable.ic_copy, info.open == null);
        cp.setOnClickListener(v -> a.copy(info));
        two.addView(cp, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        two.addView(Ui.gap(c, 10));
        View sh = button(c, "Share", R.drawable.ic_share, false);
        sh.setOnClickListener(v -> a.share(info));
        two.addView(sh, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(two);

        FrameLayout wrap = new FrameLayout(c);
        wrap.addView(card, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    /** a button with its icon sitting right beside the words, both centred */
    private static View button(Context c, String label, int icon, boolean main) {
        LinearLayout b = Ui.row(c);
        b.setGravity(Gravity.CENTER);
        b.setMinimumHeight(dp(c, 50));
        b.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        b.setBackground(main ? Ui.press(c, Ui.col(c, R.color.primary), 0, 16) : Ui.press(c, Ui.col(c, R.color.paper), Ui.col(c, R.color.line), 16));
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription(label);
        b.addView(Ui.icon(c, icon, main ? Ui.col(c, R.color.onPrimary) : Ui.col(c, R.color.ink2), 18));
        b.addView(Ui.gap(c, 8));
        TextView t = Ui.text(c, label, 15, main ? Ui.col(c, R.color.onPrimary) : Ui.col(c, R.color.ink), true);
        t.setSingleLine(true);
        b.addView(t);
        return b;
    }

    private static int dp(Context c, float v) { return Ui.dp(c, v); }
}
