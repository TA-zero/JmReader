package com.jmreader.app;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 推荐页：每日 / 每周 / 推荐漫画，列表与封面带缓存，点击进入详细页，长按加入下载。 */
public class RecommendPage {
    private final MainActivity a;
    private final FrameLayout wrap;
    private final ScrollView scroll;
    private final LinearLayout grid;
    private final TextView status;
    private final TextView dailyChip;
    private final TextView weeklyChip;
    private final TextView promoteChip;
    private final TextView moreBtn;

    private final List<JmClient.RecItem> items = new ArrayList<JmClient.RecItem>();
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final Handler ui = new Handler(Looper.getMainLooper());

    /** 长按进入的多选状态。 */
    private final java.util.LinkedHashSet<String> selected = new java.util.LinkedHashSet<String>();
    private final java.util.Map<String, View> cardViews = new java.util.HashMap<String, View>();
    private final java.util.Map<String, TextView> checkBadges = new java.util.HashMap<String, TextView>();
    private LinearLayout actionsBar;
    private TextView selectInfo;
    private TextView downloadSelBtn;
    private boolean selecting = false;

    /** 本次运行内的解析结果缓存：切换胶囊直接复用，退出软件后自然清空。 */
    @SuppressWarnings("unchecked")
    private final List<JmClient.RecItem>[] session = new List[3];
    private final int[] sessionPage = new int[]{1, 1, 1};
    private final boolean[] sessionMore = new boolean[3];

    private int mode = 0;
    private int pageNo = 1;
    private int gen = 0;
    private boolean loading = false;
    private boolean destroyed = false;
    /** 封面内存缓存：只保留本次运行，退出软件即释放。 */
    private final java.util.Map<String, Bitmap> coverMem = new java.util.HashMap<String, Bitmap>();
    private TextView layoutChip;
    private TextView refreshBtn;

