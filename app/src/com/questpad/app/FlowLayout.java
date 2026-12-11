package com.questpad.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Puts children in rows and wraps to the next row when there is no room. */
@android.annotation.SuppressLint("ViewConstructor") // built in code only
final class FlowLayout extends ViewGroup {
    private final int hGap, vGap;

    FlowLayout(Context c, int hGap, int vGap) {
        super(c);
        this.hGap = hGap;
        this.vGap = vGap;
    }

    @Override protected void onMeasure(int ws, int hs) {
        int max = MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED ? Integer.MAX_VALUE : MeasureSpec.getSize(ws);
        int inner = max == Integer.MAX_VALUE ? Integer.MAX_VALUE : max - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, rowH = 0, widest = 0;
        int n = getChildCount();
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            LayoutParams p = v.getLayoutParams();
            v.measure(childSpec(p.width), childSpec(p.height));
            int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
            if (x > 0 && x + cw > inner) {
                x = 0;
                y += rowH + vGap;
                rowH = 0;
            }
            x += cw + hGap;
            rowH = Math.max(rowH, ch);
            widest = Math.max(widest, x - hGap);
        }
        int w = max == Integer.MAX_VALUE ? widest + getPaddingLeft() + getPaddingRight() : max;
        setMeasuredDimension(w, resolveSize(y + rowH + getPaddingTop() + getPaddingBottom(), hs));
    }

    private static int childSpec(int size) {
        return size >= 0 ? MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)
                : MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int inner = r - l - getPaddingLeft() - getPaddingRight();
        int x = 0, y = 0, rowH = 0;
        int n = getChildCount();
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i);
            if (v.getVisibility() == GONE) continue;
            int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight();
            if (x > 0 && x + cw > inner) {
                x = 0;
                y += rowH + vGap;
                rowH = 0;
            }
            int left = getPaddingLeft() + x, top = getPaddingTop() + y;
            v.layout(left, top, left + cw, top + ch);
            x += cw + hGap;
            rowH = Math.max(rowH, ch);
        }
    }

    @Override protected LayoutParams generateDefaultLayoutParams() {
        return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
    }
}
