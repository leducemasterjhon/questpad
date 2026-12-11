package com.questpad.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewOutlineProvider;

/** A sound card: gradient, icon, name, length, "⋯" settings button and a progress bar. */
final class PadView extends View {
    interface Listener {
        void onPlay(Sound s);

        void onEdit(Sound s);
    }

    private Sound sound;
    private Listener listener;
    private int ca = Ui.ACCENT_A, cb = Ui.ACCENT_B;
    private boolean playing;
    private float progress;
    private boolean showEdit = true;
    private String meta = "";

    private final float radius = Ui.dp(22);
    private final Paint base = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint gloss = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint deco = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shade = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint btn = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint eq = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint emojiP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint nameP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint metaP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint starP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint warnP = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final RectF tmp = new RectF();
    private final Path clip = new Path();
    private StaticLayout nameLayout;

    private float pad, editR, editCx, editCy;
    private float downX = -1, downY = -1;
    private boolean hotEdit;

    PadView(Context c) {
        super(c);
        deco.setColor(0x14FFFFFF);
        track.setColor(0x40000000);
        bar.setColor(0xF2FFFFFF);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(Ui.dp(3));
        ring.setColor(0xFFFFFFFF);
        shade.setColor(0xC2100A20);
        dot.setColor(0xFFFFFFFF);
        eq.setColor(0xF2FFFFFF);
        emojiP.setColor(Ui.TEXT); // used by symbols that have no colour glyph
        nameP.setColor(Ui.TEXT);
        nameP.setTypeface(Ui.BOLD);
        nameP.setShadowLayer(Ui.dp(3), 0, Ui.dp(1), 0x66000000);
        metaP.setColor(0xE6FFFFFF);
        metaP.setTypeface(Ui.MEDIUM);
        metaP.setShadowLayer(Ui.dp(2), 0, Ui.dp(1), 0x55000000);
        starP.setColor(Ui.GOLD);
        starP.setTypeface(Ui.BOLD);
        starP.setShadowLayer(Ui.dp(2), 0, Ui.dp(1), 0x77000000);
        warnP.setColor(Ui.TEXT);
        warnP.setTypeface(Ui.BOLD);
        warnP.setTextAlign(Paint.Align.CENTER);
        warnP.setTextSize(Ui.sp(14));

        setClickable(true);
        setFocusable(true);
        setLongClickable(true);
        setOnClickListener(v -> {
            if (listener == null || sound == null) return;
            boolean edit = inEdit(downX, downY);
            downX = downY = -1;
            if (edit) {
                listener.onEdit(sound);
            } else {
                listener.onPlay(sound);
            }
        });
        setOnLongClickListener(v -> {
            if (listener == null || sound == null || !showEdit) return false;
            downX = downY = -1;
            listener.onEdit(sound);
            return true;
        });
        setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radius);
            }
        });
        setElevation(Ui.dp(6));
        setStateListAnimator(Ui.pressAnimator());
    }

    void setListener(Listener l) {
        listener = l;
    }

    /** Hides the "⋯" button (used for the preview card in the editor). */
    void setShowEdit(boolean show) {
        showEdit = show;
        setLongClickable(show);
        invalidate();
    }

    void bind(Sound s) {
        sound = s;
        int[] c = Ui.colors(s.color);
        ca = c[0];
        cb = c[1];
        setOutlineSpotShadowColor(ca);
        setOutlineAmbientShadowColor(ca);
        int len = s.playLengthMs();
        StringBuilder m = new StringBuilder();
        if (len > 0) m.append(len < 10000 ? Ui.timeFine(len) : Ui.time(len));
        if (s.loop) m.append(m.length() > 0 ? "  ·  " : "").append("🔁 повтор");
        meta = m.toString();
        setContentDescription(s.name);
        updateShaders();
        layoutText();
        invalidate();
    }

    void setPlaying(boolean p) {
        if (playing == p) return;
        playing = p;
        progress = 0;
        invalidate();
    }

    void setProgress(float p) {
        if (!playing) return;
        progress = p;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        rect.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
        pad = Ui.clamp(h * 0.1f, Ui.dp(12), Ui.dp(22));
        emojiP.setTextSize(Ui.clamp(h * 0.24f, Ui.dp(26), Ui.dp(60)));
        nameP.setTextSize(Ui.clamp(h * 0.12f, Ui.sp(15), Ui.sp(24)));
        metaP.setTextSize(Ui.clamp(h * 0.085f, Ui.sp(12), Ui.sp(16)));
        starP.setTextSize(Ui.clamp(h * 0.13f, Ui.dp(16), Ui.dp(26)));
        editR = Ui.clamp(h * 0.11f, Ui.dp(15), Ui.dp(22));
        editCx = w - pad - editR + Ui.dp(4);
        editCy = pad + editR - Ui.dp(4);
        updateShaders();
        layoutText();
    }

    private void updateShaders() {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        base.setShader(new LinearGradient(0, 0, w, h, ca, cb, Shader.TileMode.CLAMP));
        gloss.setShader(new LinearGradient(0, 0, 0, h * 0.65f, 0x38FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
    }

    private void layoutText() {
        int w = getWidth(), h = getHeight();
        if (sound == null || w == 0 || h == 0) {
            nameLayout = null;
            return;
        }
        int avail = (int) (w - 2 * pad);
        if (avail <= 0) {
            nameLayout = null;
            return;
        }
        float free = h - 2 * pad - emojiP.getFontSpacing() * 0.9f - metaP.getFontSpacing() - Ui.dp(6);
        int lines = free >= nameP.getFontSpacing() * 2 ? 2 : 1;
        String name = sound.name;
        nameLayout = StaticLayout.Builder.obtain(name, 0, name.length(), nameP, avail)
                .setMaxLines(lines)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setIncludePad(false)
                .build();
    }

    @Override protected void onDraw(Canvas c) {
        if (sound == null) return;
        float w = getWidth(), h = getHeight();

        c.drawRoundRect(rect, radius, radius, base);
        int save = c.save();
        c.clipPath(clip);
        c.drawCircle(w * 0.9f, h * 0.02f, h * 0.55f, deco);
        c.drawCircle(w * 0.05f, h * 1.02f, h * 0.38f, deco);
        c.drawRect(0, 0, w, h * 0.65f, gloss);
        if (isHovered() || isFocused()) c.drawColor(0x1FFFFFFF);
        if (playing) {
            float bh = Ui.dp(6);
            c.drawRect(0, h - bh, w, h, track);
            c.drawRect(0, h - bh, w * progress, h, bar);
        }
        c.restoreToCount(save);

        // icon
        Paint.FontMetrics fm = emojiP.getFontMetrics();
        float emojiBase = pad - fm.ascent * 0.92f;
        c.drawText(sound.emoji, pad, emojiBase, emojiP);

        // equalizer while playing
        if (playing) {
            float size = emojiP.getTextSize();
            float x = pad + emojiP.measureText(sound.emoji) + Ui.dp(10);
            float cy = emojiBase - size * 0.35f;
            float bw = Ui.dp(4), gap = Ui.dp(3), maxH = size * 0.62f;
            float t = (SystemClock.uptimeMillis() % 100000L) / 1000f;
            for (int i = 0; i < 4; i++) {
                float amp = 0.3f + 0.7f * Math.abs((float) Math.sin(t * (5.5f + i * 1.7f) + i * 1.3f));
                float bh = maxH * amp;
                tmp.set(x, cy - bh / 2, x + bw, cy + bh / 2);
                c.drawRoundRect(tmp, bw / 2, bw / 2, eq);
                x += bw + gap;
            }
        }

        // settings button
        if (showEdit) {
            btn.setColor(hotEdit ? 0x66000000 : 0x30000000);
            c.drawCircle(editCx, editCy, editR, btn);
            float r = Math.max(Ui.dp(1.5f), editR * 0.12f), g = editR * 0.38f;
            c.drawCircle(editCx - g, editCy, r, dot);
            c.drawCircle(editCx, editCy, r, dot);
            c.drawCircle(editCx + g, editCy, r, dot);
        }

        // favourite star
        if (sound.fav) {
            float sw = starP.measureText("★");
            float sx = showEdit ? editCx - editR - Ui.dp(6) - sw : w - pad - sw;
            float sy = editCy - (starP.ascent() + starP.descent()) / 2;
            c.drawText("★", sx, sy, starP);
        }

        // name and length
        float metaBase = h - pad - (playing ? Ui.dp(4) : 0);
        if (!meta.isEmpty()) c.drawText(meta, pad, metaBase, metaP);
        float nameBottom = meta.isEmpty() ? metaBase + metaP.descent() : metaBase + metaP.ascent() - Ui.dp(3);
        if (nameLayout != null) {
            c.save();
            c.translate(pad, nameBottom - nameLayout.getHeight());
            nameLayout.draw(c);
            c.restore();
        }

        if (sound.missing) {
            c.drawRoundRect(rect, radius, radius, shade);
            c.drawText("⚠ Файл не найден", w / 2, h / 2 - (warnP.ascent() + warnP.descent()) / 2, warnP);
        }

        if (playing) {
            float t = (SystemClock.uptimeMillis() % 1400L) / 1400f;
            ring.setAlpha((int) (110 + 120 * (0.5 + 0.5 * Math.sin(t * 2 * Math.PI))));
            drawRing(c, w, h);
            postInvalidateOnAnimation();
        } else if (isFocused()) {
            ring.setAlpha(200);
            drawRing(c, w, h);
        }
    }

    private void drawRing(Canvas c, float w, float h) {
        float inset = ring.getStrokeWidth() / 2;
        tmp.set(inset, inset, w - inset, h - inset);
        c.drawRoundRect(tmp, radius - inset, radius - inset, ring);
    }

    /** Remembers where a press started, to tell the "⋯" button from the rest of the card. */
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
            downY = e.getY();
        }
        return super.dispatchTouchEvent(e);
    }

    @Override public boolean onHoverEvent(MotionEvent e) {
        boolean hot = e.getActionMasked() != MotionEvent.ACTION_HOVER_EXIT && inEdit(e.getX(), e.getY());
        if (hot != hotEdit) {
            hotEdit = hot;
            invalidate();
        }
        return super.onHoverEvent(e);
    }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }

    private boolean inEdit(float x, float y) {
        if (!showEdit || x < 0 || y < 0) return false;
        float dx = x - editCx, dy = y - editCy, r = editR + Ui.dp(12);
        return dx * dx + dy * dy <= r * r;
    }
}
