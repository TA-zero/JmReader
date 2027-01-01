package com.jmreader.app;

import android.content.Context;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.OverScroller;
import android.widget.ScrollView;

/**
 * 支持「整幅漫画」缩放的纵向阅读容器。
 *
 * 参考主流漫画阅读器（EhViewer 等）的思路：
 * 1. 缩放只作用于承载全部页面的那一层，而不是逐页各缩放一次；
 * 2. 纵向不自己算位移，而是把内容层高度撑成「原始高度 × 倍率」，交给 ScrollView
 *    原生滚动，所以放大后纵向拖动是原生跟手 + 有惯性的，并且能一直滑到整本最后；
 * 3. 横向用 translationX 平移，起手超过滑动阈值后锁定轴向（只横或只竖），
 *    抬手按甩动速度继续惯性滑动，手感与纵向保持一致；
 * 4. 缩放以两指中心（或双击点）为锚点，缩回 1 倍时滚动位置连续。
 */
public class ObsScrollView extends ScrollView {
    public interface OnScroll {
        void onScroll(int y, int maxY);
    }

    /** 放大方式：0 = 双指滑动放大，1 = 双击放大。 */
    private static final int MODE_PINCH = 0;
    private static final int MODE_DOUBLE_TAP = 1;

    private static final float MIN_SCALE = 1f;
    /** 上限参考主流阅读器（EhViewer 约 4 倍），再高只会掉帧且画面已糊。 */
    private static final float MAX_SCALE = 5f;
    private static final float DOUBLE_TAP_SCALE = 2.2f;
    private static final float ZOOM_EPS = 0.0005f;

    private OnScroll listener;
    private final ScaleGestureDetector pinch;
    private final GestureDetector taps;
    private final OverScroller panScroller;
    private final int minFling;

    private ZoomLayer layer;
    private View content;

    private float scale = MIN_SCALE;
    private float panX = 0f;
    private int mode = MODE_PINCH;
    private float lastX = 0f;
    private float lastY = 0f;
    private boolean flinging = false;
    private VelocityTracker velocity;
    /** 本次手势进入过捏合后，剩余事件全部自己处理，避免和 ScrollView 内部拖拽状态打架。 */
    private boolean selfDrag = false;

    private final Runnable flingStep = new Runnable() {
        @Override
        public void run() {
            if (!flinging) return;
            if (panScroller.computeScrollOffset()) {
                panX = panScroller.getCurrX();
                clampPanX();
                applyPanX();
                postOnAnimation(this);
            } else {
                flinging = false;
            }
        }
    };

