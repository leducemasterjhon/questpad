package com.questpad.app;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

/** A styled dialog: title, scrollable body and a row of action buttons. */
final class Sheet {
    final Dialog dialog;
    final LinearLayout body;
    final LinearLayout actions;
    private final Activity activity;
    private final java.util.List<Runnable> onDismiss = new java.util.ArrayList<>();

    Sheet(Activity a, String title) {
        activity = a;
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = Ui.col(a);
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{Ui.SHEET_A, Ui.SHEET_B});
        bg.setCornerRadius(Ui.dp(28));
        bg.setStroke(Math.max(1, Ui.dp(1)), 0x33FFFFFF);
        root.setBackground(bg);
        root.setPadding(Ui.dp(26), Ui.dp(22), Ui.dp(26), Ui.dp(20));
        // the sheet itself takes the first focus, so a text field does not grab it on open
        root.setFocusableInTouchMode(true);

        TextView t = Ui.text(a, title, 24, Ui.TEXT, 2);
        root.addView(t);

        int h = screenHeight(a);
        MaxHeightScroll scroll = new MaxHeightScroll(a, Math.min((int) (h * 0.7f), h - Ui.dp(230)));
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(Ui.dp(20));
        body = Ui.col(a);
        body.setPadding(0, Ui.dp(4), Ui.dp(4), Ui.dp(8));
        scroll.addView(body);
        root.addView(scroll, Ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 0, 12, 0, 0));

        actions = Ui.row(a);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        root.addView(actions, Ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 0, 16, 0, 0));

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setDimAmount(0.65f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        dialog.setOnDismissListener(d -> {
            for (Runnable r : new java.util.ArrayList<>(onDismiss)) r.run();
        });
        if (a instanceof MainActivity) ((MainActivity) a).track(this);
    }

    /** Runs when the sheet closes, however it was closed. */
    void onDismiss(Runnable r) {
        onDismiss.add(r);
    }

    boolean isShowing() {
        return dialog.isShowing();
    }

    void show() {
        if (activity.isFinishing() || activity.isDestroyed()) return;
        dialog.show();
        Window w = dialog.getWindow();
        if (w != null) {
            int width = Math.min(Ui.dp(640), (int) (screenWidth(activity) * 0.94f));
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    void dismiss() {
        if (dialog.isShowing()) {
            try {
                dialog.dismiss();
            } catch (IllegalArgumentException ignored) {
                // window already gone with the activity
            }
        }
    }

    TextView action(String label, int a, int b, Runnable r) {
        TextView t = Ui.button(activity, label, a, b);
        t.setOnClickListener(v -> r.run());
        actions.addView(t, Ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 10, 0, 0, 0));
        return t;
    }

    TextView ghostAction(String label, Runnable r) {
        TextView t = Ui.ghost(activity, label);
        t.setOnClickListener(v -> r.run());
        actions.addView(t, Ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 10, 0, 0, 0));
        return t;
    }

    TextView section(String title) {
        TextView t = Ui.text(activity, title.toUpperCase(java.util.Locale.ROOT), 13, Ui.TEXT3, 1);
        t.setLetterSpacing(0.08f);
        body.addView(t, Ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 2, 20, 0, 8));
        return t;
    }

    TextView para(CharSequence text) {
        TextView t = Ui.text(activity, text, 16, Ui.TEXT2, 0);
        t.setLineSpacing(Ui.dp(3), 1f);
        body.addView(t, Ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 0, 6, 0, 0));
        return t;
    }

    /** A row with title, hint and a switch; the whole row is clickable. */
    Switch switchRow(String title, String hint, boolean on, Ui.BoolCallback cb) {
        LinearLayout row = Ui.row(activity);
        row.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        row.setBackground(Ui.ripple(Ui.solid(Ui.SURFACE, 18, Ui.STROKE)));
        LinearLayout texts = Ui.col(activity);
        texts.addView(Ui.text(activity, title, 17, Ui.TEXT, 3));
        if (hint != null) {
            TextView h = Ui.text(activity, hint, 14, Ui.TEXT3, 0);
            texts.addView(h, Ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT), 0, 3, 0, 0));
        }
        row.addView(texts, Ui.weight(1));
        Switch s = Ui.toggle(activity, on);
        s.setOnCheckedChangeListener((b, checked) -> cb.on(checked));
        row.addView(s, Ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 12, 0, 0, 0));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> s.toggle());
        body.addView(row, Ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, 10));
        return s;
    }

    static int screenWidth(Activity a) {
        View d = a.getWindow().getDecorView();
        return d.getWidth() > 0 ? d.getWidth() : a.getResources().getDisplayMetrics().widthPixels;
    }

    static int screenHeight(Activity a) {
        View d = a.getWindow().getDecorView();
        return d.getHeight() > 0 ? d.getHeight() : a.getResources().getDisplayMetrics().heightPixels;
    }

    /** ScrollView that stops growing at a maximum height. */
    @android.annotation.SuppressLint("ViewConstructor") // built in code only
    static final class MaxHeightScroll extends ScrollView {
        private final int maxHeight;

        MaxHeightScroll(Context c, int maxHeight) {
            super(c);
            this.maxHeight = Math.max(Ui.dp(200), maxHeight);
        }

        @Override protected void onMeasure(int ws, int hs) {
            int mode = MeasureSpec.getMode(hs);
            int size = mode == MeasureSpec.UNSPECIFIED ? maxHeight : Math.min(maxHeight, MeasureSpec.getSize(hs));
            super.onMeasure(ws, MeasureSpec.makeMeasureSpec(size, MeasureSpec.AT_MOST));
        }
    }
}
