package com.jmreader.app;

import android.content.Context;
import android.widget.ScrollView;

/** 可监听滚动位置的 ScrollView。 */
public class ObsScrollView extends ScrollView {
    public interface OnScroll {
        void onScroll(int y, int maxY);
    }

    private OnScroll listener;

    public ObsScrollView(Context c) {
        super(c);
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
    }

    public void setOnScroll(OnScroll l) {
        listener = l;
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        if (listener != null) {
            int max = getChildCount() > 0 ? getChildAt(0).getHeight() - getHeight() : 0;
            listener.onScroll(t, Math.max(0, max));
        }
    }
}
