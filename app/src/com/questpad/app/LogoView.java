package com.questpad.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** App mark: gradient square with equalizer bars; the bars dance while something plays. */
final class LogoView extends View {
    private static final float[] BARS = {0.45f, 0.85f, 0.62f, 0.35f};
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bar = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private boolean active;

    LogoView(Context c) {
        super(c);
        bar.setColor(0xFFFFFFFF);
        setElevation(Ui.dp(4));
        setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), v.getWidth() * 0.3f);
            }
        });
        setOutlineSpotShadowColor(Ui.ACCENT_B);
    }

    void setActive(boolean a) {
        if (active == a) return;
        active = a;
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        bg.setShader(new LinearGradient(0, 0, w, h, Ui.ACCENT_A, Ui.ACCENT_B, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        r.set(0, 0, w, h);
        c.drawRoundRect(r, w * 0.3f, w * 0.3f, bg);
        float bw = w * 0.11f, gap = w * 0.07f;
        float total = BARS.length * bw + (BARS.length - 1) * gap;
        float x = (w - total) / 2, cy = h / 2;
        float t = (SystemClock.uptimeMillis() % 100000L) / 1000f;
        for (int i = 0; i < BARS.length; i++) {
            float k = active ? 0.3f + 0.7f * Math.abs((float) Math.sin(t * (4.5f + i * 1.3f) + i)) : BARS[i];
            float bh = h * 0.62f * k;
            r.set(x, cy - bh / 2, x + bw, cy + bh / 2);
            c.drawRoundRect(r, bw / 2, bw / 2, bar);
            x += bw + gap;
        }
        if (active) postInvalidateOnAnimation();
    }
}
