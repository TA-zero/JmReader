package com.jmreader.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** 进度条：支持确定进度与不确定动画。 */
public class ProgressView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private float progress = 0f;
    private boolean indeterminate = false;
    private float phase = -0.2f;

    private final Runnable animator = new Runnable() {
        @Override
        public void run() {
            if (!indeterminate) return;
            phase += 0.018f;
            if (phase > 1.2f) phase = -0.25f;
            invalidate();
            postOnAnimation(this);
        }
    };

    public ProgressView(Context c) {
        super(c);
    }

    public void setProgress(float p) {
        if (p < 0) p = 0;
        if (p > 1) p = 1;
        progress = p;
        invalidate();
    }

    public void setIndeterminate(boolean value) {
        if (indeterminate == value) return;
        indeterminate = value;
        if (value) {
            phase = -0.2f;
            postOnAnimation(animator);
        } else {
            removeCallbacks(animator);
            invalidate();
        }
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = resolveSize(Theme.dpi(getContext(), 200), widthSpec);
        int h = resolveSize(Theme.dpi(getContext(), 10), heightSpec);
        setMeasuredDimension(w, h);
    }

    @Override
    protected void onDraw(Canvas c) {
        Theme t = Ctx.theme();
        float h = getHeight();
        float r = h / 2f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(t.track);
        rect.set(0, 0, getWidth(), h);
        c.drawRoundRect(rect, r, r, paint);
        paint.setColor(t.accent);
        if (indeterminate) {
            float seg = getWidth() * 0.3f;
            float left = phase * getWidth();
            float right = left + seg;
            if (right > 0 && left < getWidth()) {
                rect.set(Math.max(0, left), 0, Math.min(getWidth(), right), h);
                c.drawRoundRect(rect, r, r, paint);
            }
        } else if (progress > 0) {
            rect.set(0, 0, getWidth() * progress, h);
            c.drawRoundRect(rect, r, r, paint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        indeterminate = false;
        removeCallbacks(animator);
        super.onDetachedFromWindow();
    }
}
