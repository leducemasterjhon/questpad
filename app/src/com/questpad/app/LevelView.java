package com.questpad.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/** Microphone level meter for the recorder. */
final class LevelView extends View {
    private final float[] levels = new float[36];
    private int head;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();

    LevelView(Context c) {
        super(c);
    }

    void push(float level) {
        levels[head] = Math.max(0f, Math.min(1f, level));
        head = (head + 1) % levels.length;
        invalidate();
    }

    void clear() {
        java.util.Arrays.fill(levels, 0f);
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        p.setShader(new LinearGradient(0, 0, w, 0, Ui.ACCENT_A, Ui.ACCENT_B, Shader.TileMode.CLAMP));
    }

    @Override protected void onDraw(Canvas c) {
        int n = levels.length;
        float w = getWidth(), h = getHeight();
        float step = w / n, bw = step * 0.55f, cy = h / 2;
        for (int i = 0; i < n; i++) {
            float lv = levels[(head + i) % n];
            float bh = Math.max(Ui.dp(4), lv * h);
            float x = i * step + (step - bw) / 2;
            r.set(x, cy - bh / 2, x + bw, cy + bh / 2);
            c.drawRoundRect(r, bw / 2, bw / 2, p);
        }
    }
}
