package com.jmreader.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** 阅读列表页：直接扫描保存目录；支持布局切换、排序、长按多选、批量删除与压缩。 */
public class LibraryPage {
    private static final String HEAD_TITLE = "阅读";
    private static final String HEAD_SUB = "已下载漫画";

    private final MainActivity a;
    private final FrameLayout wrap;
    private final LinearLayout page;
    private final ScrollView scroll;
    private final LinearLayout grid;
    private final LinearLayout actions;
    private View expandAction;
    private View compressAction;
    private View pinAction;
    private final TextView heading;
    private final TextView subheading;
    private final TextView layoutChip;
    private final TextView sortChip;
    private final TextView viewSummary;
    private final Map<String, Bitmap> covers = new ConcurrentHashMap<String, Bitmap>();
    private final Map<String, ProgressView> bars = new ConcurrentHashMap<String, ProgressView>();
    private final Map<String, TextView> subs = new ConcurrentHashMap<String, TextView>();
    private final ExecutorService coversPool = Executors.newFixedThreadPool(2);
    private final ExecutorService scanPool = Executors.newSingleThreadExecutor();
    private final List<Entry> entries = new ArrayList<Entry>();
    /** 扫描到的全部漫画，收藏页按标签过滤时从这里取。 */
    private final List<Entry> allEntries = new ArrayList<Entry>();
    private final List<LinearLayout> cards = new ArrayList<LinearLayout>();
    private final LinkedHashSet<Integer> selected = new LinkedHashSet<Integer>();
    private String signature = "";
    private volatile boolean scanning = false;
    private volatile boolean active = false;
    private volatile boolean busy = false;
    private volatile boolean pendingRefresh = false;
    private long lastScan = 0;
    /** 目录扫描结果缓存：大目录下避免每次切页都重新遍历。 */
    private final Map<String, Entry> scanCache = new ConcurrentHashMap<String, Entry>();
    private long lastFullScan = 0;

    /** 收藏页状态：标签胶囊常驻顶栏，可记忆上次标签。 */
    private String currentTab = CollectionStore.TAB_ALL;
    private android.widget.HorizontalScrollView tabScroll;
    private LinearLayout tabRow;
    private View favAction;
    private View labelAction;
    private View exportAction;

    private static class Entry {
        String name;
        String title;
        String uri;
        String kind;
        int pages;
        long bytes;
        long time;
        boolean packed;
        String albumId = "";
        String author = "";
        int chapterCount;
    }

