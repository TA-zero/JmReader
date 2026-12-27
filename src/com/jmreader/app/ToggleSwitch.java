package com.jmreader.app;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** 设计稿中的开关控件。 */
public class ToggleSwitch extends View {
    public interface OnChange {
        void onChanged(boolean checked);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private boolean checked;
    private float anim = 0f;
    private OnChange listener;
    private boolean silent = false;

    public ToggleSwitch(Context c) {
        super(c);
        setClickable(true);
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                setChecked(!checked, true);
            }
        });
    }

    public void setOnChange(OnChange l) {
        listener = l;
    }

    public boolean isChecked() {
        return checked;
    }

    public void setChecked(boolean v) {
        setChecked(v, false);
    }

    private void setChecked(boolean v, boolean fromUser) {
        if (checked == v) return;
        checked = v;
        if (fromUser) {
            ValueAnimator a = ValueAnimator.ofFloat(anim, v ? 1f : 0f);
            a.setDuration(180);
            a.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    anim = (Float) animation.getAnimatedValue();
                    invalidate();
                }
            });
            a.start();
        } else {
            anim = v ? 1f : 0f;
            invalidate();
        }
        if (listener != null && !silent) listener.onChanged(checked);
    }

    /** 初始化状态时不触发回调。 */
    public void init(boolean v) {
        silent = true;
        checked = v;
        anim = v ? 1f : 0f;
        silent = false;
        invalidate();
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = Theme.dpi(getContext(), 52);
        int h = Theme.dpi(getContext(), 30);
        setMeasuredDimension(resolveSize(w, widthSpec), resolveSize(h, heightSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        Theme t = Ctx.theme();
        float w = getWidth();
        float h = getHeight();
        int trackColor = checked ? t.accent : (t.dark ? 0xFF343B48 : 0xFFCBD1DB);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(trackColor);
        rect.set(0, 0, w, h);
        c.drawRoundRect(rect, h / 2f, h / 2f, paint);

        float thumb = h - Theme.dpi(getContext(), 6);
        float left = Theme.dpi(getContext(), 3) + anim * (w - thumb - Theme.dpi(getContext(), 6));
        paint.setColor(0xFFFFFFFF);
        paint.setShadowLayer(Theme.dp(getContext(), 1.5f), 0, Theme.dp(getContext(), 0.5f), 0x33000000);
        c.drawCircle(left + thumb / 2f, h / 2f, thumb / 2f, paint);
        paint.clearShadowLayer();
    }
}
