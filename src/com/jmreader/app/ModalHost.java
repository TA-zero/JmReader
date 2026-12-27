package com.jmreader.app;

import android.content.Context;
import android.graphics.Canvas;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** 弹窗宿主：半透明遮罩 + 圆角卡片，对应设计稿的 modal。 */
public class ModalHost extends FrameLayout {
    private final FrameLayout dim;
    private final LinearLayout content;
    private boolean showing = false;

    public ModalHost(Context c) {
        super(c);
        setVisibility(GONE);
        dim = new FrameLayout(c);
        dim.setBackgroundColor(0x59000000);
        addView(dim, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        Ui.click(dim, new Runnable() {
            @Override
            public void run() {
                dismiss();
            }
        });

        content = Ui.col(c);
        content.setBackground(Ui.bg(Ctx.theme().card, 28, c));
        Ui.pad(content, 22, 26, 22, 18);

        MaxScroll scroll = new MaxScroll(c);
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.gravity = Gravity.CENTER;
        sp.leftMargin = Ui.dp(c, 24);
        sp.rightMargin = Ui.dp(c, 24);
        addView(scroll, sp);
        scroll.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
            }
        });
        scroll.setClickable(true);
    }

    public boolean isShowing() {
        return showing;
    }

    public LinearLayout open() {
        content.removeAllViews();
        showing = true;
        setVisibility(VISIBLE);
        return content;
    }

    public void dismiss() {
        showing = false;
        setVisibility(GONE);
        content.removeAllViews();
    }

    public TextView title(String s) {
        android.widget.TextView tv = Ui.tv(getContext(), s, 22, Ctx.theme().text, true);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tv.setLayoutParams(p);
        return tv;
    }

    public TextView subtitle(String s) {
        android.widget.TextView tv = Ui.tv(getContext(), s, 14, Ctx.theme().text2, false);
        tv.setLineSpacing(Ui.dp(getContext(), 2), 1f);
        return tv;
    }

    /** 让内容随卡片高度滚动，最高占屏幕 82%。 */
    private static class MaxScroll extends ScrollView {
        MaxScroll(Context c) {
            super(c);
            setVerticalScrollBarEnabled(false);
            setOverScrollMode(OVER_SCROLL_NEVER);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
            int h = MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST);
            super.onMeasure(widthSpec, h);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
        }
    }
}
