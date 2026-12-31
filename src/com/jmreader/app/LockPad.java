package com.jmreader.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** 应用锁数字键盘：按视图实际尺寸自绘 3×4 按键，彻底避免布局裁切导致只显示一列。 */
public class LockPad extends View {
    public interface Listener {
        void onKey(String key);
    }

    private static final String[][] KEYS = {
            {"1", "2", "3"},
            {"4", "5", "6"},
            {"7", "8", "9"},
            {"", "0", "\u232B"},
    };

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint digit = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float gap;
    private final Listener listener;
    private int downRow = -1;
    private int downCol = -1;

    public LockPad(Context c, Listener l) {
        super(c);
        listener = l;
        gap = Theme.dp(c, 6);
        digit.setColor(Ctx.theme().text);
        digit.setTextAlign(Paint.Align.CENTER);
        digit.setTypeface(Typeface.DEFAULT);
        setClickable(true);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = MeasureSpec.getSize(widthSpec);
        if (w <= 0) w = Theme.dpi(getContext(), 320);
        int h = Math.round(w * 1.02f);
        int maxH = Theme.dpi(getContext(), 340);
        int minH = Theme.dpi(getContext(), 200);
        if (h > maxH) h = maxH;
        int avail = MeasureSpec.getSize(heightSpec);
        if (avail > 0 && h > avail) h = avail;
        if (h < minH) h = minH;
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        Theme t = Ctx.theme();
        float cw = getWidth() / 3f;
        float ch = getHeight() / 4f;
        digit.setTextSize(Math.min(cw, ch) * 0.36f);
        for (int r = 0; r < 4; r++) {
            for (int col = 0; col < 3; col++) {
                String key = KEYS[r][col];
                if (key.length() == 0) continue;
                float cx = cw * col + cw / 2f;
                float cy = ch * r + ch / 2f;
                float rad = Math.min(cw, ch) / 2f - gap;
                if (rad < Math.min(cw, ch) / 4f) rad = Math.min(cw, ch) / 4f;
                boolean pressed = r == downRow && col == downCol;
                fill.setColor(pressed ? Theme.alpha(t.accent, 0.35f) : t.card);
                rect.set(cx - rad, cy - rad, cx + rad, cy + rad);
                c.drawRoundRect(rect, rad, rad, fill);
                c.drawText(key, cx, cy + digit.getTextSize() * 0.35f, digit);
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        int cw = Math.max(1, getWidth() / 3);
        int ch = Math.max(1, getHeight() / 4);
        int col = (int) (e.getX() / cw);
        int row = (int) (e.getY() / ch);
        if (col < 0) col = 0;
        if (col > 2) col = 2;
        if (row < 0) row = 0;
        if (row > 3) row = 3;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downRow = row;
                downCol = col;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (row != downRow || col != downCol) {
                    downRow = row;
                    downCol = col;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                int r = downRow;
                int c2 = downCol;
                downRow = -1;
                downCol = -1;
                invalidate();
                if (r >= 0 && c2 >= 0) {
                    String key = KEYS[r][c2];
                    if (key.length() > 0 && listener != null) listener.onKey(key);
                }
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                downRow = -1;
                downCol = -1;
                invalidate();
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }
}
