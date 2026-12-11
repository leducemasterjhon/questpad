package com.questpad.app;

import android.animation.Animator;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.StateListAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

/** Shared look of the app: colours, fonts and small widget factories. */
final class Ui {
    private Ui() {}

    private static float density = 1f;
    private static DisplayMetrics metrics;

    static void init(Context c) {
        metrics = c.getResources().getDisplayMetrics();
        density = metrics.density;
    }

    static int dp(float v) {
        return Math.round(v * density);
    }

    static float sp(float v) {
        return metrics == null ? v * density : TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, metrics);
    }

    static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : v > hi ? hi : v;
    }

    // ---- palette ---------------------------------------------------------------------------
    static final int BG0 = 0xFF0E0920, BG1 = 0xFF1A1036, BG2 = 0xFF0A1830;
    static final int SURFACE = 0x14FFFFFF, SURFACE_HI = 0x24FFFFFF, STROKE = 0x26FFFFFF;
    static final int TEXT = 0xFFFFFFFF, TEXT2 = 0xFFC3B9E6, TEXT3 = 0xFF8B82AE;
    static final int ACCENT_A = 0xFF7C4DFF, ACCENT_B = 0xFFFF4081;
    static final int GREEN_A = 0xFF00C853, GREEN_B = 0xFF00B8D4;
    static final int RED_A = 0xFFFF1744, RED_B = 0xFFFF6D00;
    static final int GOLD = 0xFFFFD54F;
    static final int SHEET_A = 0xFF241846, SHEET_B = 0xFF130C28;

    /** Gradients for the sound pads. */
    static final int[][] PALETTE = {
            {0xFF7C4DFF, 0xFFE040FB}, {0xFFFF4081, 0xFFFF9100}, {0xFF00B0FF, 0xFF2962FF},
            {0xFF00E676, 0xFF00B8D4}, {0xFFFFC400, 0xFFFF6D00}, {0xFFF50057, 0xFF651FFF},
            {0xFF64DD17, 0xFF00897B}, {0xFFFF6E40, 0xFFD50000}, {0xFF18FFFF, 0xFF7C4DFF},
            {0xFF536DFE, 0xFF311B92}, {0xFFFF80AB, 0xFFAA00FF}, {0xFF1DE9B6, 0xFF2962FF}};

    static int[] colors(int index) {
        return PALETTE[Math.floorMod(index, PALETTE.length)];
    }

    static final String[] EMOJI = {
            "🔊", "🎵", "🎶", "😂", "🤣", "😱", "😎", "🔥", "💥", "👏", "🎉", "🥁",
            "🎺", "🎸", "📢", "🚨", "💀", "👻", "🤖", "👽", "🐶", "🐱", "🐸", "🦆",
            "🐔", "💩", "❤️", "💔", "✨", "⚡", "🎮", "🏆", "🍕", "💸", "🙈", "🗣️",
            "🎤", "🎙️", "🔔", "⏰", "🚀", "👋", "🤡", "😈", "🥳", "😴", "🤯", "👀"};

    static final String[] DEFAULT_EMOJI = {"🔊", "🎵", "💥", "🔥", "😂", "👏", "🎉", "🥁", "⚡", "🎶"};

    // ---- fonts -----------------------------------------------------------------------------
    static final Typeface REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);
    static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    static final Typeface BOLD = Typeface.create("sans-serif", Typeface.BOLD);
    static final Typeface BLACK = Typeface.create("sans-serif-black", Typeface.NORMAL);

    // ---- drawables -------------------------------------------------------------------------
    static GradientDrawable grad(int a, int b, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{a, b});
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    static GradientDrawable solid(int color, float radiusDp, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radiusDp));
        if (strokeColor != 0) g.setStroke(Math.max(1, dp(1)), strokeColor);
        return g;
    }

    static Drawable ripple(Drawable content) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), content, null);
    }

    /** Ripple for a view without a background of its own. */
    static Drawable rippleOnly(float radiusDp) {
        return new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), null, solid(0xFFFFFFFF, radiusDp, 0));
    }

    /** Small scale feedback for press (trigger) and hover (controller ray). */
    static StateListAnimator pressAnimator() {
        StateListAnimator s = new StateListAnimator();
        s.addState(new int[]{android.R.attr.state_pressed}, scale(0.95f, 90));
        s.addState(new int[]{android.R.attr.state_hovered}, scale(1.035f, 140));
        s.addState(new int[0], scale(1f, 160));
        return s;
    }

    private static Animator scale(float to, long ms) {
        ObjectAnimator a = ObjectAnimator.ofPropertyValuesHolder((Object) null,
                PropertyValuesHolder.ofFloat(View.SCALE_X, to),
                PropertyValuesHolder.ofFloat(View.SCALE_Y, to));
        a.setDuration(ms);
        a.setInterpolator(new DecelerateInterpolator());
        return a;
    }

    // ---- widgets ---------------------------------------------------------------------------
    /** weight: 0 regular, 1 bold, 2 black, 3 medium. */
    static TextView text(Context c, CharSequence s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(weight == 2 ? BLACK : weight == 1 ? BOLD : weight == 3 ? MEDIUM : REGULAR);
        return t;
    }

    static TextView button(Context c, String label, int a, int b) {
        TextView t = text(c, label, 16, TEXT, 1);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setPadding(dp(18), dp(10), dp(18), dp(10));
        t.setMinHeight(dp(46));
        t.setBackground(ripple(grad(a, b, 23)));
        t.setClickable(true);
        t.setFocusable(true);
        t.setElevation(dp(3));
        t.setOutlineSpotShadowColor(a);
        t.setOutlineAmbientShadowColor(a);
        t.setStateListAnimator(pressAnimator());
        return t;
    }

    static TextView ghost(Context c, String label) {
        TextView t = button(c, label, 0, 0);
        t.setBackground(ripple(solid(SURFACE_HI, 23, STROKE)));
        t.setElevation(0);
        return t;
    }

    static TextView circle(Context c, String glyph) {
        TextView t = text(c, glyph, 20, TEXT, 1);
        t.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(SURFACE_HI);
        g.setStroke(Math.max(1, dp(1)), STROKE);
        t.setBackground(ripple(g));
        t.setClickable(true);
        t.setFocusable(true);
        t.setStateListAnimator(pressAnimator());
        return t;
    }

    static TextView chip(Context c, String label) {
        TextView t = text(c, label, 15, TEXT, 1);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(dp(16), 0, dp(16), 0);
        t.setClickable(true);
        t.setFocusable(true);
        t.setStateListAnimator(pressAnimator());
        return t;
    }

    static void styleChip(TextView t, boolean on, int a, int b) {
        t.setBackground(ripple(on ? grad(a, b, 22) : solid(SURFACE, 22, STROKE)));
        t.setTextColor(on ? TEXT : TEXT2);
    }

    static EditText input(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setHintTextColor(TEXT3);
        e.setTextColor(TEXT);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        e.setSingleLine(true);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setBackground(solid(0x1FFFFFFF, 16, STROKE));
        e.setPadding(dp(16), 0, dp(16), 0);
        return e;
    }

    static SeekBar slider(Context c, int max, int value) {
        SeekBar s = new SeekBar(c);
        s.setMax(max);
        s.setProgress(Math.max(0, Math.min(max, value)));
        s.setProgressTintList(ColorStateList.valueOf(ACCENT_B));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(0x66FFFFFF));
        s.setThumbTintList(ColorStateList.valueOf(TEXT));
        s.setMinimumHeight(dp(40));
        return s;
    }

    interface IntCallback {
        void on(int value);
    }

    interface BoolCallback {
        void on(boolean value);
    }

    interface StrCallback {
        void on(String value);
    }

    static TextWatcher watcher(StrCallback cb) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override public void afterTextChanged(Editable e) {
                cb.on(e.toString());
            }
        };
    }

    static void onChange(SeekBar s, IntCallback cb) {
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int p, boolean fromUser) {
                cb.on(p);
            }

            @Override public void onStartTrackingTouch(SeekBar b) {}

            @Override public void onStopTrackingTouch(SeekBar b) {}
        });
    }

    static Switch toggle(Context c, boolean on) {
        Switch s = new Switch(c);
        s.setChecked(on);
        int[][] states = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new ColorStateList(states, new int[]{TEXT, 0xFFBDB5D9}));
        s.setTrackTintList(new ColorStateList(states, new int[]{ACCENT_B, 0x66FFFFFF}));
        return s;
    }

    // ---- layout helpers --------------------------------------------------------------------
    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    static <T extends ViewGroup.MarginLayoutParams> T margins(T p, int l, int t, int r, int b) {
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    // ---- formatting ------------------------------------------------------------------------
    static String time(int ms) {
        int s = Math.max(0, ms) / 1000;
        return (s / 60) + ":" + two(s % 60);
    }

    static String timeFine(int ms) {
        ms = Math.max(0, ms);
        int s = ms / 1000;
        return (s / 60) + ":" + two(s % 60) + "." + ((ms % 1000) / 100);
    }

    private static String two(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    static String plural(int n, String one, String few, String many) {
        int n10 = n % 10, n100 = n % 100;
        if (n10 == 1 && n100 != 11) return one;
        if (n10 >= 2 && n10 <= 4 && (n100 < 12 || n100 > 14)) return few;
        return many;
    }
}
