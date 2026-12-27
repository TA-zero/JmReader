package com.jmreader.app;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayDeque;

/** 底部轻提示（对应设计稿的 toast 提示）。 */
public class ToastHost extends FrameLayout {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> queue = new ArrayDeque<String>();
    private TextView current;
    private boolean showing = false;

    public ToastHost(Context c) {
        super(c);
        setClickable(false);
    }

    public void toast(final String msg) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            handler.post(new Runnable() {
                @Override
                public void run() {
                    toast(msg);
                }
            });
            return;
        }
        if (queue.size() > 3) queue.poll();
        queue.add(msg);
        if (!showing) next();
    }

    private void next() {
        final String msg = queue.poll();
        if (msg == null) {
            showing = false;
            return;
        }
        showing = true;
        Theme t = Ctx.theme();
        final TextView v = new TextView(getContext());
        v.setText(msg);
        v.setTextSize(14);
        v.setTextColor(t.dark ? 0xFFF1F3F5 : 0xFFFFFFFF);
        v.setGravity(Gravity.CENTER);
        v.setMaxLines(3);
        v.setPadding(Ui.dp(getContext(), 18), Ui.dp(getContext(), 11),
                Ui.dp(getContext(), 18), Ui.dp(getContext(), 11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(t.dark ? 0xFF2B313D : 0xE6202429);
        bg.setCornerRadius(Ui.dp(getContext(), 14));
        v.setBackground(bg);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.bottomMargin = Ui.dp(getContext(), 100);
        v.setLayoutParams(p);
        v.setAlpha(0f);
        v.setTranslationY(Ui.dp(getContext(), 12));
        addView(v);
        current = v;
        v.animate().alpha(1f).translationY(0).setDuration(160).start();
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                v.animate().alpha(0f).translationY(Ui.dp(getContext(), 8)).setDuration(180)
                        .withEndAction(new Runnable() {
                            @Override
                            public void run() {
                                removeView(v);
                                current = null;
                                next();
                            }
                        }).start();
            }
        }, 1700);
    }

    public void clear() {
        queue.clear();
        handler.removeCallbacksAndMessages(null);
        removeAllViews();
        current = null;
        showing = false;
    }
}
