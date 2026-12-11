package com.assamconverter.scanner;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Edit one page: crop, turn left or right, scan it again, or delete it. */
final class Editor {
    interface Actions {
        void cancel();
        /** turns: quarter turns clockwise (0–3) on top of what was shown; crop: fractions of the turned picture */
        void done(int turns, RectF crop);
        void retake();
        void delete();
    }

    private final Context c;
    private final FrameLayout root;
    private final CropView crop;
    private final TextView doneBtn;
    private Bitmap shown;
    private int turns = 0;

    Editor(Context c, Bitmap picture, String title, int topInset, Actions a) {
        this.c = c;
        shown = picture;
        crop = new CropView(c);
        crop.setBitmap(shown);
        root = new FrameLayout(c);
        root.setBackgroundColor(0xFF141210);
        root.setClickable(true);
        LinearLayout col = Ui.col(c);
        root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // top: close · title · done
        LinearLayout top = Ui.row(c);
        top.setPadding(dp(8), dp(8) + topInset, dp(12), dp(8));
        ImageView x = Ui.icon(c, R.drawable.ic_close, 0xFFFFFFFF, 24);
        x.setPadding(dp(12), dp(12), dp(12), dp(12));
        x.setLayoutParams(Ui.lp(dp(48), dp(48)));
        x.setBackground(Ui.press(c, 0x00000000, 0, 24));
        x.setContentDescription("Cancel");
        x.setClickable(true);
        x.setOnClickListener(v -> a.cancel());
        top.addView(x);
        TextView t = Ui.text(c, title, 16, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        top.addView(t, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        doneBtn = Ui.text(c, "Done", 15, 0xFFFFFFFF, true);
        doneBtn.setGravity(Gravity.CENTER);
        doneBtn.setPadding(dp(18), dp(10), dp(18), dp(10));
        doneBtn.setBackground(Ui.press(c, Ui.col(c, R.color.accent), 0, 20));
        doneBtn.setClickable(true);
        doneBtn.setOnClickListener(v -> a.done(turns, new RectF(crop.crop)));
        top.addView(doneBtn);
        col.addView(top);

        col.addView(crop, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView hint = Ui.text(c, "Drag the orange corners to crop", 13, 0xB3FFFFFF, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, 0, 0, dp(6));
        col.addView(hint);

        // tools
        LinearLayout bar = Ui.row(c);
        bar.setPadding(dp(6), dp(8), dp(6), dp(12));
        bar.setBackgroundColor(0xFF1E1B18);
        bar.addView(tool(R.drawable.ic_rotate_l, "Turn left", v -> turn(false)), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(tool(R.drawable.ic_rotate_r, "Turn right", v -> turn(true)), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(tool(R.drawable.ic_crop, "Full page", v -> crop.reset()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(tool(R.drawable.ic_camera, "Scan again", v -> a.retake()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(tool(R.drawable.ic_delete, "Delete", v -> a.delete()), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        col.addView(bar);
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(bar, (v, ins) -> {
            int b = ins.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom;
            v.setPadding(dp(6), dp(8), dp(6), dp(12) + b);
            return ins;
        });
    }

    View view() { return root; }
    CropView cropView() { return crop; }

    private void turn(boolean right) {
        Matrix m = new Matrix();
        m.postRotate(right ? 90 : -90);
        shown = Bitmap.createBitmap(shown, 0, 0, shown.getWidth(), shown.getHeight(), m, true);
        crop.turnFrame(right);
        crop.setBitmap(shown);
        turns = (turns + (right ? 1 : 3)) % 4;
    }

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
