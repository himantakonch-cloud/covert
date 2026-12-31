package com.assamconverter.scanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.Collections;
import java.util.List;

/**
 * The screen after scanning: every page as a card. Tap a page to crop or rotate it,
 * hold and drag to change the order, add more pages, then save one PDF.
 */
final class Review {
    /** one scanned page waiting to go into the PDF */
    static final class Page {
        File file;          // the picture
        int rot;            // extra turn in degrees, clockwise: 0, 90, 180, 270
        Bitmap thumb;       // small picture, not turned
        private Bitmap turned; private int turnedRot = -1;
        Bitmap shown() {
            if (thumb == null || rot % 360 == 0) return thumb;
            if (turned == null || turnedRot != rot) {
                Matrix m = new Matrix(); m.postRotate(rot);
                turned = Bitmap.createBitmap(thumb, 0, 0, thumb.getWidth(), thumb.getHeight(), m, true);
                turnedRot = rot;
            }
            return turned;
        }
    }

    interface Actions {
        void back();
        void addPages();
        void edit(int index);
        void delete(int index);
        void save(String name);
    }

    private final Context c;
    private final Actions a;
    private final List<Page> pages;
    private final FrameLayout root;
    private final TextView sub, saveBtn;
    private final EditText name;
    private final Adapter adapter;

    Review(Context c, List<Page> pages, String defaultName, int topInset, Actions a) {
        this.c = c; this.a = a; this.pages = pages;
        root = new FrameLayout(c);
        root.setBackground(new Glass.Backdrop(c));
        root.setClickable(true);   // the home screen underneath must not get touches
        LinearLayout col = Ui.col(c);
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- header
        LinearLayout head = Ui.col(c);
        head.setPadding(dp(14), dp(10) + topInset, dp(18), dp(6));
        LinearLayout top = Ui.row(c);
        FrameLayout back = new FrameLayout(c);
        back.setBackground(Glass.panel(c, 22));
        back.addView(Ui.icon(c, R.drawable.ic_back, ink(), 22), new FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER));
        back.setContentDescription("Back");
        back.setClickable(true); back.setFocusable(true);
        back.setOnClickListener(v -> a.back());
        top.addView(back, Ui.lp(dp(44), dp(44)));
        top.addView(Ui.gap(c, 12));
        LinearLayout titles = Ui.col(c);
        titles.addView(Ui.serif(c, "Check your pages", 22, ink()));
        sub = Ui.text(c, "", 12.5f, Ui.col(c, R.color.ink3), false);
        titles.addView(sub);
        top.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(top);

        LinearLayout nameBox = Ui.row(c);
        nameBox.setBackground(Glass.panel(c, 16));
        nameBox.setPadding(dp(14), 0, dp(10), 0);
        nameBox.setMinimumHeight(dp(50));
        nameBox.addView(Ui.icon(c, R.drawable.ic_edit, Ui.col(c, R.color.ink3), 18));
        nameBox.addView(Ui.gap(c, 10));
        name = new EditText(c);
        name.setText(defaultName);
        name.setHint("File name");
        name.setSingleLine(true);
        name.setTextSize(15);
        name.setTextColor(ink());
        name.setHintTextColor(Ui.col(c, R.color.ink3));
        name.setBackground(null);
        name.setPadding(0, dp(12), 0, dp(12));
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        name.setContentDescription("File name");
        nameBox.addView(name, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Ui.margins(nameBox, 0, 14, 0, 0);
        head.addView(nameBox);

        TextView tip = Ui.text(c, "Tap a page to crop, turn, change colour or remove marks. Hold and drag a page to change the order.", 12.5f, Ui.col(c, R.color.ink2), false);
        Ui.margins(tip, 4, 10, 4, 0);
        head.addView(tip);
        col.addView(head);

        // ---- pages
        RecyclerView list = new RecyclerView(c);
        float wDp = c.getResources().getDisplayMetrics().widthPixels / c.getResources().getDisplayMetrics().density;
        list.setLayoutManager(new GridLayoutManager(c, wDp >= 600 ? 4 : wDp >= 420 ? 3 : 2));
        list.setPadding(dp(12), dp(8), dp(12), dp(16));
        list.setClipToPadding(false);
        adapter = new Adapter();
        list.setAdapter(adapter);
        new ItemTouchHelper(new Mover()).attachToRecyclerView(list);
        col.addView(list, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        // ---- bottom bar
        LinearLayout bar = Ui.row(c);
        bar.setPadding(dp(16), dp(12), dp(16), dp(14));
        bar.setBackground(Ui.round(c, Glass.night(c) ? 0xF2141519 : 0xF2FBFBFA, Ui.col(c, R.color.line), 0));
        TextView add = Ui.button(c, "Add page", false);
        add.setCompoundDrawablePadding(dp(6));
        android.graphics.drawable.Drawable plus = androidx.core.content.ContextCompat.getDrawable(c, R.drawable.ic_add);
        if (plus != null) { plus = plus.mutate(); plus.setBounds(0, 0, dp(20), dp(20)); plus.setTint(ink()); add.setCompoundDrawables(plus, null, null, null); }
        add.setOnClickListener(v -> a.addPages());
        bar.addView(add, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(Ui.gap(c, 10));
        saveBtn = Ui.button(c, "Save PDF", true);
        saveBtn.setOnClickListener(v -> a.save(name()));
        bar.addView(saveBtn, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.25f));
        col.addView(bar);

        // keep the bar above the phone's navigation bar
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(bar, (v, ins) -> {
            int b = ins.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars() | androidx.core.view.WindowInsetsCompat.Type.ime()).bottom;
            v.setPadding(dp(16), dp(12), dp(16), dp(14) + b);
            return ins;
        });
        update();
    }

