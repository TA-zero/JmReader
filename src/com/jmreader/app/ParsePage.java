package com.jmreader.app;

import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 解析页：解析完成后先展示结果，用户确认后再开始下载。
 * 单本结果展示封面 / 标题 / 简介与「下载」按钮；多本结果展示带复选框的标题列表。
 */
public class ParsePage {
    private final MainActivity a;
    private final LinearLayout page;
    private final ScrollView scroll;
    private final EditText input;
    private final TextView status;
    private final ProgressView progress;
    private final TextView button;
    private final LinearLayout singleBox;
    private final LinearLayout multiBox;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final ExecutorService coverPool = Executors.newFixedThreadPool(2);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final AtomicInteger done = new AtomicInteger(0);
    private final AtomicInteger ok = new AtomicInteger(0);
    private final AtomicInteger fail = new AtomicInteger(0);
    /** 本次解析的结果（成功与失败均保留，保持输入顺序）。 */
    private final List<Result> results = new CopyOnWriteArrayList<Result>();
    private int total = 0;
    private long parseStart = 0;
    private boolean parsing = false;
    private int generation = 0;
    private volatile boolean cancelRequested = false;

    private boolean singleMode = false;
    private boolean multiMode = false;
    private Result singleResult;
    private TextView singleStatus;
    private TextView singleAction;
    private TextView multiDownloadBtn;
    private TextView multiSummary;
    private TextView multiSelectToggle;
    private long coverToken = 0;

