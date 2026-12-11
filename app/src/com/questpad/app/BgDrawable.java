package com.questpad.app;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Dark night gradient with soft coloured glows. */
final class BgDrawable extends Drawable {
    private final Paint base = new Paint();
    private final Paint[] glows = {new Paint(Paint.ANTI_ALIAS_FLAG), new Paint(Paint.ANTI_ALIAS_FLAG),
            new Paint(Paint.ANTI_ALIAS_FLAG)};

    @Override protected void onBoundsChange(Rect b) {
        float w = Math.max(1, b.width()), h = Math.max(1, b.height()), m = Math.max(w, h);
        base.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[]{Ui.BG0, Ui.BG1, Ui.BG2}, null, Shader.TileMode.CLAMP));
        glows[0].setShader(new RadialGradient(b.left + w * 0.12f, b.top + h * 0.08f, m * 0.55f,
                0x507C4DFF, 0x007C4DFF, Shader.TileMode.CLAMP));
        glows[1].setShader(new RadialGradient(b.left + w * 0.95f, b.top + h * 0.98f, m * 0.5f,
                0x40FF4081, 0x00FF4081, Shader.TileMode.CLAMP));
        glows[2].setShader(new RadialGradient(b.left + w * 0.8f, b.top + h * 0.15f, m * 0.35f,
                0x2200B8D4, 0x0000B8D4, Shader.TileMode.CLAMP));
    }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        c.drawRect(b, base);
        for (Paint g : glows) c.drawRect(b, g);
    }

    @Override public void setAlpha(int alpha) {
        // fixed look
    }

    @Override public void setColorFilter(ColorFilter cf) {
        // fixed look
    }

    @Override public int getOpacity() {
        return PixelFormat.OPAQUE;
    }
}
