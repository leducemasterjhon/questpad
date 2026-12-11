package com.questpad.app;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** Grid that picks the number of columns from its own width (Quest panels can be resized). */
final class PadGrid extends ViewGroup {
    private final int gap = Ui.dp(16);
    private final int minCell = Ui.dp(190);
    private static final float ASPECT = 0.8f;
    private int cols = 2, cellW, cellH;

    PadGrid(Context c) {
        super(c);
        setClipChildren(false);
        setClipToPadding(false);
    }

    @Override protected void onMeasure(int ws, int hs) {
        int width = MeasureSpec.getSize(ws);
        int avail = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        cols = Math.max(2, (avail + gap) / (minCell + gap));
        cellW = Math.max(0, (avail - gap * (cols - 1)) / cols);
        cellH = Math.round(cellW * ASPECT);
        int cw = MeasureSpec.makeMeasureSpec(cellW, MeasureSpec.EXACTLY);
        int ch = MeasureSpec.makeMeasureSpec(cellH, MeasureSpec.EXACTLY);
        int n = getChildCount();
        for (int i = 0; i < n; i++) getChildAt(i).measure(cw, ch);
        int rows = (n + cols - 1) / cols;
        int h = getPaddingTop() + getPaddingBottom() + rows * cellH + Math.max(0, rows - 1) * gap;
        setMeasuredDimension(width, resolveSize(h, hs));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int n = getChildCount();
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i);
            int x = getPaddingLeft() + (i % cols) * (cellW + gap);
            int y = getPaddingTop() + (i / cols) * (cellH + gap);
            v.layout(x, y, x + cellW, y + cellH);
        }
    }
}
