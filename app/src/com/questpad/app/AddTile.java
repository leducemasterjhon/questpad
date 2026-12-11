package com.questpad.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;

/** Dashed "+ add sound" card at the end of the grid. */
final class AddTile extends android.view.View {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint plus = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint label = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float radius = Ui.dp(22);

    AddTile(Context c) {
        super(c);
        fill.setColor(0x0DFFFFFF);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(Ui.dp(2));
        dash.setColor(0x59FFFFFF);
        dash.setPathEffect(new DashPathEffect(new float[]{Ui.dp(10), Ui.dp(8)}, 0));
        plus.setColor(0xE6FFFFFF);
        plus.setStrokeWidth(Ui.dp(4));
        plus.setStrokeCap(Paint.Cap.ROUND);
        label.setColor(Ui.TEXT2);
        label.setTypeface(Ui.MEDIUM);
        label.setTextAlign(Paint.Align.CENTER);
        label.setTextSize(Ui.sp(16));
        setClickable(true);
        setFocusable(true);
        setContentDescription("Добавить звук");
        setStateListAnimator(Ui.pressAnimator());
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), in = Ui.dp(1);
        rect.set(in, in, w - in, h - in);
        fill.setColor(isHovered() || isPressed() || isFocused() ? 0x1FFFFFFF : 0x0DFFFFFF);
        c.drawRoundRect(rect, radius, radius, fill);
        c.drawRoundRect(rect, radius, radius, dash);
        float cx = w / 2, cy = h * 0.42f, arm = Math.min(w, h) * 0.11f;
        c.drawLine(cx - arm, cy, cx + arm, cy, plus);
        c.drawLine(cx, cy - arm, cx, cy + arm, plus);
        c.drawText("Добавить звук", cx, cy + arm + Ui.dp(28), label);
    }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        invalidate();
    }
}