    /** 单条解析结果与其绑定的视图引用。 */
    private static class Result {
        String id = "";
        Album album;
        String error = "";
        boolean checked = true;
        CheckBox checkBox;
        TextView multiStatus;
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!parsing) return;
            long sec = (System.currentTimeMillis() - parseStart) / 1000L;
            status.setText((cancelRequested ? "正在停止 " : "解析中 ")
                    + done.get() + "/" + total + " · " + sec + "s");
            ui.postDelayed(this, 500);
        }
    };

    public ParsePage(MainActivity activity) {
        this.a = activity;
        final Theme t = Ctx.theme();

        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        page = Ui.col(activity);
        page.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 44), Ui.dp(activity, 20), Ui.dp(activity, 92));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = Ui.tv(activity, "解析", 28, t.text, true);
        title.setLetterSpacing(0.01f);
        page.addView(title);
        TextView subtitle = Ui.tv(activity, "输入本子码，一键解析本子内容", 15, t.text2, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = Ui.dp(activity, 14);
        subLp.bottomMargin = Ui.dp(activity, 24);
        page.addView(subtitle, subLp);

        LinearLayout inputCard = Ui.row(activity);
        inputCard.setBackground(Ui.stroke(0x00000000, 16, 1.5f, t.inputBorder, activity));
        inputCard.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 14),
                Ui.dp(activity, 16), Ui.dp(activity, 14));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 108));
        inputCard.setLayoutParams(icLp);
        inputCard.setMinimumHeight(Ui.dp(activity, 108));
        page.addView(inputCard);

        IconView icon = new IconView(activity).icon(IconView.LINK).color(t.text);
        inputCard.addView(icon, new LinearLayout.LayoutParams(
                Ui.dp(activity, 22), Ui.dp(activity, 22)));

        input = new EditText(activity);
        input.setHint("例如：350234");
        input.setHintTextColor(t.text2);
        input.setTextColor(t.text);
        input.setTextSize(17);
        input.setBackground(null);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(3);
        input.setPadding(Ui.dp(activity, 12), 0, 0, 0);
        LinearLayout.LayoutParams inLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        inputCard.addView(input, inLp);

        LinearLayout progressCard = Ui.col(activity);
        progressCard.setBackground(Ui.bg(t.card, 16, activity));
        progressCard.setPadding(Ui.dp(activity, 18), Ui.dp(activity, 16),
                Ui.dp(activity, 18), Ui.dp(activity, 16));
        LinearLayout.LayoutParams pcLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pcLp.topMargin = Ui.dp(activity, 16);
        page.addView(progressCard, pcLp);

        LinearLayout header = Ui.row(activity);
        TextView pTitle = Ui.tv(activity, "解析进度", 15, t.text, false);
        header.addView(pTitle, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        status = Ui.tv(activity, "等待开始", 13.5f, t.text2, false);
        header.addView(status);
        progressCard.addView(header);

        progress = new ProgressView(activity);
        LinearLayout.LayoutParams prLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 10));
        prLp.topMargin = Ui.dp(activity, 12);
        progressCard.addView(progress, prLp);

        // 解析结果区域：单本预览与多本勾选列表互斥展示，避免流程混用
        singleBox = Ui.col(activity);
        singleBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = Ui.dp(activity, 16);
        page.addView(singleBox, sbLp);

        multiBox = Ui.col(activity);
        multiBox.setVisibility(View.GONE);
        LinearLayout.LayoutParams mbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mbLp.topMargin = Ui.dp(activity, 16);
        page.addView(multiBox, mbLp);

        button = new TextView(activity);
        button.setText("开始解析");
        button.setTextSize(16);
        button.setGravity(Gravity.CENTER);
        button.setEnabled(false);
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 52));
        bLp.topMargin = Ui.dp(activity, 22);
        page.addView(button, bLp);
        styleButton(false);

        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                boolean has = s.toString().trim().length() > 0;
                button.setEnabled(parsing ? true : has);
                styleButton(parsing ? true : has);
                if (!has && !parsing) {
                    status.setText("等待开始");
                    progress.setIndeterminate(false);
                    progress.setProgress(0);
                }
            }
        });
        Ui.click(button, new Runnable() {
            @Override
            public void run() {
                if (parsing) stopParse();
                else startParse();
            }
        });
    }

    private void styleButton(boolean enabled) {
        Theme t = Ctx.theme();
        if (enabled) {
            button.setBackground(Ui.bg(t.accent, 26, a));
            button.setTextColor(0xFFFFFFFF);
        } else {
            button.setBackground(Ui.bg(t.dark ? 0xFF232730 : 0xFFE4E6EA, 26, a));
            button.setTextColor(t.dark ? 0xFF5C6370 : 0xFF9EA3AB);
        }
    }
    
    /** 解析进行中主按钮变为「停止解析」，使用警示色以便与普通状态区分。 */
    private void styleStop() {
        Theme t = Ctx.theme();
        button.setBackground(Ui.bg(t.danger, 26, a));
        button.setTextColor(0xFFFFFFFF);
    }

    private void stylePrimary(TextView v, boolean enabled) {
        if (v == null) return;
        Theme t = Ctx.theme();
        if (enabled) {
            v.setBackground(Ui.bg(t.accent, 26, a));
            v.setTextColor(0xFFFFFFFF);
        } else {
            v.setBackground(Ui.bg(t.dark ? 0xFF232730 : 0xFFE4E6EA, 26, a));
            v.setTextColor(t.dark ? 0xFF5C6370 : 0xFF9EA3AB);
        }
    }

    public ScrollView view() {
        return scroll;
    }

    public String currentText() {
        return input.getText().toString();
    }

    public void setText(String s) {
        input.setText(s);
    }

    // ==================== 解析 ====================

    private void startParse() {
        final List<String> ids = JmUtil.extractIds(input.getText().toString());
        if (ids.isEmpty()) {
            a.toast("请输入本子码");
            return;
        }
        a.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                a.ensureNotificationPermission(true);
            }
        });
        // 先递增代数让上一轮仍在途的请求失效，再清空上一轮的结果与单/多本流程状态
        final int gen = ++generation;
        cancelRequested = false;
        resetResults();
        parsing = true;
        total = ids.size();
        done.set(0);
        ok.set(0);
        fail.set(0);
        try {
            InputMethodManager imm = (InputMethodManager) a.getSystemService(
                    android.content.Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
        } catch (Throwable ignored) {
        }
        parseStart = System.currentTimeMillis();
        status.setText("解析中 0/" + total + " · 0s");
        status.setTextColor(Ctx.theme().text2);
        progress.setIndeterminate(true);
        button.setText("停止解析");
        button.setEnabled(true);
        styleStop();
        ui.removeCallbacks(ticker);
        ui.postDelayed(ticker, 500);

        for (int i = 0; i < ids.size(); i++) {
            final String id = ids.get(i);
            final int run = gen;
            pool.submit(new Runnable() {
                @Override
                public void run() {
                    if (run != generation) return;
                    if (cancelRequested) {
                        oneFinished(run);
                        return;
                    }
                    Result r = new Result();
                    r.id = id;
                    try {
                        Album album = JmClient.get().getAlbum(id);
                        if (cancelRequested || run != generation) {
                            oneFinished(run);
                            return;
                        }
                        r.album = album;
                        results.add(r);
                        ok.incrementAndGet();
                    } catch (Exception e) {
                        if (!cancelRequested && run == generation) {
                            r.error = JmClient.get().friendly(e);
                            results.add(r);
                            fail.incrementAndGet();
                        }
                    }
                    oneFinished(run);
                }
            });
        }
    }

    private void stopParse() {
        cancelRequested = true;
        status.setText("正在停止…");
        button.setText("停止中…");
        button.setEnabled(false);
    }

    private void oneFinished(final int gen) {
        if (gen != generation) return;
        final int d = done.incrementAndGet();
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (d < total) {
                    status.setText((cancelRequested ? "正在停止 " : "解析中 ") + d + "/" + total);
                    progress.setIndeterminate(true);
                    return;
                }
                parsing = false;
                ui.removeCallbacks(ticker);
                progress.setIndeterminate(false);
                progress.setProgress(total <= 0 ? 0 : (float) d / total);
                if (cancelRequested) {
                    status.setText("已停止解析：已完成 " + d + "/" + total
                            + " · 成功 " + ok.get() + " · 失败 " + fail.get());
                } else {
                    status.setText("解析完成：成功 " + ok.get() + " · 失败 " + fail.get());
                }
                button.setText("开始解析");
                boolean has = input.getText().toString().trim().length() > 0;
                button.setEnabled(has);
                styleButton(has);
                presentResults(new ArrayList<Result>(results), total);
            }
        });
    }

    // ==================== 结果展示（单本 / 多本两套流程） ====================

    private void resetResults() {
        coverToken++;
        results.clear();
        singleMode = false;
        multiMode = false;
        singleResult = null;
        singleStatus = null;
        singleAction = null;
        multiDownloadBtn = null;
        multiSummary = null;
        multiSelectToggle = null;
        singleBox.removeAllViews();
        singleBox.setVisibility(View.GONE);
        multiBox.removeAllViews();
        multiBox.setVisibility(View.GONE);
    }

    private void presentResults(final List<Result> snapshot, int inputCount) {
        singleBox.removeAllViews();
        multiBox.removeAllViews();
        singleBox.setVisibility(View.GONE);
        multiBox.setVisibility(View.GONE);
        singleMode = false;
        multiMode = false;
        singleResult = null;
        singleStatus = null;
        singleAction = null;
        multiDownloadBtn = null;
        multiSummary = null;
        multiSelectToggle = null;
        for (Result r : snapshot) {
            r.checkBox = null;
            r.multiStatus = null;
        }
        if (snapshot.isEmpty()) return;
        // 仅输入 1 个本子码时走单本流程；其余情况统一走多本勾选流程
        if (inputCount == 1) {
            renderSingle(snapshot.get(0));
        } else {
            renderMulti(snapshot);
        }
    }

    /** 单本流程：展示封面、标题、简介，再提供「下载」按钮等待用户确认。 */
    private void renderSingle(final Result r) {
        singleMode = true;
        multiMode = false;
        singleResult = r;
        singleBox.setVisibility(View.VISIBLE);
        Theme t = Ctx.theme();

        LinearLayout card = Ui.col(a);
        card.setBackground(Ui.bg(t.card, 18, a));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16), Ui.dp(a, 16));

        if (r.album == null) {
            card.addView(Ui.tv(a, "解析失败", 17, t.danger, true));
            String reason = r.error == null || r.error.length() == 0 ? "未知错误" : r.error;
            TextView msg = Ui.tv(a, "JM" + r.id + "：" + reason, 14, t.text2, false);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mp.topMargin = Ui.dp(a, 8);
            card.addView(msg, mp);
            TextView hint = Ui.tv(a, "请检查网络或本子码后重新解析", 13, t.text2, false);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hp.topMargin = Ui.dp(a, 10);
            card.addView(hint, hp);
            singleBox.addView(card);
            return;
        }

        final Album album = r.album;
        LinearLayout top = Ui.row(a);
        top.setGravity(Gravity.TOP);

        FrameLayout coverBox = new FrameLayout(a);
        coverBox.setBackground(Ui.bg(t.dark ? 0xFF232730 : 0xFFDDE3EC, 12, a));
        coverBox.setClipToOutline(true);
        final ImageView cover = new ImageView(a);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverBox.addView(cover, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        final TextView coverHint = Ui.tv(a, "封面加载中…", 12, t.text2, false);
        coverHint.setGravity(Gravity.CENTER);
        coverBox.addView(coverHint, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        top.addView(coverBox, new LinearLayout.LayoutParams(Ui.dp(a, 112), Ui.dp(a, 150)));

        LinearLayout info = Ui.col(a);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoLp.leftMargin = Ui.dp(a, 14);
        top.addView(info, infoLp);

        info.addView(Ui.tv(a, "解析完成", 12, t.accent, true));

        String name = album.name == null ? "" : album.name.trim();
        if (name.length() == 0) name = "JM" + r.id;
        TextView title = Ui.tv(a, name, 17, t.text, true);
        title.setMaxLines(3);
        title.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = Ui.dp(a, 4);
        info.addView(title, tlp);

        String author = album.author == null ? "" : album.author.trim();
        if (author.length() > 0) {
            TextView authorView = Ui.tv(a, "作者：" + author, 13, t.text2, false);
            authorView.setSingleLine(true);
            authorView.setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = Ui.dp(a, 6);
            info.addView(authorView, alp);
        }

        String desc = album.description == null ? "" : album.description.trim();
        boolean hasDesc = desc.length() > 0;
        TextView descView = Ui.tv(a,
                hasDesc ? desc : "暂无简介：接口未返回该本子的简介信息",
                13.5f, hasDesc ? t.text2 : t.text, false);
        descView.setLineSpacing(Ui.dp(a, 1), 1f);
        descView.setMaxLines(hasDesc ? 6 : 2);
        descView.setEllipsize(TextUtils.TruncateAt.END);
        if (!hasDesc) {
            descView.setBackground(Ui.bg(t.pill, 10, a));
            descView.setPadding(Ui.dp(a, 8), Ui.dp(a, 6), Ui.dp(a, 8), Ui.dp(a, 6));
        }
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(a, 8);
        info.addView(descView, dlp);

        card.addView(top);

        singleStatus = Ui.tv(a, "解析完成 · 待下载", 13.5f, t.text2, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(a, 14);
        card.addView(singleStatus, slp);

        singleAction = Ui.button(a, "下载", 16, 0xFFFFFFFF, t.accent, 26, 48);
        LinearLayout.LayoutParams alp = (LinearLayout.LayoutParams) singleAction.getLayoutParams();
        alp.topMargin = Ui.dp(a, 12);
        singleAction.setLayoutParams(alp);
        Ui.press(singleAction);
        Ui.click(singleAction, new Runnable() {
            @Override
            public void run() {
                downloadSingle();
            }
        });
        card.addView(singleAction);

        singleBox.addView(card);
        loadSingleCover(album, cover, coverHint);
        syncDownloadStatuses();
    }

    /** 多本流程：展示全部结果列表（默认全选），仅下载被勾选的本子。 */
    private void renderMulti(final List<Result> snapshot) {
        singleMode = false;
        multiMode = true;
        multiBox.setVisibility(View.VISIBLE);
        Theme t = Ctx.theme();

        int okCount = 0;
        for (Result r : snapshot) {
            if (r.album != null) {
                okCount++;
                r.checked = true;
            }
        }

        LinearLayout head = Ui.row(a);
        String headText = "解析完成 · 共 " + okCount + " 本可下载"
                + (snapshot.size() > okCount ? "，" + (snapshot.size() - okCount) + " 本解析失败" : "");
        TextView h = Ui.tv(a, headText, 15, t.text, true);
        head.addView(h, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (okCount > 0) {
            multiSelectToggle = Ui.tv(a, "取消全选", 14, t.accent, true);
            multiSelectToggle.setPadding(Ui.dp(a, 8), Ui.dp(a, 4), Ui.dp(a, 4), Ui.dp(a, 4));
            Ui.click(multiSelectToggle, new Runnable() {
                @Override
                public void run() {
                    toggleAll(snapshot);
                }
            });
            head.addView(multiSelectToggle);
        }
        multiBox.addView(head);

        LinearLayout listCard = Ui.col(a);
        listCard.setBackground(Ui.bg(t.card, 18, a));
        LinearLayout.LayoutParams lclp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lclp.topMargin = Ui.dp(a, 10);
        multiBox.addView(listCard, lclp);

        boolean first = true;
        for (final Result r : snapshot) {
            if (!first) listCard.addView(Ui.divider(a));
            first = false;
            LinearLayout row = Ui.row(a);
            row.setPadding(Ui.dp(a, 12), Ui.dp(a, 11), Ui.dp(a, 14), Ui.dp(a, 11));
            if (r.album != null) {
                final CheckBox cb = new CheckBox(a);
                cb.setChecked(r.checked);
                cb.setPadding(0, 0, 0, 0);
                try {
                    cb.setButtonTintList(ColorStateList.valueOf(t.accent));
                } catch (Throwable ignored) {
                }
                cb.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                    @Override
                    public void onCheckedChanged(CompoundButton b, boolean isChecked) {
                        r.checked = isChecked;
                        updateMultiSummary();
                    }
                });
                r.checkBox = cb;
                row.addView(cb, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

                LinearLayout col = Ui.col(a);
                LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                clp.leftMargin = Ui.dp(a, 4);
                row.addView(col, clp);
                String name = r.album.name == null ? "" : r.album.name.trim();
                if (name.length() == 0) name = "JM" + r.id;
                TextView title = Ui.tv(a, name, 15, t.text, false);
                title.setSingleLine(true);
                title.setEllipsize(TextUtils.TruncateAt.END);
                col.addView(title);
                r.multiStatus = Ui.tv(a, "解析完成 · 待下载", 12.5f, t.text2, false);
                LinearLayout.LayoutParams mslp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mslp.topMargin = Ui.dp(a, 3);
                col.addView(r.multiStatus, mslp);
                Ui.click(row, new Runnable() {
                    @Override
                    public void run() {
                        cb.setChecked(!cb.isChecked());
                    }
                });
            } else {
                LinearLayout col = Ui.col(a);
                col.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                col.addView(Ui.tv(a, "JM" + r.id + "（解析失败）", 15, t.text, true));
                String reason = r.error == null || r.error.length() == 0 ? "未知错误" : r.error;
                TextView msg = Ui.tv(a, "解析失败：" + reason, 12.5f, t.danger, false);
                LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                mlp.topMargin = Ui.dp(a, 3);
                col.addView(msg, mlp);
                row.addView(col);
            }
            listCard.addView(row);
        }

        multiSummary = Ui.tv(a, "", 13, t.text2, false);
        LinearLayout.LayoutParams smlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        smlp.topMargin = Ui.dp(a, 10);
        multiBox.addView(multiSummary, smlp);

        if (okCount > 0) {
            multiDownloadBtn = Ui.button(a, "下载所选（" + okCount + "）", 16, 0xFFFFFFFF, t.accent, 26, 48);
            LinearLayout.LayoutParams blp = (LinearLayout.LayoutParams) multiDownloadBtn.getLayoutParams();
            blp.topMargin = Ui.dp(a, 10);
            multiDownloadBtn.setLayoutParams(blp);
            Ui.press(multiDownloadBtn);
            Ui.click(multiDownloadBtn, new Runnable() {
                @Override
                public void run() {
                    downloadSelected();
                }
            });
            multiBox.addView(multiDownloadBtn);
        }
        updateMultiSummary();
    }

    // ==================== 下载确认 ====================

    /** 单本：用户点击「下载」后加入下载队列并开始下载。 */
    private void downloadSingle() {
        Result r = singleResult;
        if (r == null || r.album == null) return;
        Album album = r.album;
        DownloadEngine eng = DownloadEngine.get();
        ComicTask t = eng.findByAlbum(album.id);
        if (t != null && t.state == ComicTask.ST_DONE) {
            a.toast("该本子已下载完成");
            syncDownloadStatuses();
            return;
        }
        if (t == null) {
            t = eng.add(album);
        }
        eng.start(t);
        DownloadService.start(a);
        syncDownloadStatuses();
    }

    /** 多本：仅下载被勾选的本子。 */
    private void downloadSelected() {
        List<Result> selected = new ArrayList<Result>();
        for (Result r : results) {
            if (r.album != null && r.checked) selected.add(r);
        }
        if (selected.isEmpty()) {
            a.toast("请先勾选要下载的本子");
            return;
        }
        DownloadEngine eng = DownloadEngine.get();
        int started = 0;
        int alreadyDone = 0;
        for (Result r : selected) {
            ComicTask t = eng.findByAlbum(r.album.id);
            if (t != null && t.state == ComicTask.ST_DONE) {
                alreadyDone++;
                continue;
            }
            if (t == null) {
                t = eng.add(r.album);
            }
            eng.start(t);
            started++;
        }
        if (started > 0) {
            DownloadService.start(a);
            a.toast("已开始下载 " + started + " 本");
        } else if (alreadyDone > 0) {
            a.toast("所选本子均已下载完成");
        }
        syncDownloadStatuses();
    }

    private void toggleAll(List<Result> snapshot) {
        boolean all = true;
        for (Result r : snapshot) {
            if (r.album == null) continue;
            if (!r.checked) {
                all = false;
                break;
            }
        }
        boolean target = !all;
        for (Result r : snapshot) {
            if (r.album == null) continue;
            r.checked = target;
            if (r.checkBox != null) r.checkBox.setChecked(target);
        }
        updateMultiSummary();
    }

    // ==================== 状态同步 ====================

    /** 下载任务状态变化时由主界面转发调用（主线程）。 */
    public void onDownloadChanged() {
        if (!singleMode && !multiMode) return;
        syncDownloadStatuses();
    }

    private void updateMultiSummary() {
        if (!multiMode) return;
        DownloadEngine eng = DownloadEngine.get();
        int totalOk = 0;
        int sel = 0;
        int running = 0;
        int done = 0;
        int failed = 0;
        int idle = 0;
        for (Result r : results) {
            if (r.album == null) continue;
            totalOk++;
            if (r.checked) sel++;
            ComicTask t = eng.findByAlbum(r.album.id);
            if (t == null) idle++;
            else if (t.state == ComicTask.ST_DONE) done++;
            else if (t.state == ComicTask.ST_ERROR) failed++;
            else if (t.state == ComicTask.ST_RUNNING || t.state == ComicTask.ST_QUEUED) running++;
            else idle++;
        }
        if (multiDownloadBtn != null) {
            boolean can = sel > 0;
            String label = "下载所选（" + sel + "）";
            if (!multiDownloadBtn.getText().toString().equals(label)) {
                multiDownloadBtn.setText(label);
            }
            multiDownloadBtn.setEnabled(can);
            stylePrimary(multiDownloadBtn, can);
        }
        if (multiSelectToggle != null) {
            multiSelectToggle.setText(sel >= totalOk && totalOk > 0 ? "取消全选" : "全选");
        }
        if (multiSummary != null) {
            if (running == 0 && done == 0 && failed == 0) {
                multiSummary.setText("解析完成 · 已选 " + sel + " / " + totalOk + " 本，等待确认下载");
            } else {
                multiSummary.setText("下载中 " + running + " · 下载完成 " + done + " · 下载失败 " + failed
                        + (idle > 0 ? " · 未开始 " + idle : ""));
            }
        }
    }

    private void syncDownloadStatuses() {
        if (results.isEmpty()) return;
        DownloadEngine eng = DownloadEngine.get();
        Theme t = Ctx.theme();
        for (Result r : results) {
            if (r.album == null) continue;
            ComicTask task = eng.findByAlbum(r.album.id);
            if (r.multiStatus != null) {
                String text = downloadStatusText(task);
                if (!r.multiStatus.getText().toString().equals(text)) r.multiStatus.setText(text);
                r.multiStatus.setTextColor(statusColor(task, t));
            }
            if (singleMode && singleResult == r && singleStatus != null) {
                String text = downloadStatusText(task);
                if (!singleStatus.getText().toString().equals(text)) singleStatus.setText(text);
                singleStatus.setTextColor(statusColor(task, t));
            }
        }
        if (singleMode && singleResult != null && singleResult.album != null && singleAction != null) {
            ComicTask task = eng.findByAlbum(singleResult.album.id);
            String label = "下载";
            boolean enabled = true;
            if (task != null) {
                if (task.state == ComicTask.ST_DONE) {
                    label = "下载完成";
                    enabled = false;
                } else if (task.state == ComicTask.ST_RUNNING || task.state == ComicTask.ST_QUEUED) {
                    label = "下载中…";
                    enabled = false;
                } else if (task.state == ComicTask.ST_PAUSED) {
                    label = "继续下载";
                } else if (task.state == ComicTask.ST_ERROR) {
                    label = "重试下载";
                }
            }
            if (!singleAction.getText().toString().equals(label)) singleAction.setText(label);
            singleAction.setEnabled(enabled);
            stylePrimary(singleAction, enabled);
        }
        if (multiMode) updateMultiSummary();
    }

    private static String downloadStatusText(ComicTask task) {
        if (task == null) return "解析完成 · 待下载";
        int done = task.donePages;
        int total = Math.max(task.totalPages, done);
        int pct = total > 0 ? (int) (done * 100L / total) : 0;
        switch (task.state) {
            case ComicTask.ST_QUEUED:
                return "下载中 · 排队等待";
            case ComicTask.ST_RUNNING:
                return total > 0
                        ? ("下载中 · " + done + "/" + total + " 页 · " + pct + "%")
                        : "下载中 · 准备中";
            case ComicTask.ST_DONE:
                return "下载完成 · " + total + " 页";
            case ComicTask.ST_ERROR:
                return "下载失败：" + (task.error == null || task.error.length() == 0 ? "未知错误" : task.error);
            case ComicTask.ST_PAUSED:
                return "已暂停 · " + done + "/" + total + " 页";
            default:
                return "解析完成 · 待下载";
        }
    }

    private static int statusColor(ComicTask task, Theme t) {
        if (task == null) return t.text2;
        if (task.state == ComicTask.ST_DONE) return t.accent;
        if (task.state == ComicTask.ST_ERROR) return t.danger;
        if (task.state == ComicTask.ST_RUNNING || task.state == ComicTask.ST_QUEUED) return t.accent;
        return t.text2;
    }

    // ==================== 封面加载 ====================

    private void loadSingleCover(final Album album, final ImageView iv, final TextView hint) {
        final long token = ++coverToken;
        coverPool.submit(new Runnable() {
            @Override
            public void run() {
                Bitmap bm = null;
                try {
                    if (album.chapters != null && !album.chapters.isEmpty()) {
                        Chapter c = JmClient.get().getChapter(album.chapters.get(0).id);
                        if (c.images != null && !c.images.isEmpty()) {
                            String imgName = c.images.get(0);
                            byte[] data = JmClient.get().image(c, imgName, null);
                            String sid = JmClient.get().scrambleIdFor(c.id, album.id);
                            bm = ImageCodec.decode(data, c.id, imgName, sid);
                            if (bm != null) {
                                Bitmap scaled = ImageCodec.scaled(bm, Math.max(280, Ui.dp(a, 130)));
                                if (scaled != null) bm = scaled;
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logs.w("parse", "封面加载失败: " + t.getMessage());
                }
                final Bitmap result = bm;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (token != coverToken) {
                            if (result != null && !result.isRecycled()) result.recycle();
                            return;
                        }
                        if (result != null) {
                            iv.setImageBitmap(result);
                            hint.setVisibility(View.GONE);
                        } else {
                            hint.setText("暂无封面");
                        }
                    }
                });
            }
        });
    }
}