    public ObsScrollView(Context c) {
        super(c);
        setFillViewport(true);
        setVerticalScrollBarEnabled(false);
        setHorizontalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        ViewConfiguration vc = ViewConfiguration.get(c);
        minFling = vc.getScaledMinimumFlingVelocity();
        panScroller = new OverScroller(c);
        pinch = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                zoomTo(scale * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        pinch.setQuickScaleEnabled(false);
        taps = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                if (scale > MIN_SCALE + ZOOM_EPS) {
                    zoomTo(MIN_SCALE, e.getX(), e.getY());
                } else {
                    zoomTo(DOUBLE_TAP_SCALE, e.getX(), e.getY());
                }
                return true;
            }
        });
    }

    public void setOnScroll(OnScroll l) {
        listener = l;
    }

    /** 当前缩放倍率，供上层把内容坐标换算成屏幕距离。 */
    public float zoomScale() {
        return scale;
    }

    public boolean isZoomed() {
        return scale > MIN_SCALE + ZOOM_EPS;
    }

    /** 复位缩放（只有真的改了阅读设置/屏幕方向时才调用）。 */
    public void resetZoom() {
        stopPanFling();
        if (scale == MIN_SCALE && panX == 0f) return;
        scale = MIN_SCALE;
        panX = 0f;
        applyScale(false);
        if (layer != null) layer.requestLayout();
    }

    // ---------------- 结构：ScrollView -> ZoomLayer(撑高度) -> 内容 ----------------

    @Override
    public void addView(View child, int index, ViewGroup.LayoutParams params) {
        if (layer == null && !(child instanceof ZoomLayer)) {
            layer = new ZoomLayer(getContext());
            content = child;
            layer.addView(child, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            super.addView(layer, index, new LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        super.addView(child, index, params);
    }

    /**
     * 高度 = 内容原始高度 × 倍率，ScrollView 的滚动范围随之变大，
     * 纵向滚动完全交给它自己处理（含惯性）。
     */
    private class ZoomLayer extends FrameLayout {
        int contentHeight;
        private int contentWidth;

        ZoomLayer(Context c) {
            super(c);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            View child = getChildCount() > 0 ? getChildAt(0) : null;
            if (child != null) {
                boolean need = contentHeight <= 0 || contentWidth != width
                        || child.isLayoutRequested() || child.getMeasuredWidth() != width;
                if (need) {
                    child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    contentHeight = child.getMeasuredHeight();
                    contentWidth = width;
                }
            }
            int min = MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY
                    ? MeasureSpec.getSize(heightSpec) : 0;
            setMeasuredDimension(width, Math.max(Math.round(contentHeight * scale), min));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            View child = getChildCount() > 0 ? getChildAt(0) : null;
            if (child == null) return;
            int w = contentWidth > 0 ? contentWidth : (r - l);
            child.layout(0, 0, w, contentHeight);
        }
    }

    // ---------------- 缩放与平移 ----------------

    private void applyScale(boolean moveX) {
        if (content == null) return;
        content.setPivotX(0f);
        content.setPivotY(0f);
        content.setScaleX(scale);
        content.setScaleY(scale);
        if (moveX) content.setTranslationX(panX);
    }

    private void applyPanX() {
        if (content != null) content.setTranslationX(panX);
    }

    private int contentWidth() {
        if (content != null) {
            int w = content.getWidth();
            if (w > 0) return w;
        }
        return getWidth();
    }

    private int contentHeight() {
        if (layer != null && layer.contentHeight > 0) return layer.contentHeight;
        if (content != null && content.getHeight() > 0) return content.getHeight();
        return 0;
    }

    private int maxScroll() {
        if (layer == null) return 0;
        return Math.max(0, layer.getHeight() - getHeight());
    }

    /** 横向平移限制：只在画面比屏幕宽时允许拖动，且不允许拖出画面边界。 */
    private void clampPanX() {
        float vw = getWidth();
        float cw = contentWidth() * scale;
        if (cw <= vw + 0.5f) {
            panX = 0f;
            return;
        }
        float min = vw - cw;
        if (panX > 0f) panX = 0f;
        else if (panX < min) panX = min;
    }

    private void stopPanFling() {
        if (!flinging) return;
        flinging = false;
        panScroller.abortAnimation();
        removeCallbacks(flingStep);
    }

    /** 抬手时按甩动速度继续横向滑动，纵向的惯性由 ScrollView 自己负责，两者可以同时进行。 */
    private void startPanFling() {
        if (!isZoomed() || velocity == null) return;
        velocity.computeCurrentVelocity(1000);
        float vx = velocity.getXVelocity();
        if (Math.abs(vx) < minFling) return;
        int min = Math.round(getWidth() - contentWidth() * scale);
        if (min >= 0) return;
        panScroller.fling(Math.round(panX), 0, Math.round(vx), 0, min, 0, 0, 0);
        flinging = true;
        postOnAnimation(flingStep);
    }

    /** 以视口内 (fx, fy) 为锚点缩放到 target，纵向位置用 scrollY 承接。 */
    private void zoomTo(float target, float fx, float fy) {
        if (content == null || layer == null) return;
        float next = target;
        if (next < MIN_SCALE) next = MIN_SCALE;
        if (next > MAX_SCALE) next = MAX_SCALE;
        if (Math.abs(next - scale) < ZOOM_EPS) return;
        stopPanFling();

        int oldScroll = getScrollY();
        // 锚点在「原始内容坐标」里的位置，缩放前后保持不变
        float contentX = (fx - panX) / scale;
        float contentY = (fy + oldScroll) / scale;

        scale = next;
        if (scale <= MIN_SCALE + ZOOM_EPS) {
            scale = MIN_SCALE;
            panX = 0f;
        } else {
            panX = fx - contentX * scale;
            clampPanX();
        }
        applyScale(true);
        layer.requestLayout();

        int y = Math.round(contentY * scale - fy);
        int max = Math.max(0, Math.round(contentHeight() * scale) - getHeight());
        if (y < 0) y = 0;
        if (y > max) y = max;
        if (getScrollY() != y) scrollTo(0, y);
    }

    // ---------------- 手势 ----------------

    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        final int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mode = Cfg.rdInt(Cfg.K_ZOOM, MODE_PINCH) == MODE_DOUBLE_TAP ? MODE_DOUBLE_TAP : MODE_PINCH;
            selfDrag = false;
            lastX = e.getX();
            lastY = e.getY();
            stopPanFling();
            if (velocity == null) velocity = VelocityTracker.obtain();
            else velocity.clear();
            velocity.addMovement(e);
        }
        // 在分发阶段喂手势检测器，保证无论子视图是否吃掉事件都能拿到完整序列
        if (mode == MODE_PINCH) {
            pinch.onTouchEvent(e);
        } else {
            taps.onTouchEvent(e);
        }
        return super.dispatchTouchEvent(e);
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent e) {
        if (mode == MODE_PINCH && e.getPointerCount() >= 2) return true;
        if (isZoomed()) return true;
        return super.onInterceptTouchEvent(e);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        final int action = e.getActionMasked();
        if (pinch.isInProgress() || selfDrag) {
            // 捏合期间完全接管：禁止 ScrollView 同时滚动，否则会和锚点缩放互相拉扯
            selfDrag = true;
            handleSelfDrag(e, action);
            return true;
        }
        if (isZoomed() && e.getPointerCount() == 1) {
            if (action == MotionEvent.ACTION_MOVE) {
                if (velocity != null) velocity.addMovement(e);
                // 横向自己跟手，纵向交给 ScrollView，两个方向同时生效，斜着划也顺
                float dx = e.getX() - lastX;
                if (dx != 0f) {
                    panX += dx;
                    clampPanX();
                    applyPanX();
                }
                lastX = e.getX();
                lastY = e.getY();
            } else if (action == MotionEvent.ACTION_UP) {
                startPanFling();
                releaseVelocity();
            } else if (action == MotionEvent.ACTION_CANCEL) {
                releaseVelocity();
            } else if (action == MotionEvent.ACTION_POINTER_UP) {
                trackPointer(e, action);
            }
        } else if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_POINTER_UP) {
            trackPointer(e, action);
        }
        // 纵向仍然交给 ScrollView：原生滚动 + 惯性 + 覆盖放大后的完整高度
        return super.onTouchEvent(e);
    }

    /** 捏合结束后的残余手势：手动跟手拖动（与原生滚动同样的 clamp）。 */
    private void handleSelfDrag(MotionEvent e, int action) {
        if (action == MotionEvent.ACTION_MOVE && e.getPointerCount() == 1) {
            float dx = e.getX() - lastX;
            float dy = e.getY() - lastY;
            if (dx != 0f) {
                panX += dx;
                clampPanX();
                applyPanX();
            }
            if (dy != 0f) {
                int y = getScrollY() - Math.round(dy);
                int max = maxScroll();
                if (y < 0) y = 0;
                if (y > max) y = max;
                if (y != getScrollY()) scrollTo(0, y);
            }
            if (velocity != null) velocity.addMovement(e);
        }
        if (action == MotionEvent.ACTION_UP) {
            startPanFling();
            releaseVelocity();
        } else if (action == MotionEvent.ACTION_CANCEL) {
            releaseVelocity();
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            selfDrag = false;
        }
        trackPointer(e, action);
    }

    private void releaseVelocity() {
        if (velocity != null) {
            velocity.recycle();
            velocity = null;
        }
    }

    /** 多指抬起时把基准点切到仍然按着的那根手指，避免跳一下。 */
    private void trackPointer(MotionEvent e, int action) {
        if (action == MotionEvent.ACTION_POINTER_UP) {
            int idx = e.getActionIndex();
            int remain = idx == 0 ? 1 : 0;
            if (remain < e.getPointerCount()) {
                lastX = e.getX(remain);
                lastY = e.getY(remain);
            }
            return;
        }
        if (e.getPointerCount() > 0) {
            lastX = e.getX();
            lastY = e.getY();
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        // 缩小时层高变矮，把滚动位置收回到合法范围（锚点算法已保证位置连续）
        int max = maxScroll();
        int y = getScrollY();
        if (y > max) scrollTo(0, max);
        else if (y < 0) scrollTo(0, 0);
    }

    @Override
    protected void onScrollChanged(int l, int t, int oldl, int oldt) {
        super.onScrollChanged(l, t, oldl, oldt);
        if (listener != null) {
            int y = t;
            int maxY = maxScroll();
            if (scale > MIN_SCALE + ZOOM_EPS) {
                // 上层用页面视图的内容坐标判断当前页，这里换算回去
                y = Math.round(t / scale);
                maxY = Math.round(maxY / scale);
            }
            listener.onScroll(y, Math.max(0, maxY));
        }
    }
}