    View view() { return root; }

    String name() {
        String s = name.getText().toString().trim().replaceAll("[\\\\/:*?\"<>|]", " ").trim();
        return s.isEmpty() ? "Scan" : s;
    }

    /** call after pages were added, removed, turned or re-ordered */
    void update() {
        adapter.notifyDataSetChanged();
        int n = pages.size();
        sub.setText(n + (n == 1 ? " page" : " pages") + " · A4 PDF");
        saveBtn.setText(n == 0 ? "Save PDF" : "Save PDF · " + n + (n == 1 ? " page" : " pages"));
        saveBtn.setEnabled(n > 0);
        saveBtn.setAlpha(n > 0 ? 1f : .45f);
    }

    private int dp(float v) { return Ui.dp(c, v); }
    private int ink() { return Ui.col(c, R.color.ink); }

    // ------------------------------------------------------------------ grid

    private static final int PAGE = 0, ADD = 1;

    private final class Holder extends RecyclerView.ViewHolder {
        ImageView img; TextView num; View turn, del;
        Holder(View v) { super(v); }
    }

    private final class Adapter extends RecyclerView.Adapter<Holder> {
        @Override public int getItemCount() { return pages.size() + 1; }
        @Override public int getItemViewType(int p) { return p < pages.size() ? PAGE : ADD; }

        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
            return type == PAGE ? pageCard() : addCard();
        }