    public RecommendPage(MainActivity activity) {
        this.a = activity;
        final Theme t = Ctx.theme();

        wrap = new FrameLayout(activity);
        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page = Ui.col(activity);
        page.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 44), Ui.dp(activity, 20), Ui.dp(activity, 96));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        wrap.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        TextView title = Ui.tv(activity, "推荐", 28, t.text, true);
        LinearLayout titleRow = Ui.row(activity);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        titleRow.addView(title, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        refreshBtn = Ui.tv(activity, "刷新", 13, 0xFFFFFFFF, true);
        refreshBtn.setBackground(Ui.bg(t.accent, 14, activity));
        refreshBtn.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 7),
                Ui.dp(activity, 14), Ui.dp(activity, 7));
        Ui.click(refreshBtn, new Runnable() {
            @Override
            public void run() {
                manualRefresh();
            }
        });
        refreshBtn.setVisibility(Cfg.recAutoRefresh() ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = Ui.dp(activity, 10);
        titleRow.addView(refreshBtn, rlp);
        page.addView(titleRow);
        TextView sub = Ui.tv(activity, "每日精选、每周热门与本本推荐", 15, t.text2, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(activity, 12);
        subLp.bottomMargin = Ui.dp(activity, 18);
        page.addView(sub, subLp);

        LinearLayout chips = Ui.row(activity);
        dailyChip = pill("每日推荐");
        weeklyChip = pill("每周推荐");
        promoteChip = pill("推荐漫画");
        LinearLayout.LayoutParams c1 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c1.rightMargin = Ui.dp(activity, 8);
        chips.addView(dailyChip, c1);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c2.rightMargin = Ui.dp(activity, 8);
        chips.addView(weeklyChip, c2);
        LinearLayout.LayoutParams c3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chips.addView(promoteChip, c3);
        page.addView(chips);

        LinearLayout tools = Ui.row(activity);
        layoutChip = Ui.tv(activity, "", 13, t.accent, true);
        layoutChip.setBackground(Ui.bg(t.pill, 14, activity));
        layoutChip.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 7),
                Ui.dp(activity, 12), Ui.dp(activity, 7));
        Ui.press(layoutChip);
        Ui.click(layoutChip, new Runnable() {
            @Override
            public void run() {
                chooseLayout();
            }
        });
        tools.addView(layoutChip);
        LinearLayout.LayoutParams toolsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        toolsLp.topMargin = Ui.dp(activity, 12);
        page.addView(tools, toolsLp);
        updateLayoutChip();

        status = Ui.tv(activity, "加载中…", 13, t.text2, false);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = Ui.dp(activity, 18);
        page.addView(status, stLp);

        grid = Ui.col(activity);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = Ui.dp(activity, 12);
        page.addView(grid, glp);

        moreBtn = Ui.button(activity, "加载更多", 14, t.text,
                t.dark ? 0xFF232730 : 0xFFEFF1F4, 22, 44);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 44));
        mlp.topMargin = Ui.dp(activity, 18);
        page.addView(moreBtn, mlp);
        moreBtn.setVisibility(View.GONE);
        Ui.press(moreBtn);
        Ui.click(moreBtn, new Runnable() {
            @Override
            public void run() {
                load(false, false);
            }
        });

        // 多选操作条：长按任一漫画进入，可批量下载
        actionsBar = Ui.row(activity);
        actionsBar.setGravity(Gravity.CENTER);
        actionsBar.setBackground(Ui.bg(t.card, 26, activity));
        actionsBar.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 10),
                Ui.dp(activity, 10), Ui.dp(activity, 10));
        actionsBar.setVisibility(View.GONE);
        selectInfo = Ui.tv(activity, "已选 0 项", 13, t.text2, false);
        actionsBar.addView(selectInfo, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView selectAllBtn = Ui.tv(activity, "全选", 13, t.accent, true);
        selectAllBtn.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 6),
                Ui.dp(activity, 10), Ui.dp(activity, 6));
        Ui.click(selectAllBtn, new Runnable() {
            @Override
            public void run() {
                toggleSelectAll();
            }
        });
        actionsBar.addView(selectAllBtn);
        TextView cancelSelBtn = Ui.tv(activity, "取消", 13, t.text2, true);
        cancelSelBtn.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 6),
                Ui.dp(activity, 10), Ui.dp(activity, 6));
        Ui.click(cancelSelBtn, new Runnable() {
            @Override
            public void run() {
                exitSelection();
            }
        });
        actionsBar.addView(cancelSelBtn);
        downloadSelBtn = Ui.button(activity, "下载", 14, 0xFFFFFFFF, t.accent, 18, 36);
        downloadSelBtn.setPadding(Ui.dp(activity, 18), 0, Ui.dp(activity, 18), 0);
        Ui.click(downloadSelBtn, new Runnable() {
            @Override
            public void run() {
                downloadSelected();
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 36));
        dlp.leftMargin = Ui.dp(activity, 8);
        actionsBar.addView(downloadSelBtn, dlp);
        FrameLayout.LayoutParams abp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        abp.leftMargin = Ui.dp(activity, 16);
        abp.rightMargin = Ui.dp(activity, 16);
        abp.bottomMargin = Ui.dp(activity, 16);
        wrap.addView(actionsBar, abp);

        Ui.click(dailyChip, new Runnable() {
            @Override
            public void run() {
                switchMode(0);
            }
        });
        Ui.click(weeklyChip, new Runnable() {
            @Override
            public void run() {
                switchMode(1);
            }
        });
        Ui.click(promoteChip, new Runnable() {
            @Override
            public void run() {
                switchMode(2);
            }
        });
        styleChips();
        Ui.click(page, new Runnable() {
            @Override
            public void run() {
                if (selecting) exitSelection();
            }
        });
    }

    /** 布局切换：2 / 3 / 4 列。 */
    private void chooseLayout() {
        String[] labels = {"2 列（大封面）", "3 列（3×3 网格）", "4 列（紧凑）"};
        Dialogs.choice(a.modal(), "推荐页布局", "选择每行显示的封面数量，切换后立即生效",
                labels, Cfg.recCols() - 2, new Dialogs.Choice() {
                    @Override
                    public void onChoice(int index) {
                        int cols = index + 2;
                        if (cols == Cfg.recCols()) return;
                        Cfg.recCols(cols);
                        updateLayoutChip();
                        render();
                        a.toast("已切换布局：" + cols + " 列");
                    }
                });
    }

    private void updateLayoutChip() {
        if (layoutChip != null) layoutChip.setText("布局：" + Cfg.recCols() + " 列 ▾");
    }

    private TextView pill(String text) {
        Theme t = Ctx.theme();
        TextView v = Ui.tv(a, text, 13.5f, t.text2, false);
        v.setPadding(Ui.dp(a, 16), Ui.dp(a, 7), Ui.dp(a, 16), Ui.dp(a, 7));
        v.setBackground(Ui.bg(t.dark ? 0xFF232730 : 0xFFEFF1F4, 18, a));
        return v;
    }

    private void styleChips() {
        Theme t = Ctx.theme();
        style(dailyChip, mode == 0);
        style(weeklyChip, mode == 1);
        style(promoteChip, mode == 2);
    }

    private void style(TextView chip, boolean active) {
        Theme t = Ctx.theme();
        chip.setTextColor(active ? 0xFFFFFFFF : t.text2);
        chip.setBackground(Ui.bg(active ? t.accent : (t.dark ? 0xFF232730 : 0xFFEFF1F4), 18, a));
    }

    public View view() {
        return wrap;
    }

    public void setActive(boolean active) {
        if (active) onShow();
    }

    public void onShow() {
        updateRefreshBtn();
        if (restoreSession(mode)) return;
        if (Cfg.recCache() && restoreDiskCache()) return;
        if (!Cfg.recAutoRefresh()) {
            showEmptyState();
            return;
        }
        if (!loading) load(true, false);
    }

    private void switchMode(int m) {
        if (mode == m) return;
        mode = m;
        styleChips();
        items.clear();
        grid.removeAllViews();
        pageNo = 1;
        if (restoreSession(m)) return;
        if (Cfg.recCache() && restoreDiskCache()) return;
        if (!Cfg.recAutoRefresh()) {
            showEmptyState();
            return;
        }
        load(true, false);
    }

    private void updateRefreshBtn() {
        if (refreshBtn == null) return;
        refreshBtn.setVisibility(Cfg.recAutoRefresh() ? View.GONE : View.VISIBLE);
    }

    /** 手动刷新：忽略缓存重新解析，并按开关写入缓存。 */
    private void manualRefresh() {
        items.clear();
        grid.removeAllViews();
        pageNo = 1;
        load(true, true);
    }

    /** 缓存键：每日/推荐漫画按天，每周按周（新的一周自动换键并清掉旧缓存）。 */
    private String cacheKey() {
        if (mode == 0) return "daily_" + LocalCache.dayStamp();
        if (mode == 2) return "promote_" + LocalCache.dayStamp();
        return "weekly_" + LocalCache.weekStamp();
    }

    private long expireFor(int m) {
        return m == 1 ? LocalCache.weeklyExpire() : LocalCache.dailyExpire();
    }

    private boolean restoreDiskCache() {
        List<JmClient.RecItem> cached = LocalCache.loadList(cacheKey());
        if (cached == null || cached.isEmpty()) return false;
        items.clear();
        items.addAll(cached);
        pageNo = 2;
        Logs.w("rec", "命中推荐缓存: " + cacheKey() + " (" + cached.size() + " 项)");
        status.setVisibility(View.VISIBLE);
        status.setText("来自本地缓存");
        moreBtn.setEnabled(true);
        moreBtn.setVisibility(mode == 1 ? View.VISIBLE : View.GONE);
        render();
        saveSession(mode);
        return true;
    }

    private void showEmptyState() {
        items.clear();
        grid.removeAllViews();
        moreBtn.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        status.setText("尚未刷新，点击右上角「刷新」加载推荐");
    }

    /** 每个胶囊在本次运行内只解析一次，退出软件后自然失效。 */
    private boolean restoreSession(int m) {
        List<JmClient.RecItem> cached = session[m];
        if (cached == null || cached.isEmpty()) return false;
        items.clear();
        items.addAll(cached);
        pageNo = sessionPage[m];
        status.setVisibility(View.GONE);
        moreBtn.setEnabled(true);
        moreBtn.setVisibility(m == 1 && sessionMore[m] ? View.VISIBLE : View.GONE);
        render();
        return true;
    }

    private void saveSession(int m) {
        session[m] = new ArrayList<JmClient.RecItem>(items);
        sessionPage[m] = pageNo;
        sessionMore[m] = m == 1 && moreBtn.getVisibility() == View.VISIBLE;
    }

    private void load(final boolean reset, final boolean force) {
        if (destroyed) return;
        final int m = mode;
        final int p = reset ? 1 : pageNo;
        // 自动刷新时优先用未过期的缓存（每日 00:00 / 每周一 00:00 失效）
        if (reset && !force && Cfg.recCache() && restoreDiskCache()) return;
        final int myGen = ++gen;
        loading = true;

        status.setVisibility(View.VISIBLE);
        status.setText("加载中…");
        moreBtn.setEnabled(false);
        pool.submit(new Runnable() {
            @Override
            public void run() {
                List<JmClient.RecItem> list = null;
                String err = "";
                try {
                    if (m == 0) list = JmClient.get().dailyRecommend();
                    else if (m == 2) list = JmClient.get().promoteBooks();
                    else list = JmClient.get().weeklyRecommend(p);
                } catch (Exception e) {
                    err = JmClient.get().friendly(e);
                }
                final List<JmClient.RecItem> result = list;
                final String error = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed || myGen != gen) return;
                        loading = false;
                        moreBtn.setEnabled(true);
                        if (result == null) {
                            status.setVisibility(View.VISIBLE);
                            status.setText("加载失败：" + error);
                            moreBtn.setVisibility(View.GONE);
                            return;
                        }
                        if (reset) items.clear();
                        Set<String> have = new LinkedHashSet<String>();
                        for (JmClient.RecItem r : items) have.add(r.id);
                        for (JmClient.RecItem r : result) {
                            if (have.add(r.id)) items.add(r);
                        }
                        pageNo = p + 1;
                        if (items.isEmpty()) {
                            status.setVisibility(View.VISIBLE);
                            status.setText("暂无推荐内容");
                        } else {
                            status.setVisibility(View.GONE);
                        }
                        moreBtn.setVisibility(m == 1 && result.size() >= 10 ? View.VISIBLE : View.GONE);
                        if (reset && Cfg.recCache()) {
                            LocalCache.saveList(cacheKey(), items, expireFor(m));
                        }
                        saveSession(m);
                        render();
                    }
                });
            }
        });
    }

    private void render() {
        grid.removeAllViews();
        cardViews.clear();
        checkBadges.clear();
        selecting = false;
        selected.clear();
        if (actionsBar != null) actionsBar.setVisibility(View.GONE);
        final int cols = Cfg.recCols();
        int width = a.getResources().getDisplayMetrics().widthPixels;
        int gap = Ui.dp(a, cols == 2 ? 12 : (cols == 3 ? 10 : 8));
        int contentW = width - Ui.dp(a, 40);
        int cardW = Math.max(Ui.dp(a, 54), (contentW - gap * (cols - 1)) / cols);
        int coverH = (int) (cardW * 4f / 3f);
        LinearLayout row = null;
        for (int i = 0; i < items.size(); i++) {
            if (i % cols == 0) {
                row = Ui.row(a);
                row.setGravity(Gravity.TOP);
                row.setClipChildren(false);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rlp.topMargin = gap;
                grid.addView(row, rlp);
            }
            View card = card(items.get(i), coverH, cols);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (i % cols != 0) clp.leftMargin = gap;
            row.addView(card, clp);
        }
    }

    private View card(final JmClient.RecItem item, int coverH, int cols) {
        Theme t = Ctx.theme();
        LinearLayout box = Ui.col(a);
        box.setBackground(Ui.bg(t.card, 16, a));
        box.setClipToOutline(true);

        FrameLayout coverBox = new FrameLayout(a);
        ImageView cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Ui.bg(t.dark ? 0xFF232730 : 0xFFE4E8EE, 14, a));
        coverBox.addView(cover, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        box.addView(coverBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, coverH));

        TextView code = Ui.tv(a, item.id, cols >= 4 ? 9 : 11, 0xFFFFFFFF, true);
        code.setGravity(Gravity.CENTER);
        code.setBackground(Ui.bg(0x99000000, 10, a));
        code.setPadding(Ui.dp(a, cols >= 4 ? 5 : 7), Ui.dp(a, 2),
                Ui.dp(a, cols >= 4 ? 5 : 7), Ui.dp(a, 2));
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.START);
        clp.setMargins(Ui.dp(a, 6), Ui.dp(a, 6), 0, 0);
        coverBox.addView(code, clp);

        TextView name = Ui.tv(a, item.name, cols == 2 ? 14 : (cols == 3 ? 12.5f : 11.5f),
                t.text, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.setMargins(Ui.dp(a, cols >= 4 ? 6 : 10), Ui.dp(a, 7),
                Ui.dp(a, cols >= 4 ? 6 : 10), 0);
        box.addView(name, nlp);

        TextView author = Ui.tv(a, item.author.length() > 0 ? item.author : "未知作者",
                cols == 2 ? 12 : 10.5f, t.text2, false);
        author.setMaxLines(1);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.setMargins(Ui.dp(a, cols >= 4 ? 6 : 10), Ui.dp(a, 3),
                Ui.dp(a, cols >= 4 ? 6 : 10), Ui.dp(a, cols >= 4 ? 7 : 10));
        box.addView(author, alp);

        // 选中标记：右上角圆圈勾
        TextView check = Ui.tv(a, "\u2713", 13, 0xFFFFFFFF, true);
        check.setGravity(Gravity.CENTER);
        check.setBackground(Ui.bg(t.accent, 20, a));
        check.setVisibility(View.GONE);
        FrameLayout.LayoutParams ckp = new FrameLayout.LayoutParams(
                Ui.dp(a, 24), Ui.dp(a, 24), Gravity.TOP | Gravity.END);
        ckp.setMargins(0, Ui.dp(a, 6), Ui.dp(a, 6), 0);
        coverBox.addView(check, ckp);
        cardViews.put(item.id, box);
        checkBadges.put(item.id, check);

        Ui.press(box);
        Ui.click(box, new Runnable() {
            @Override
            public void run() {
                if (selecting) toggleSelect(item.id);
                else openDetail(item);
            }
        });
        box.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (!selecting) enterSelection(item.id);
                else toggleSelect(item.id);
                return true;
            }
        });
        loadCover(cover, item.cover);
        return box;
    }

    // ==================== 多选下载 ====================

    private void enterSelection(String id) {
        selecting = true;
        selected.clear();
        selected.add(id);
        applySelection();
    }

    private void toggleSelect(String id) {
        if (!selected.remove(id)) selected.add(id);
        if (selected.isEmpty()) {
            exitSelection();
            return;
        }
        applySelection();
    }

    private void exitSelection() {
        selecting = false;
        selected.clear();
        applySelection();
    }

    private void toggleSelectAll() {
        if (!selecting) return;
        if (selected.size() >= items.size()) selected.clear();
        else for (JmClient.RecItem r : items) selected.add(r.id);
        if (selected.isEmpty()) {
            exitSelection();
            return;
        }
        applySelection();
    }

    private void applySelection() {
        Theme t = Ctx.theme();
        for (JmClient.RecItem r : items) {
            View card = cardViews.get(r.id);
            TextView badge = checkBadges.get(r.id);
            boolean sel = selected.contains(r.id);
            if (card != null) {
                card.setBackground(sel ? Ui.stroke(t.card, 16, 2.5f, t.accent, a)
                        : Ui.bg(t.card, 16, a));
                card.setAlpha(selecting && !sel ? 0.55f : 1f);
            }
            if (badge != null) badge.setVisibility(sel ? View.VISIBLE : View.GONE);
        }
        if (actionsBar == null) return;
        if (selecting && !selected.isEmpty()) {
            actionsBar.setVisibility(View.VISIBLE);
            selectInfo.setText("已选 " + selected.size() + " 项");
            downloadSelBtn.setText("下载（" + selected.size() + "）");
            downloadSelBtn.setEnabled(true);
        } else {
            actionsBar.setVisibility(View.GONE);
        }
    }

    /** 批量下载所有选中项。 */
    private void downloadSelected() {
        if (selected.isEmpty()) return;
        final List<JmClient.RecItem> todo = new ArrayList<JmClient.RecItem>();
        for (JmClient.RecItem r : items) {
            if (selected.contains(r.id)) todo.add(r);
        }
        if (todo.isEmpty()) return;
        exitSelection();
        a.toast("正在加入下载 " + todo.size() + " 本…");
        pool.submit(new Runnable() {
            @Override
            public void run() {
                int started = 0;
                for (JmClient.RecItem it : todo) {
                    try {
                        Album album = JmClient.get().getAlbum(it.id);
                        ComicTask task = DownloadEngine.get().findByAlbum(album.id);
                        if (task == null) task = DownloadEngine.get().add(album);
                        DownloadEngine.get().start(task);
                        started++;
                    } catch (Throwable ignored) {
                    }
                }
                final int ok = started;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed) return;
                        if (ok > 0) {
                            DownloadService.start(a);
                            a.toast("已加入下载 " + ok + " 本");
                        } else {
                            a.toast("加入下载失败，请检查网络");
                        }
                    }
                });
            }
        });
    }

    private void openDetail(JmClient.RecItem item) {
        Intent i = new Intent(a, DetailActivity.class);
        i.putExtra("title", item.name);
        i.putExtra("albumId", item.id);
        i.putExtra("author", item.author);
        i.putExtra("dirUri", "");
        i.putExtra("storeKind", "");
        a.startActivity(i);
    }

    private void loadCover(final ImageView iv, final String url) {
        if (url == null || url.length() == 0) return;
        iv.setTag(url);
        // 只在内存里缓存封面，避免磁盘缓存越攒越大
        Bitmap cached = coverMem.get(url);
        if (cached != null && !cached.isRecycled()) {
            iv.setImageBitmap(cached);
            return;
        }
        pool.submit(new Runnable() {
            @Override
            public void run() {
                Bitmap bm = null;
                try {
                    byte[] data = Http.get(url, null).body;
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inPreferredConfig = Bitmap.Config.RGB_565;
                    o.inSampleSize = 2;
                    bm = BitmapFactory.decodeByteArray(data, 0, data.length, o);
                } catch (Throwable ignored) {
                }
                final Bitmap result = bm;
                if (result == null) return;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (destroyed) return;
                        if (coverMem.size() > 90) coverMem.clear();
                        coverMem.put(url, result);
                        if (url.equals(iv.getTag())) iv.setImageBitmap(result);
                    }
                });
            }
        });
    }

    public void destroy() {
        destroyed = true;
        pool.shutdownNow();
        coverMem.clear();
    }
}
