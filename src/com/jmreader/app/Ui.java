package com.jmreader.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 视图构建小工具。 */
public final class Ui {
    private Ui() {
    }

    public static int dp(Context c, float v) {
        return Theme.dpi(c, v);
    }

    public static TextView tv(Context c, String s, float size, int color, boolean bold) {
        TextView v = new TextView(c);
        v.setText(s);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        v.setIncludeFontPadding(true);
        return v;
    }

    public static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static GradientDrawable bg(int color, float radiusDp, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(c, radiusDp));
        return d;
    }

    public static GradientDrawable stroke(int fill, float radiusDp, float strokeDp, int strokeColor, Context c) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusDp));
        d.setStroke(dp(c, strokeDp), strokeColor);
        return d;
    }

    public static View spacer(Context c, float h) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, h)));
        return v;
    }

    public static void pad(View v, float l, float t, float r, float b) {
        Context c = v.getContext();
        v.setPadding(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
    }

    public static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    public static LinearLayout.LayoutParams lpW(int w, int h, float weight) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.weight = weight;
        return p;
    }

    public static void margin(View v, float l, float t, float r, float b) {
        Context c = v.getContext();
        ViewGroup.LayoutParams raw = v.getLayoutParams();
        if (raw instanceof ViewGroup.MarginLayoutParams) {
            ((ViewGroup.MarginLayoutParams) raw).setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b));
        }
    }

    public static View divider(Context c) {
        View v = new View(c);
        v.setBackgroundColor(Theme.alpha(Ctx.theme().text2, 0.16f));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(c, 0.6f)));
        v.setLayoutParams(p);
        return v;
    }

    public static TextView chevron(Context c) {
        TextView v = tv(c, "\u203A", 24, Ctx.theme().text2, false);
        v.setGravity(Gravity.CENTER);
        return v;
    }

    public static void click(View v, final Runnable r) {
        v.setClickable(true);
        v.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                r.run();
            }
        });
    }

    /** 按压缩放反馈，不影响点击与滚动。 */
    public static void press(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, android.view.MotionEvent e) {
                int action = e.getActionMasked();
                if (action == android.view.MotionEvent.ACTION_DOWN) {
                    view.animate().scaleX(0.96f).scaleY(0.96f).setDuration(90).start();
                } else if (action == android.view.MotionEvent.ACTION_UP
                        || action == android.view.MotionEvent.ACTION_CANCEL) {
                    view.animate().scaleX(1f).scaleY(1f).setDuration(110).start();
                }
                return false;
            }
        });
    }

    /** 生成带按下反馈的圆角按钮。 */
    public static TextView button(Context c, String label, float textSize, int textColor,
                                  int fill, float radius, float heightDp) {
        TextView b = tv(c, label, textSize, textColor, true);
        b.setGravity(Gravity.CENTER);
        b.setBackground(bg(fill, radius, c));
        b.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, heightDp)));
        return b;
    }

    public static int cardRadius(Context c) {
        return 18;
    }

    public static LinearLayout card(Context c) {
        LinearLayout card = col(c);
        card.setBackground(bg(Ctx.theme().card, 18, c));
        pad(card, 16, 18, 14, 18);
        return card;
    }

    public static void setVisible(View v, boolean visible) {
        v.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    public static int color(int c) {
        return Color.argb(255, Color.red(c), Color.green(c), Color.blue(c));
    }
}