    public LibraryPage(MainActivity activity) {
        this.a = activity;
        Theme t = Ctx.theme();

        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        page = Ui.col(activity);
        page.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 44), Ui.dp(activity, 20), Ui.dp(activity, 92));
        page.setClipChildren(false);
        scroll.setClipChildren(false);
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout headRow = Ui.row(activity);
        headRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView newLabelBtn = Ui.tv(activity, "＋ 新建标签", 12.5f, 0xFFFFFFFF, true);
        newLabelBtn.setBackground(Ui.bg(t.accent, 15, activity));
        newLabelBtn.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 6),
                Ui.dp(activity, 12), Ui.dp(activity, 6));
        Ui.press(newLabelBtn);
        Ui.click(newLabelBtn, new Runnable() {
            @Override
            public void run() {
                createLabel();
            }
        });
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.rightMargin = Ui.dp(activity, 10);
        headRow.addView(newLabelBtn, nlp);

        heading = Ui.tv(activity, HEAD_TITLE, 28, t.text, true);
        headRow.addView(heading, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        page.addView(headRow);

        // 标签胶囊常驻顶栏：所有 / 收藏 / 自建标签
        tabScroll = new android.widget.HorizontalScrollView(activity);
        tabScroll.setHorizontalScrollBarEnabled(false);
        tabScroll.setClipToPadding(false);
        tabRow = Ui.row(activity);
        tabScroll.addView(tabRow, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams tslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tslp.topMargin = Ui.dp(activity, 10);
        page.addView(tabScroll, tslp);

        subheading = Ui.tv(activity, HEAD_SUB, 15, t.text2, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(activity, 14);
        page.addView(subheading, slp);

        // 布局与排序控制条：显示当前模式，点击弹出选项并立即生效
        LinearLayout controls = Ui.row(activity);
        LinearLayout.LayoutParams ctlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ctlp.topMargin = Ui.dp(activity, 14);
        page.addView(controls, ctlp);

        layoutChip = chip(activity);
        Ui.click(layoutChip, new Runnable() {
            @Override
            public void run() {
                chooseLayout();
            }
        });
        controls.addView(layoutChip);

        sortChip = chip(activity);
        LinearLayout.LayoutParams sclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sclp.leftMargin = Ui.dp(activity, 10);
        Ui.click(sortChip, new Runnable() {
            @Override
            public void run() {
                chooseSort();
            }
        });
        controls.addView(sortChip, sclp);

        viewSummary = Ui.tv(activity, "", 12.5f, t.text2, false);
        LinearLayout.LayoutParams vslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vslp.topMargin = Ui.dp(activity, 8);
        page.addView(viewSummary, vslp);
        viewSummary.setVisibility(View.GONE);

        grid = Ui.col(activity);
        grid.setClipChildren(false);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = Ui.dp(activity, 14);
        page.addView(grid, glp);

        actions = Ui.row(activity);
        actions.setGravity(Gravity.CENTER);
        actions.setVisibility(View.GONE);
        actions.addView(circleAction(IconView.TRASH, 0xFFE5484D, "删除", new Runnable() {
            @Override
            public void run() {
                deleteSelected();
            }
        }));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.leftMargin = Ui.dp(activity, 18);
        compressAction = circleAction(IconView.LAYERS, 0xFF3B82F6, "压缩", new Runnable() {
            @Override
            public void run() {
                packSelected();
            }
        });
        actions.addView(compressAction, gap);
        // 解压：仅在选中项包含已压缩漫画时出现
        expandAction = circleAction(IconView.FOLDER, 0xFF10B981, "解压", new Runnable() {
            @Override
            public void run() {
                expandSelected();
            }
        });
        expandAction.setVisibility(View.GONE);
        LinearLayout.LayoutParams gap2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap2.leftMargin = Ui.dp(activity, 18);
        actions.addView(expandAction, gap2);

        pinAction = circleAction(IconView.CHECK, 0xFFF59E0B, "置顶", new Runnable() {
            @Override
            public void run() {
                togglePin();
            }
        });
        pinAction.setVisibility(View.GONE);
        LinearLayout.LayoutParams gap3 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap3.leftMargin = Ui.dp(activity, 18);
        actions.addView(pinAction, gap3);

        favAction = circleAction(IconView.HEART, 0xFFEC4899, "收藏", new Runnable() {
            @Override
            public void run() {
                toggleFavorites();
            }
        });
        favAction.setVisibility(View.GONE);
        LinearLayout.LayoutParams gap4 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap4.leftMargin = Ui.dp(activity, 18);
        actions.addView(favAction, gap4);

        labelAction = circleAction(IconView.FOLDER, 0xFF8B5CF6, "标签", new Runnable() {
            @Override
            public void run() {
                moveToLabel();
            }
        });
        labelAction.setVisibility(View.GONE);
        LinearLayout.LayoutParams gap5 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap5.leftMargin = Ui.dp(activity, 18);
        actions.addView(labelAction, gap5);

        exportAction = circleAction(IconView.DOWNLOAD, 0xFF0EA5E9, "导出", new Runnable() {
            @Override
            public void run() {
                exportSelected();
            }
        });
        exportAction.setVisibility(View.GONE);
        LinearLayout.LayoutParams gap6 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap6.leftMargin = Ui.dp(activity, 18);
        actions.addView(exportAction, gap6);

        wrap = new FrameLayout(activity);
        wrap.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 操作圆圈较多，横向可滚动，避免超出屏幕宽度
        android.widget.HorizontalScrollView actionScroll =
                new android.widget.HorizontalScrollView(activity);
        actionScroll.setHorizontalScrollBarEnabled(false);
        actionScroll.setClipToPadding(false);
        actionScroll.addView(actions, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        alp.leftMargin = Ui.dp(activity, 8);
        alp.rightMargin = Ui.dp(activity, 8);
        alp.bottomMargin = Ui.dp(activity, 20);
        wrap.addView(actionScroll, alp);

        // 点击空白处取消选中
        page.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearSelection();
            }
        });
        scroll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                clearSelection();
            }
        });
        updateViewControls();
        currentTab = CollectionStore.lastTab();
        if (!CollectionStore.tabs().contains(currentTab)) currentTab = CollectionStore.TAB_ALL;
        refreshTabs();
        applyFilter();
    }

    private TextView chip(Context c) {
        TextView v = Ui.tv(c, "", 13, Ctx.theme().accent, true);
        v.setBackground(Ui.bg(Ctx.theme().pill, 14, c));
        v.setPadding(Ui.dp(c, 12), Ui.dp(c, 7), Ui.dp(c, 12), Ui.dp(c, 7));
        Ui.press(v);
        return v;
    }

    public View view() {
        return wrap;
    }

    public void setActive(boolean value) {
        active = value;
        if (!value) clearSelection();
    }

    public void refresh() {
        if (!active) return;
        if (busy) {
            pendingRefresh = true;
            return;
        }
        long now = System.currentTimeMillis();
        if (scanning || now - lastScan < 1200) return;
        scanning = true;
        lastScan = now;
        scanPool.submit(new Runnable() {
            @Override
            public void run() {
                final List<Entry> list = scan();
                final String sig = signatureOf(list);
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        scanning = false;
                        if (!a.isFinishing() && !sig.equals(signature)) {
                            signature = sig;
                            render(list);
                        }
                        if (pendingRefresh) {
                            pendingRefresh = false;
                            forceRefresh();
                        }
                    }
                });
            }
        });
    }

    private void forceRefresh() {
        lastScan = 0;
        signature = "";
        scanCache.clear();
        lastFullScan = 0;
        if (scanning) {
            pendingRefresh = true;
            return;
        }
        refresh();
    }

    private List<Entry> scan() {
        final List<Entry> out = new ArrayList<Entry>();
        try {
            final Vault vault = Vault.current();
            final Vault.Dir root = vault.root();
            if (root == null) return out;
            final String kind = vault.kind();
            // 30 秒内复用上次扫描结果，避免每次切页都重新遍历所有目录
            if (System.currentTimeMillis() - lastFullScan > 30000) {
                scanCache.clear();
                lastFullScan = System.currentTimeMillis();
            }
            final List<Vault.Item> dirs = new ArrayList<Vault.Item>();
            for (Vault.Item it : root.list()) {
                if (!it.isDir()) continue;
                String dirName = it.name();
                if (dirName == null || dirName.length() == 0) continue;
                dirs.add(it);
            }
            // 并发扫描：漫画很多时逐个目录读 meta/文件体积太慢
            int threads = Math.min(4, Math.max(1, dirs.size()));
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            List<java.util.concurrent.Future<Entry>> futures =
                    new ArrayList<java.util.concurrent.Future<Entry>>();
            for (final Vault.Item it : dirs) {
                futures.add(pool.submit(new java.util.concurrent.Callable<Entry>() {
                    @Override
                    public Entry call() {
                        return scanDir(kind, it);
                    }
                }));
            }
            pool.shutdown();
            for (java.util.concurrent.Future<Entry> f : futures) {
                try {
                    Entry e = f.get();
                    if (e != null) out.add(e);
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            Logs.w("library", "扫描保存目录失败: " + t.getMessage());
        }
        return out;
    }

    /** 扫描单个漫画目录，结果按目录 uri 缓存。 */
    private Entry scanDir(String kind, Vault.Item it) {
        String dirName = it.name();
        String title = dirName.startsWith(".") ? dirName.substring(1) : dirName;
        String uri = it.uri();
        Entry cached = scanCache.get(uri);
        if (cached != null) return cached;
        Entry e = new Entry();
        e.name = dirName;
        e.title = title;
        e.uri = uri;
        e.kind = kind;
        e.time = 0;
        try {
            Vault.Dir dir = Vault.openDir(kind, uri);
            if (dir == null) return null;
            Vault.Item meta = dir.find("meta.json");
            if (meta != null) {
                try {
                    InputStream is = meta.openIn();
                    byte[] data = readAll(is);
                    is.close();
                    JSONObject o = new JSONObject(new String(data, "UTF-8"));
                    String mt = o.optString("title", "");
                    if (mt.length() > 0) e.title = mt;
                    e.albumId = o.optString("albumId", "");
                    e.author = o.optString("author", "");
                    e.chapterCount = o.optInt("chapterCount", 0);
                    // 现有时间字段：下载/更新时写入的 updated（兜底 created）
                    e.time = o.optLong("updated", 0);
                    if (e.time <= 0) e.time = o.optLong("created", 0);
                } catch (Exception ignored) {
                }
            }
            Vault.Item zip = null;
            for (Vault.Item f : dir.list()) {
                String n = f.name().toLowerCase();
                if (n.equals("cover.jpg")) continue;
                if (n.equals(PackUtil.ZIP)) {
                    zip = f;
                    continue;
                }
                if (!PackUtil.isImage(n)) continue;
                e.pages++;
                e.bytes += f.size();
            }
            if (e.pages <= 0) {
                if (zip == null) return null;
                // 已压缩：读标记文件里的页数，体积按压缩包算
                e.packed = true;
                e.pages = PackUtil.packedPages(dir);
                e.bytes = zip.size();
            }
        } catch (Exception ex) {
            Logs.w("library", "扫描目录失败 " + dirName + ": " + ex.getMessage());
            return null;
        }
        if (e.time <= 0) e.time = taskTimeFor(e.uri);
        scanCache.put(uri, e);
        return e;
    }

    /** 目录缺少 meta.json 时间时，从下载任务记录的创建/更新时间兜底。 */
    private static long taskTimeFor(String dirUri) {
        try {
            for (ComicTask t : DownloadEngine.get().tasks()) {
                if (dirUri != null && dirUri.equals(t.dirUri)) {
                    return Math.max(t.updated, t.created);
                }
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private String signatureOf(List<Entry> list) {
        StringBuilder sb = new StringBuilder();
        for (Entry e : list) {
            sb.append(e.uri).append(':').append(e.pages).append(':')
                    .append(e.packed ? 1 : 0).append(';');
        }
        return sb.length() == 0 ? "empty" : sb.toString();
    }

    private void render(List<Entry> list) {
        selected.clear();
        actions.setVisibility(View.GONE);
        allEntries.clear();
        allEntries.addAll(list);
        updateViewControls();
        applyFilter();
    }

    /** 仅切换布局/排序后原地重排重绘，不触发重新扫描。 */
    private void applyViewChange() {
        selected.clear();
        actions.setVisibility(View.GONE);
        updateViewControls();
        applyFilter();
    }

    /** 按当前标签（所有/收藏/自建标签）过滤后渲染。 */
    private void applyFilter() {
        // 过滤后下标会变，先清掉选中，避免误删/误操作
        if (!selected.isEmpty()) {
            selected.clear();
            actions.setVisibility(View.GONE);
        }
        entries.clear();
        for (Entry e : allEntries) {
            String k = keyOf(e);
            if (CollectionStore.TAB_ALL.equals(currentTab)) {
                entries.add(e);
            } else if (CollectionStore.TAB_FAV.equals(currentTab)) {
                if (CollectionStore.isFavorite(k)) entries.add(e);
            } else if (currentTab.equals(CollectionStore.labelOf(k))) {
                entries.add(e);
            }
        }
        sortEntries(entries);
        buildGrid();
        if (CollectionStore.TAB_ALL.equals(currentTab)) {
            heading.setText(HEAD_TITLE);
            subheading.setText(HEAD_SUB);
        } else {
            heading.setText(CollectionStore.TAB_FAV.equals(currentTab) ? "收藏" : currentTab);
            subheading.setText("共 " + entries.size() + " 本（长按漫画可收藏或移入标签）");
        }
    }

    /** 收藏/标签使用的唯一键：优先用 JM 编号，缺失时用目录 uri。 */
    private static String keyOf(Entry e) {
        if (e.albumId != null && e.albumId.length() > 0) return "jm" + e.albumId;
        return e.uri == null ? "" : e.uri;
    }

    private void sortEntries(List<Entry> list) {
        final int sort = Cfg.libSort();
        Collections.sort(list, new Comparator<Entry>() {
            @Override
            public int compare(Entry x, Entry y) {
                if (sort != 2) {
                    int c = Long.compare(x.time, y.time);
                    if (sort == 0) c = -c;
                    if (c != 0) return c;
                }
                return x.title.compareToIgnoreCase(y.title);
            }
        });
        // 置顶的漫画排在最前
        java.util.List<String> pinned = Cfg.pinned();
        if (!pinned.isEmpty()) {
            List<Entry> top = new ArrayList<Entry>();
            for (String uri : pinned) {
                for (int i = 0; i < list.size(); i++) {
                    if (list.get(i).uri.equals(uri)) {
                        top.add(list.remove(i));
                        break;
                    }
                }
            }
            if (!top.isEmpty()) list.addAll(0, top);
        }
    }

    private void updateViewControls() {
        int cols = Cfg.libCols();
        int sort = Cfg.libSort();
        layoutChip.setText("布局：" + cols + " 列 ▾");
        sortChip.setText("排序：" + sortLabel(sort) + " ▾");
        viewSummary.setText("当前布局：每行 " + cols + " 个封面（" + cols + " 列） · 当前排序：" + sortLabel(sort));
    }

    private static String sortLabel(int sort) {
        if (sort == 1) return "按时间（最早在前）";
        if (sort == 2) return "按标题（原排序）";
        return "按时间（最新在前）";
    }

    private void chooseLayout() {
        if (busy) {
            a.toast("正在处理，请稍候");
            return;
        }
        String[] labels = {"2 列（大封面）", "3 列（3×3 网格）", "4 列（紧凑）"};
        Dialogs.choice(a.subModal(), "布局模式", "选择每行显示的封面数量，切换后立即生效",
                labels, Cfg.libCols() - 2, new Dialogs.Choice() {
                    @Override
                    public void onChoice(int index) {
                        int cols = index + 2;
                        if (cols == Cfg.libCols()) return;
                        Cfg.libCols(cols);
                        applyViewChange();
                        a.toast("已切换布局：" + cols + " 列");
                    }
                });
    }

    private void chooseSort() {
        if (busy) {
            a.toast("正在处理，请稍候");
            return;
        }
        String[] labels = {"按时间（最新在前）", "按时间（最早在前）", "按标题（原排序）"};
        Dialogs.choice(a.subModal(), "排序方式", "选择阅读页漫画的排列顺序，切换后立即生效",
                labels, Cfg.libSort(), new Dialogs.Choice() {
                    @Override
                    public void onChoice(int index) {
                        if (index == Cfg.libSort()) return;
                        Cfg.libSort(index);
                        applyViewChange();
                        a.toast("已切换排序：" + sortLabel(index));
                    }
                });
    }

    private void buildGrid() {
        Theme t = Ctx.theme();
        cards.clear();
        bars.clear();
        subs.clear();
        grid.removeAllViews();
        if (entries.isEmpty()) {
            TextView empty = Ui.tv(a, "保存目录中还没有漫画", 14, t.text2, false);
            empty.setGravity(Gravity.CENTER);
            grid.addView(empty, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 120)));
            return;
        }
        final int cols = Cfg.libCols();
        int width = a.getResources().getDisplayMetrics().widthPixels;
        int gapPx = Ui.dp(a, cols == 2 ? 16 : (cols == 3 ? 10 : 8));
        int contentW = width - Ui.dp(a, 40);
        int cardW = Math.max(Ui.dp(a, 48), (contentW - gapPx * (cols - 1)) / cols);
        int rowGap = Ui.dp(a, cols == 2 ? 16 : (cols == 3 ? 10 : 8));
        for (int start = 0; start < entries.size(); start += cols) {
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.TOP);
            row.setClipChildren(false);
            row.setPadding(0, 0, 0, rowGap);
            for (int col = 0; col < cols; col++) {
                int idx = start + col;
                LinearLayout.LayoutParams cellLp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (col > 0) cellLp.leftMargin = gapPx;
                if (idx < entries.size()) {
                    row.addView(card(entries.get(idx), cardW, idx, cols), cellLp);
                } else {
                    row.addView(new View(a), cellLp);
                }
            }
            grid.addView(row);
        }
    }

    private LinearLayout card(final Entry entry, int cardW, final int index, int cols) {
        Theme t = Ctx.theme();
        final int radius = cols == 2 ? 16 : 12;
        LinearLayout card = Ui.col(a);
        card.setBackground(Ui.bg(t.card, radius, a));

        int coverH = (int) (cardW * 4f / 3f);
        FrameLayout coverBox = new FrameLayout(a);
        coverBox.setBackground(Ui.bg(t.dark ? 0xFF232730 : 0xFFDDE3EC, radius, a));
        coverBox.setClipToOutline(true);
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverBox.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        float badgeSize = cols == 2 ? 11 : (cols == 3 ? 10 : 9);
        TextView badge = Ui.tv(a, entry.pages > 0 ? entry.pages + "P" : "ZIP", badgeSize, 0xFFFFFFFF, false);
        badge.setBackground(Ui.bg(0xAD000000, 8, a));
        int badgePad = cols == 2 ? 6 : 4;
        badge.setPadding(Ui.dp(a, badgePad), Ui.dp(a, 2), Ui.dp(a, badgePad), Ui.dp(a, 2));
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.BOTTOM);
        int badgeMargin = cols == 2 ? 8 : 5;
        bp.setMargins(0, 0, Ui.dp(a, badgeMargin), Ui.dp(a, badgeMargin));
        coverBox.addView(badge, bp);
        if (entry.albumId != null && entry.albumId.length() > 0) {
            TextView idTag = Ui.tv(a, cols == 4 ? entry.albumId : "编号 " + entry.albumId,
                    10.5f, 0xFFFFFFFF, false);
            idTag.setPadding(Ui.dp(a, 7), Ui.dp(a, 2), Ui.dp(a, 7), Ui.dp(a, 2));
            idTag.setBackground(Ui.bg(0xB3000000, 9, a));
            FrameLayout.LayoutParams itp = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP | Gravity.START);
            itp.setMargins(Ui.dp(a, 8), Ui.dp(a, 8), 0, 0);
            coverBox.addView(idTag, itp);
            final String aid = entry.albumId;
            Ui.click(idTag, new Runnable() {
                @Override
                public void run() {
                    copyAlbumId(aid);
                }
            });
        }
        card.addView(coverBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, coverH));

        LinearLayout meta = Ui.col(a);
        int mpH = cols == 2 ? 12 : (cols == 3 ? 8 : 6);
        meta.setPadding(Ui.dp(a, mpH), Ui.dp(a, cols == 2 ? 10 : 7),
                Ui.dp(a, mpH), Ui.dp(a, cols == 2 ? 12 : 8));
        float titleSize = cols == 2 ? 15 : (cols == 3 ? 13 : 11.5f);
        float subSize = cols == 2 ? 12 : (cols == 3 ? 11 : 9.5f);
        TextView title = Ui.tv(a, entry.title, titleSize, t.text, true);
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        meta.addView(title);
        String sizeText = Fmt.size(entry.bytes);
        TextView sub = Ui.tv(a, entry.packed ? "已压缩 · " + sizeText : sizeText + " · 已下载",
                subSize, t.text2, false);
        sub.setSingleLine(true);
        sub.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.topMargin = Ui.dp(a, 3);
        meta.addView(sub, sp);
        // 压缩进度条：默认隐藏，压缩时显示百分比
        ProgressView bar = new ProgressView(a);
        bar.setVisibility(View.GONE);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, cols == 2 ? 5 : 4));
        blp.topMargin = Ui.dp(a, cols == 2 ? 7 : 5);
        meta.addView(bar, blp);
        subs.put(entry.uri, sub);
        bars.put(entry.uri, bar);
        card.addView(meta);

        loadCover(entry, iv);
        Ui.click(card, new Runnable() {
            @Override
            public void run() {
                if (!selected.isEmpty()) {
                    toggle(index);
                } else if (Cfg.clickDetail()) {
                    openDetail(entry);
                } else {
                    a.openReaderDir(entry.title, entry.uri, entry.kind);
                }
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                toggle(index);
                return true;
            }
        });
        cards.add(card);
        return card;
    }

    /** 点击或长按切换选中；已有选中项时长按另一本即进入多选。 */
    private void toggle(int index) {
        if (!selected.remove(index)) selected.add(index);
        applySelection();
    }

    private List<Entry> selectedEntries() {
        List<Entry> out = new ArrayList<Entry>();
        for (Integer i : selected) {
            if (i >= 0 && i < entries.size()) out.add(entries.get(i));
        }
        return out;
    }

    private void clearSelection() {
        if (selected.isEmpty()) return;
        selected.clear();
        applySelection();
    }

    private void applySelection() {
        Theme t = Ctx.theme();
        int radius = Cfg.libCols() == 2 ? 16 : 12;
        int n = selected.size();
        boolean hasPacked = false;
        boolean hasUnpacked = false;
        for (Integer i : selected) {
            if (i >= 0 && i < entries.size()) {
                if (entries.get(i).packed) hasPacked = true;
                else hasUnpacked = true;
            }
        }
        if (expandAction != null) {
            expandAction.setVisibility(hasPacked ? View.VISIBLE : View.GONE);
        }
        // 已压缩的漫画不再显示压缩选项
        if (compressAction != null) {
            compressAction.setVisibility(hasUnpacked ? View.VISIBLE : View.GONE);
        }
        if (pinAction != null) {
            java.util.List<Entry> sel = selectedEntries();
            if (!sel.isEmpty()) {
                java.util.List<String> pinned = Cfg.pinned();
                boolean allPinned = true;
                boolean anyPinned = false;
                for (Entry e : sel) {
                    if (pinned.contains(e.uri)) anyPinned = true;
                    else allPinned = false;
                }
                // 已有 4 本置顶且选中的都不是置顶时，不再显示置顶选项
                if (!anyPinned && pinned.size() >= 4) {
                    pinAction.setVisibility(View.GONE);
                } else {
                    pinAction.setVisibility(View.VISIBLE);
                    TextView label = (TextView) ((LinearLayout) pinAction).getChildAt(1);
                    if (label != null) label.setText(allPinned ? "取消置顶" : "置顶");
                }
            } else {
                pinAction.setVisibility(View.GONE);
            }
        }
        if (favAction != null) {
            favAction.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
            if (n > 0) {
                boolean allFav = true;
                for (Entry e : selectedEntries()) {
                    if (!CollectionStore.isFavorite(keyOf(e))) {
                        allFav = false;
                        break;
                    }
                }
                TextView label = (TextView) ((LinearLayout) favAction).getChildAt(1);
                if (label != null) label.setText(allFav ? "取消收藏" : "收藏");
            }
        }
        if (labelAction != null) {
            labelAction.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        }
        if (exportAction != null) {
            exportAction.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        }
        for (int i = 0; i < cards.size(); i++) {
            LinearLayout c = cards.get(i);
            if (selected.contains(i)) {
                c.setBackground(Ui.stroke(t.card, radius, 2.5f, t.accent, a));
                c.setAlpha(1f);
                c.animate().scaleX(1.04f).scaleY(1.04f).setDuration(140).start();
            } else {
                c.setBackground(Ui.bg(t.card, radius, a));
                c.setAlpha(n > 0 ? 0.42f : 1f);
                c.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
            }
        }
        if (n > 0) {
            heading.setText("已选 " + n + " 项");
            subheading.setText("点击其他漫画继续选择，点空白处取消");
            if (actions.getVisibility() != View.VISIBLE) {
                actions.setVisibility(View.VISIBLE);
                actions.setAlpha(0f);
                actions.setScaleX(0.7f);
                actions.setScaleY(0.7f);
                actions.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
            }
        } else {
            if (CollectionStore.TAB_ALL.equals(currentTab)) {
                heading.setText(HEAD_TITLE);
                subheading.setText(HEAD_SUB);
            } else {
                heading.setText(CollectionStore.TAB_FAV.equals(currentTab) ? "收藏" : currentTab);
                subheading.setText("共 " + entries.size() + " 本（长按漫画可收藏或移入标签）");
            }
            actions.setVisibility(View.GONE);
        }
    }

    private void openDetail(Entry entry) {
        try {
            android.content.Intent i = new android.content.Intent(a, DetailActivity.class);
            i.putExtra("title", entry.title);
            i.putExtra("dirUri", entry.uri);
            i.putExtra("storeKind", entry.kind);
            i.putExtra("albumId", entry.albumId);
            i.putExtra("author", entry.author);
            i.putExtra("chapterCount", entry.chapterCount);
            a.startActivity(i);
        } catch (Throwable t) {
            a.toast("打开详情失败：" + t.getMessage());
        }
    }

    private void copyAlbumId(String id) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) cm.setPrimaryClip(
                    android.content.ClipData.newPlainText("albumId", id));
            a.toast("已复制编号：" + id);
        } catch (Throwable t) {
            a.toast("复制失败");
        }
    }

    // ==================== 收藏页 / 自定义标签 ====================

    private void refreshTabs() {
        if (tabRow == null) return;
        Theme t = Ctx.theme();
        tabRow.removeAllViews();
        for (final String tab : CollectionStore.tabs()) {
            boolean activeTab = tab.equals(currentTab);
            TextView chip = Ui.tv(a, tab, 13, activeTab ? 0xFFFFFFFF : t.text2, activeTab);
            chip.setBackground(Ui.bg(activeTab ? t.accent : t.pill, 16, a));
            chip.setPadding(Ui.dp(a, 14), Ui.dp(a, 6), Ui.dp(a, 14), Ui.dp(a, 6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(a, 8);
            Ui.click(chip, new Runnable() {
                @Override
                public void run() {
                    currentTab = tab;
                    CollectionStore.lastTab(tab);
                    refreshTabs();
                    applyFilter();
                }
            });
            // 自建标签长按可删除（「所有」「收藏」不可删）
            if (!CollectionStore.TAB_ALL.equals(tab) && !CollectionStore.TAB_FAV.equals(tab)) {
                chip.setOnLongClickListener(new View.OnLongClickListener() {
                    @Override
                    public boolean onLongClick(View v) {
                        Dialogs.confirm(a.modal(), "删除标签",
                                "删除标签「" + tab + "」？\n标签下的漫画不会被删除，只会取消该标签归属。",
                                "删除", new Runnable() {
                                    @Override
                                    public void run() {
                                        CollectionStore.removeLabel(tab);
                                        if (tab.equals(currentTab)) {
                                            currentTab = CollectionStore.TAB_ALL;
                                            CollectionStore.lastTab(currentTab);
                                        }
                                        refreshTabs();
                                        applyFilter();
                                        a.toast("已删除标签：" + tab);
                                    }
                                });
                        return true;
                    }
                });
            }
            tabRow.addView(chip, lp);
        }
    }

    /** 新建自定义标签。 */
    private void createLabel() {
        Theme t = Ctx.theme();
        final LinearLayout box = Dialogs.begin(a.modal(), "新建标签",
                "自定义标签名，之后可长按漫画移入该标签");
        final android.widget.EditText et = new android.widget.EditText(a);
        et.setHint("标签名称");
        et.setHintTextColor(t.text2);
        et.setTextColor(t.text);
        et.setTextSize(16);
        et.setSingleLine(true);
        et.setBackground(Ui.stroke(0x00000000, 8, 1.5f, t.text2, a));
        Ui.pad(et, 14, 12, 14, 12);
        box.addView(et);
        Dialogs.actions(box, "取消", "创建", new Runnable() {
            @Override
            public void run() {
                a.modal().dismiss();
            }
        }, new Runnable() {
            @Override
            public void run() {
                String name = et.getText().toString().trim();
                a.modal().dismiss();
                if (name.length() == 0) {
                    a.toast("请输入标签名");
                    return;
                }
                if (!CollectionStore.addLabel(name)) {
                    a.toast("标签已存在或名称无效");
                    return;
                }
                a.toast("已新建标签：" + name);
                currentTab = name;
                CollectionStore.lastTab(name);
                refreshTabs();
                applyFilter();
            }
        });
    }

    // ==================== 导出 ====================

    /** 多选导出：漫画文件（ZIP）或漫画编号。 */
    private void exportSelected() {
        final List<Entry> sel = selectedEntries();
        if (sel.isEmpty()) return;
        Dialogs.choice(a.modal(), "导出", "选择导出方式（共 " + sel.size() + " 本）",
                new String[]{"导出漫画文件（ZIP）", "导出漫画编号"}, -1, new Dialogs.Choice() {
                    @Override
                    public void onChoice(int index) {
                        if (index == 0) exportFiles(sel);
                        else if (index == 1) exportIds(sel);
                    }
                });
    }

    /** 导出目录：设置里指定的漫画存储目录下的「导出」文件夹。 */
    private Vault.Dir exportDir() throws java.io.IOException {
        Vault.Dir root = Vault.current().root();
        if (root == null) throw new java.io.IOException("存储目录不可用");
        return root.childDir("导出", true);
    }

    private void exportIds(final List<Entry> sel) {
        final StringBuilder sb = new StringBuilder();
        int missing = 0;
        for (Entry e : sel) {
            if (e.albumId == null || e.albumId.length() == 0) {
                missing++;
                continue;
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append(e.albumId);
        }
        if (sb.length() == 0) {
            a.toast("选中的漫画没有编号信息");
            return;
        }
        clearSelection();
        final int skip = missing;
        new Thread(new Runnable() {
            @Override
            public void run() {
                String where = "";
                String error = "";
                try {
                    Vault.Dir dir = exportDir();
                    String name = "漫画编号-" + System.currentTimeMillis() + ".txt";
                    Vault.Item f = dir.createFile(name, "text/plain");
                    java.io.OutputStream os = f.openOut();
                    os.write(sb.toString().getBytes("UTF-8"));
                    os.flush();
                    os.close();
                    where = Vault.rootLabel() + "/导出/" + name;
                } catch (Throwable t) {
                    error = t.getMessage();
                    Logs.w("library", "导出编号失败: " + error);
                }
                final String loc = where;
                final String err = error;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (loc.length() == 0) {
                            a.toast("导出编号失败：" + (err == null ? "存储不可用" : err));
                            return;
                        }
                        String extra = skip > 0 ? "\n（有 " + skip + " 本缺少编号已跳过）" : "";
                        Dialogs.info(a.modal(), "导出完成",
                                "编号文本文件已保存到：\n" + loc + "\n\n共 "
                                        + (sb.toString().split("\n").length) + " 个编号" + extra);
                    }
                });
            }
        }).start();
    }

    /** 把选中的漫画目录打包成 ZIP，保存到设置里指定的存储目录。 */
    private void exportFiles(final List<Entry> sel) {
        clearSelection();
        a.toast("正在导出 " + sel.size() + " 本…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                int failed = 0;
                String where = "";
                for (Entry e : sel) {
                    java.io.OutputStream raw = null;
                    try {
                        Vault.Dir dir = exportDir();
                        where = Vault.rootLabel() + "/导出";
                        String fileName = safeName(e.title) + ".zip";
                        Vault.Item target = dir.createFile(fileName, "application/zip");
                        raw = target.openOut();
                        java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(
                                new java.io.BufferedOutputStream(raw));
                        try {
                            Vault.Dir d = Vault.openDir(e.kind, e.uri);
                            if (d == null) throw new java.io.IOException("目录无效");
                            List<Vault.Item> list = d.list();
                            byte[] buf = new byte[8192];
                            for (Vault.Item it : list) {
                                if (it.isDir()) continue;
                                zos.putNextEntry(new java.util.zip.ZipEntry(it.name()));
                                InputStream in = it.openIn();
                                int n;
                                while ((n = in.read(buf)) > 0) zos.write(buf, 0, n);
                                in.close();
                                zos.closeEntry();
                            }
                        } finally {
                            zos.close();
                        }
                        ok++;
                    } catch (Throwable t) {
                        failed++;
                        Logs.w("library", "导出失败 " + e.title + ": " + t.getMessage());
                        try {
                            if (raw != null) raw.close();
                        } catch (Throwable ignored) {
                        }
                    }
                }
                final int done = ok;
                final int bad = failed;
                final String loc = where;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (done > 0) {
                            Dialogs.info(a.modal(), "导出完成",
                                    "已导出 " + done + " 本到：\n" + loc
                                            + (bad > 0 ? "\n\n有 " + bad + " 本导出失败" : ""));
                        } else {
                            a.toast("导出失败，请检查存储目录是否可用");
                        }
                    }
                });
            }
        }).start();
    }

    private static String safeName(String s) {
        if (s == null || s.length() == 0) return "comic";
        String out = s.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return out.length() == 0 ? "comic" : out;
    }

    /** 多选收藏 / 取消收藏。 */
    private void toggleFavorites() {
        List<Entry> sel = selectedEntries();
        if (sel.isEmpty()) return;
        boolean allFav = true;
        for (Entry e : sel) {
            if (!CollectionStore.isFavorite(keyOf(e))) {
                allFav = false;
                break;
            }
        }
        for (Entry e : sel) CollectionStore.setFavorite(keyOf(e), !allFav);
        a.toast(allFav ? "已取消收藏 " + sel.size() + " 本" : "已收藏 " + sel.size() + " 本");
        clearSelection();
        applyFilter();
    }

    /** 多选移入指定标签。 */
    private void moveToLabel() {
        final List<Entry> sel = selectedEntries();
        if (sel.isEmpty()) return;
        final List<String> options = new ArrayList<String>();
        if (!CollectionStore.TAB_FAV.equals(currentTab)) {
            options.add(CollectionStore.TAB_FAV);
        }
        for (String label : CollectionStore.labels()) {
            if (!label.equals(currentTab)) options.add(label);
        }
        // 只有处在自建标签页时才提供「移出标签」；「所有」「收藏」都不是标签
        boolean inCustomLabel = !CollectionStore.TAB_ALL.equals(currentTab)
                && !CollectionStore.TAB_FAV.equals(currentTab);
        if (inCustomLabel) options.add("移出标签");
        if (options.isEmpty()) {
            a.toast("暂无可移入的标签，请先新建标签");
            return;
        }
        Dialogs.choice(a.subModal(), "移入标签", "将选中的 " + sel.size() + " 本移入指定标签页",
                options.toArray(new String[options.size()]), -1, new Dialogs.Choice() {
                    @Override
                    public void onChoice(int index) {
                        if (index < 0 || index >= options.size()) return;
                        String pick = options.get(index);
                        for (Entry e : sel) {
                            String k = keyOf(e);
                            if (CollectionStore.TAB_FAV.equals(pick)) {
                                CollectionStore.setLabel(k, "");
                                CollectionStore.setFavorite(k, true);
                            } else if ("移出标签".equals(pick)) {
                                CollectionStore.setLabel(k, "");
                                CollectionStore.setFavorite(k, false);
                            } else {
                                CollectionStore.setLabel(k, pick);
                                CollectionStore.setFavorite(k, false);
                            }
                        }
                        a.toast("移出标签".equals(pick) ? "已移出标签" : "已移入：" + pick);
                        clearSelection();
                        applyFilter();
                    }
                });
    }

    /** 多选置顶/取消置顶，最多 4 本。 */
    private void togglePin() {
        java.util.List<Entry> sel = selectedEntries();
        if (sel.isEmpty()) return;
        java.util.List<String> pinned = Cfg.pinned();
        boolean allPinned = true;
        for (Entry e : sel) {
            if (!pinned.contains(e.uri)) {
                allPinned = false;
                break;
            }
        }
        if (allPinned) {
            for (Entry e : sel) pinned.remove(e.uri);
            Cfg.pinned(pinned);
            a.toast("已取消置顶 " + sel.size() + " 本");
        } else {
            int added = 0;
            int skipped = 0;
            for (Entry e : sel) {
                if (pinned.contains(e.uri)) continue;
                if (pinned.size() >= 4) {
                    skipped++;
                    continue;
                }
                pinned.add(e.uri);
                added++;
            }
            if (added == 0) {
                a.toast("最多置顶 4 本漫画，请先取消部分置顶");
                return;
            }
            Cfg.pinned(pinned);
            a.toast(skipped > 0 ? ("已置顶 " + added + " 本，其余超出上限已跳过")
                    : ("已置顶 " + added + " 本"));
        }
        clearSelection();
        forceRefresh();
    }

    private View circleAction(int icon, int color, String label, final Runnable r) {
        Theme t = Ctx.theme();
        LinearLayout box = Ui.col(a);
        box.setGravity(Gravity.CENTER);
        FrameLayout circle = new FrameLayout(a);
        circle.setBackground(Ui.bg(color, 28, a));
        IconView ic = new IconView(a).icon(icon).color(0xFFFFFFFF);
        FrameLayout.LayoutParams ilp = new FrameLayout.LayoutParams(
                Ui.dp(a, 24), Ui.dp(a, 24), Gravity.CENTER);
        circle.addView(ic, ilp);
        box.addView(circle, new LinearLayout.LayoutParams(Ui.dp(a, 56), Ui.dp(a, 56)));
        TextView tv = Ui.tv(a, label, 12, t.text, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(a, 6);
        box.addView(tv, lp);
        Ui.click(box, r);
        Ui.press(box);
        return box;
    }

    private void deleteSelected() {
        final List<Entry> targets = selectedEntries();
        if (targets.isEmpty()) return;
        String desc = targets.size() == 1
                ? "将删除《" + targets.get(0).title + "》的所有本地文件，无法恢复。"
                : "将删除选中的 " + targets.size() + " 本漫画的所有本地文件，无法恢复。";
        Dialogs.confirm(a.modal(), "删除漫画", desc, "删除", new Runnable() {
            @Override
            public void run() {
                clearSelection();
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        int ok = 0;
                        for (Entry e : targets) {
                            try {
                                Vault.Dir dir = Vault.openDir(e.kind, e.uri);
                                if (dir != null && dir.delete()) ok++;
                            } catch (Throwable t) {
                                Logs.w("library", "删除失败 " + e.title + ": " + t.getMessage());
                            }
                            covers.remove(e.uri);
                            PackUtil.deleteDir(PackUtil.tempDirFor(e.uri));
                            for (ComicTask task : DownloadEngine.get().tasks()) {
                                if (e.uri.equals(task.dirUri)) {
                                    DownloadEngine.get().remove(task, false);
                                    break;
                                }
                            }
                        }
                        final int done = ok;
                        a.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                a.toast(done > 0 ? "已删除 " + done + " 本" : "删除失败");
                                forceRefresh();
                            }
                        });
                    }
                }).start();
            }
        });
    }

    private void packSelected() {
        final List<Entry> todo = new ArrayList<Entry>();
        for (Entry e : selectedEntries()) {
            // 已压缩的直接跳过，不提示
            if (!e.packed) todo.add(e);
        }
        if (todo.isEmpty()) {
            clearSelection();
            return;
        }
        if (busy) {
            a.toast("正在处理，请稍候");
            return;
        }
        String desc = todo.size() == 1
                ? "将把《" + todo.get(0).title + "》的图片打包为压缩包以节省空间。\n"
                + "压缩后阅读需要先解压，退出阅读会自动清理临时文件"
                : "将压缩选中的 " + todo.size() + " 本漫画，已压缩的会自动跳过。\n"
                + "压缩后阅读需要先解压，退出阅读会自动清理临时文件。";
        Dialogs.confirm(a.modal(), "压缩漫画", desc, "开始压缩", new Runnable() {
            @Override
            public void run() {
                clearSelection();
                startPacking(todo);
            }
        });
    }

    private void startPacking(final List<Entry> todo) {
        busy = true;
        for (Entry e : todo) setCardProgress(e.uri, "压缩中", 0);
        new Thread(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                for (Entry item : todo) {
                    final Entry e = item;
                    try {
                        Vault.Dir dir = Vault.openDir(e.kind, e.uri);
                        long saved = PackUtil.pack(dir, new PackUtil.Progress() {
                            @Override
                            public void onProgress(int percent) {
                                setCardProgress(e.uri, "压缩中", percent);
                            }
                        });
                        if (saved >= 0) ok++;
                    } catch (Throwable t) {
                        Logs.w("library", "压缩失败 " + e.title + ": " + t.getMessage());
                    }
                    setCardProgress(e.uri, "压缩中", 100);
                }
                final int done = ok;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        a.toast("压缩完成 " + done + " 本");
                        forceRefresh();
                    }
                });
            }
        }).start();
    }

    private void expandSelected() {
        final List<Entry> todo = new ArrayList<Entry>();
        for (Entry e : selectedEntries()) {
            // 未压缩的自动跳过
            if (e.packed) todo.add(e);
        }
        if (todo.isEmpty()) {
            clearSelection();
            return;
        }
        if (busy) {
            a.toast("正在处理，请稍候");
            return;
        }
        String desc = todo.size() == 1
                ? "将把《" + todo.get(0).title + "》还原为图片文件。"
                : "将把选中的 " + todo.size() + " 本漫画还原为图片文件，未压缩的会自动跳过。";
        Dialogs.confirm(a.modal(), "解压漫画", desc, "开始解压", new Runnable() {
            @Override
            public void run() {
                clearSelection();
                startExpanding(todo);
            }
        });
    }

    private void startExpanding(final List<Entry> todo) {
        busy = true;
        for (Entry e : todo) setCardProgress(e.uri, "解压中", 0);
        new Thread(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                for (Entry item : todo) {
                    final Entry e = item;
                    try {
                        Vault.Dir dir = Vault.openDir(e.kind, e.uri);
                        PackUtil.expand(dir, new PackUtil.Progress() {
                            @Override
                            public void onProgress(int percent) {
                                setCardProgress(e.uri, "解压中", percent);
                            }
                        });
                        ok++;
                    } catch (Throwable t) {
                        Logs.w("library", "解压失败 " + e.title + ": " + t.getMessage());
                    }
                    setCardProgress(e.uri, "解压中", 100);
                }
                final int done = ok;
                a.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        busy = false;
                        a.toast("已解压 " + done + " 本");
                        forceRefresh();
                    }
                });
            }
        }).start();
    }

    private void setCardProgress(final String uri, final String label, final int percent) {
        a.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                ProgressView bar = bars.get(uri);
                TextView sub = subs.get(uri);
                if (bar != null) {
                    bar.setVisibility(View.VISIBLE);
                    bar.setProgress(percent / 100f);
                }
                if (sub != null) sub.setText(label + " " + percent + "%");
            }
        });
    }

    private void loadCover(final Entry entry, final ImageView iv) {
        Bitmap cached = covers.get(entry.uri);
        if (cached != null) {
            iv.setImageBitmap(cached);
            return;
        }
        final int target = Ui.dp(a, 200);
        coversPool.submit(new Runnable() {
            @Override
            public void run() {
                Bitmap bm = null;
                InputStream is = null;
                try {
                    Vault.Dir dir = Vault.openDir(entry.kind, entry.uri);
                    Vault.Item item = dir == null ? null : dir.find("cover.jpg");
                    if (item == null && dir != null) {
                        for (Vault.Item it : dir.list()) {
                            String n = it.name();
                            if (PackUtil.isImage(n) && !n.equals("cover.jpg")) {
                                if (item == null || n.compareTo(item.name()) < 0) item = it;
                            }
                        }
                    }
                    if (item != null) {
                        is = item.openIn();
                        byte[] data = readAll(is);
                        BitmapFactory.Options opt = new BitmapFactory.Options();
                        opt.inSampleSize = 2;
                        opt.inPreferredConfig = Bitmap.Config.RGB_565;
                        bm = BitmapFactory.decodeByteArray(data, 0, data.length, opt);
                        if (bm != null) {
                            Bitmap scaled = ImageCodec.scaled(bm, target);
                            if (scaled != bm) bm.recycle();
                            bm = scaled;
                        }
                    }
                } catch (Throwable e) {
                    Logs.w("library", "封面加载失败: " + e.getMessage());
                } finally {
                    if (is != null) {
                        try {
                            is.close();
                        } catch (Exception ignored) {
                        }
                    }
                }
                final Bitmap result = bm;
                if (result != null) {
                    covers.put(entry.uri, result);
                    a.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            iv.setImageBitmap(result);
                        }
                    });
                }
            }
        });
    }

    private static byte[] readAll(InputStream is) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }
}
