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
    private final List<LinearLayout> cards = new ArrayList<LinearLayout>();
    private final LinkedHashSet<Integer> selected = new LinkedHashSet<Integer>();
    private String signature = "";
    private volatile boolean scanning = false;
    private volatile boolean active = false;
    private volatile boolean busy = false;
    private volatile boolean pendingRefresh = false;
    private long lastScan = 0;

    private static class Entry {
        String name;
        String title;
        String uri;
        String kind;
        int pages;
        long bytes;
        long time;
        boolean packed;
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

        heading = Ui.tv(activity, HEAD_TITLE, 28, t.text, true);
        page.addView(heading);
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
        gap.leftMargin = Ui.dp(activity, 28);
        actions.addView(circleAction(IconView.LAYERS, 0xFF3B82F6, "压缩", new Runnable() {
            @Override
            public void run() {
                packSelected();
            }
        }), gap);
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
        gap2.leftMargin = Ui.dp(activity, 28);
        actions.addView(expandAction, gap2);

        wrap = new FrameLayout(activity);
        wrap.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        alp.bottomMargin = Ui.dp(activity, 24);
        wrap.addView(actions, alp);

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
        if (scanning) {
            pendingRefresh = true;
            return;
        }
        refresh();
    }

    private List<Entry> scan() {
        List<Entry> out = new ArrayList<Entry>();
        try {
            Vault vault = Vault.current();
            Vault.Dir root = vault.root();
            if (root == null) return out;
            String kind = vault.kind();
            for (Vault.Item it : root.list()) {
                if (!it.isDir()) continue;
                String dirName = it.name();
                if (dirName == null || dirName.length() == 0) continue;
                String title = dirName.startsWith(".") ? dirName.substring(1) : dirName;
                Entry e = new Entry();
                e.name = dirName;
                e.title = title;
                e.uri = it.uri();
                e.kind = kind;
                e.time = 0;
                try {
                    Vault.Dir dir = Vault.openDir(kind, it.uri());
                    if (dir == null) continue;
                    Vault.Item meta = dir.find("meta.json");
                    if (meta != null) {
                        try {
                            InputStream is = meta.openIn();
                            byte[] data = readAll(is);
                            is.close();
                            JSONObject o = new JSONObject(new String(data, "UTF-8"));
                            String mt = o.optString("title", "");
                            if (mt.length() > 0) e.title = mt;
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
                        if (zip == null) continue;
                        // 已压缩：读标记文件里的页数，体积按压缩包算
                        e.packed = true;
                        e.pages = PackUtil.packedPages(dir);
                        e.bytes = zip.size();
                    }
                } catch (Exception ex) {
                    Logs.w("library", "扫描目录失败 " + dirName + ": " + ex.getMessage());
                    continue;
                }
                if (e.time <= 0) e.time = taskTimeFor(e.uri);
                out.add(e);
            }
        } catch (Throwable t) {
            Logs.w("library", "扫描保存目录失败: " + t.getMessage());
        }
        return out;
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
        heading.setText(HEAD_TITLE);
        subheading.setText(HEAD_SUB);
        actions.setVisibility(View.GONE);
        entries.clear();
        entries.addAll(list);
        updateViewControls();
        sortEntries(entries);
        buildGrid();
    }

    /** 仅切换布局/排序后原地重排重绘，不触发重新扫描。 */
    private void applyViewChange() {
        selected.clear();
        heading.setText(HEAD_TITLE);
        subheading.setText(HEAD_SUB);
        actions.setVisibility(View.GONE);
        updateViewControls();
        sortEntries(entries);
        buildGrid();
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
        for (Integer i : selected) {
            if (i >= 0 && i < entries.size() && entries.get(i).packed) {
                hasPacked = true;
                break;
            }
        }
        if (expandAction != null) {
            expandAction.setVisibility(hasPacked ? View.VISIBLE : View.GONE);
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
            heading.setText(HEAD_TITLE);
            subheading.setText(HEAD_SUB);
            actions.setVisibility(View.GONE);
        }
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