        @Override public void onBindViewHolder(@NonNull Holder h, int pos) {
            if (getItemViewType(pos) != PAGE) return;
            Page p = pages.get(pos);
            Bitmap b = p.shown();
            if (b != null) h.img.setImageBitmap(b); else h.img.setImageResource(R.drawable.ic_doc);
            h.num.setText(String.valueOf(pos + 1));
            h.itemView.setContentDescription("Page " + (pos + 1) + ". Tap to crop or turn. Hold to move.");
            h.img.setOnClickListener(v -> { int i = h.getBindingAdapterPosition(); if (i >= 0 && i < pages.size()) a.edit(i); });
            h.turn.setOnClickListener(v -> {
                int i = h.getBindingAdapterPosition(); if (i < 0 || i >= pages.size()) return;
                pages.get(i).rot = (pages.get(i).rot + 90) % 360; notifyItemChanged(i);
            });
            h.del.setOnClickListener(v -> { int i = h.getBindingAdapterPosition(); if (i >= 0 && i < pages.size()) a.delete(i); });
        }
    }

    private RecyclerView.LayoutParams cell() {
        RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(6), dp(6), dp(6), dp(6));
        return lp;
    }

    private Holder pageCard() {
        LinearLayout card = Ui.col(c);
        card.setBackground(Glass.panel(c, 18));
        card.setPadding(dp(8), dp(8), dp(8), dp(4));
        card.setLayoutParams(cell());

        FrameLayout sheet = new FrameLayout(c) {
            @Override protected void onMeasure(int w, int h) {   // A4 shape
                int width = MeasureSpec.getSize(w);
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(Math.round(width * 1.414f), MeasureSpec.EXACTLY));
            }
        };
        sheet.setBackground(Ui.round(c, Glass.night(c) ? 0xFF24262C : 0xFFE9E8E6, 0, 12));
        ImageView img = new ImageView(c);
        img.setScaleType(ImageView.ScaleType.FIT_CENTER);
        img.setPadding(dp(6), dp(6), dp(6), dp(6));
        img.setClickable(true);
        img.setBackground(Ui.press(c, 0x00000000, 0, 12));
        sheet.addView(img, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        TextView num = Ui.text(c, "1", 12.5f, 0xFFFFFFFF, true);
        num.setGravity(Gravity.CENTER);
        num.setMinWidth(dp(26));
        num.setPadding(dp(8), dp(3), dp(8), dp(4));
        num.setBackground(Ui.round(c, 0xE61F2127, 0, 13));
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START);
        np.setMargins(dp(8), dp(8), 0, 0);
        sheet.addView(num, np);
        card.addView(sheet);

        LinearLayout tools = Ui.row(c);
        tools.addView(Ui.icon(c, R.drawable.ic_drag, Ui.col(c, R.color.ink3), 18));
        tools.addView(new View(c), Ui.lp(0, 1, 1));
        View turn = toolButton(R.drawable.ic_rotate_r, "Turn page");
        View del = toolButton(R.drawable.ic_delete, "Delete page");
        tools.addView(turn);
        tools.addView(del);
        Ui.margins(tools, 4, 2, 0, 0);
        card.addView(tools);

        Holder h = new Holder(card);
        h.img = img; h.num = num; h.turn = turn; h.del = del;
        return h;
    }

    private View toolButton(int icon, String label) {
        ImageView b = Ui.icon(c, icon, Ui.col(c, R.color.ink2), 20);
        b.setPadding(dp(11), dp(11), dp(11), dp(11));
        b.setLayoutParams(Ui.lp(dp(42), dp(42)));
        b.setBackground(Ui.press(c, 0x00000000, 0, 21));
        b.setContentDescription(label);
        b.setClickable(true); b.setFocusable(true);
        return b;
    }

    private Holder addCard() {
        LinearLayout card = Ui.col(c);
        card.setGravity(Gravity.CENTER);
        card.setLayoutParams(cell());
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(18));
        g.setColor(Glass.night(c) ? 0x14FFFFFF : 0x66FFFFFF);
        g.setStroke(dp(1.5f), Glass.night(c) ? 0x40FFFFFF : 0x4D7D808B, dp(8), dp(6));
        card.setBackground(g);
        card.setMinimumHeight(dp(200));
        card.addView(Glass.mono(c, R.drawable.ic_add, Ui.col(c, R.color.accent), 48, 26));
        TextView t = Ui.text(c, "Add page", 15, ink(), true);
        t.setGravity(Gravity.CENTER);
        Ui.margins(t, 0, 12, 0, 2);
        card.addView(t);
        TextView s = Ui.text(c, "Scan more pages", 12.5f, Ui.col(c, R.color.ink3), false);
        s.setGravity(Gravity.CENTER);
        card.addView(s, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.setClickable(true); card.setFocusable(true);
        card.setContentDescription("Add page");
        card.setOnClickListener(v -> a.addPages());
        Holder h = new Holder(card);
        return h;
    }

    /** hold and drag a page to move it; the "Add page" card stays last */
    private final class Mover extends ItemTouchHelper.Callback {
        @Override public int getMovementFlags(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            if (vh.getItemViewType() != PAGE) return 0;
            return makeMovementFlags(ItemTouchHelper.UP | ItemTouchHelper.DOWN | ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT, 0);
        }
        @Override public boolean onMove(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder from, @NonNull RecyclerView.ViewHolder to) {
            int f = from.getBindingAdapterPosition(), t = to.getBindingAdapterPosition();
            if (f < 0 || t < 0 || f >= pages.size() || t >= pages.size()) return false;
            if (f < t) for (int i = f; i < t; i++) Collections.swap(pages, i, i + 1);
            else for (int i = f; i > t; i--) Collections.swap(pages, i, i - 1);
            adapter.notifyItemMoved(f, t);
            return true;
        }
        @Override public void onSwiped(@NonNull RecyclerView.ViewHolder vh, int dir) {}
        @Override public boolean isLongPressDragEnabled() { return true; }
        @Override public void onSelectedChanged(RecyclerView.ViewHolder vh, int state) {
            super.onSelectedChanged(vh, state);
            if (vh != null && state == ItemTouchHelper.ACTION_STATE_DRAG) { vh.itemView.setScaleX(1.04f); vh.itemView.setScaleY(1.04f); vh.itemView.setAlpha(.92f); }
        }
        @Override public void clearView(@NonNull RecyclerView rv, @NonNull RecyclerView.ViewHolder vh) {
            super.clearView(rv, vh);
            vh.itemView.setScaleX(1f); vh.itemView.setScaleY(1f); vh.itemView.setAlpha(1f);
            rv.post(Review.this::update);   // renumber
        }
    }

}
