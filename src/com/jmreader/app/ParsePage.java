package com.jmreader.app;

import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** 解析页。 */
public class ParsePage {
    private final MainActivity a;
    private final LinearLayout page;
    private final ScrollView scroll;
    private final EditText input;
    private final TextView status;
    private final ProgressView progress;
    private final TextView button;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler ui = new Handler(Looper.getMainLooper());

    private final AtomicInteger done = new AtomicInteger(0);
    private final AtomicInteger ok = new AtomicInteger(0);
    private final AtomicInteger fail = new AtomicInteger(0);
    private int total = 0;
    private long parseStart = 0;
    private boolean parsing = false;
    private int generation = 0;
    private volatile boolean cancelRequested = false;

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
        inputCard.setMinimumHeight(Ui.dp(activity, 108));
        page.addView(inputCard, icLp);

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

    public ScrollView view() {
        return scroll;
    }

    public String currentText() {
        return input.getText().toString();
    }

    public void setText(String s) {
        input.setText(s);
    }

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
        parsing = true;
        cancelRequested = false;
        final int gen = ++generation;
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
                    try {
                        final Album album = JmClient.get().getAlbum(id);
                        if (cancelRequested || run != generation) {
                            oneFinished(run);
                            return;
                        }
                        ComicTask existing = DownloadEngine.get().findByAlbum(album.id);
                        if (existing != null) {
                            a.toast("已在下载列表：" + existing.title);
                            if (existing.state == ComicTask.ST_PAUSED) {
                                DownloadEngine.get().start(existing);
                            }
                        } else {
                            ComicTask task = DownloadEngine.get().add(album);
                            DownloadEngine.get().start(task);
                            ok.incrementAndGet();
                            a.toast("解析成功：" + album.name);
                            DownloadService.start(a);
                        }
                    } catch (Exception e) {
                        if (!cancelRequested && run == generation) {
                            fail.incrementAndGet();
                            a.toast("解析失败：" + id + "（" + JmClient.get().friendly(e) + "）");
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
            }
        });
    }

    private void styleStop() {
        Theme t = Ctx.theme();
        button.setBackground(Ui.bg(t.danger, 26, a));
        button.setTextColor(0xFFFFFFFF);
    }
}
