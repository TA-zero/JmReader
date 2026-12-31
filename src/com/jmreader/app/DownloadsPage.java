package com.jmreader.app;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** 下载页。 */
public class DownloadsPage {
    private final MainActivity a;
    private final LinearLayout page;
    private final ScrollView scroll;
    private final LinearLayout list;
    private final java.util.Map<String, Holder> holders = new java.util.HashMap<String, Holder>();
    private final java.util.LinkedHashSet<String> selected = new java.util.LinkedHashSet<String>();
    private FrameLayout wrap;
    private LinearLayout actionBar;
    private TextView actionLabel;
    private String signature = "";

    private static class Holder {
        ComicTask task;
        TextView name;
        TextView stat;
        TextView speed;
        TextView open;
        ProgressView bar;
        LinearLayout card;
    }

    public DownloadsPage(MainActivity activity) {
        this.a = activity;
        Theme t = Ctx.theme();

        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        page = Ui.col(activity);
        page.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 44), Ui.dp(activity, 20), Ui.dp(activity, 92));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        page.addView(Ui.tv(activity, "下载", 28, t.text, true));

        LinearLayout toolbar = Ui.row(activity);
        toolbar.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.topMargin = Ui.dp(activity, 26);
        tbLp.bottomMargin = Ui.dp(activity, 20);
        page.addView(toolbar, tbLp);

        LinearLayout pause = toolButton("全部暂停", IconView.PAUSE, t.accent, 1f);
        Ui.press(pause);
        Ui.click(pause, new Runnable() {
            @Override
            public void run() {
                DownloadEngine.get().pauseAll();
            }
        });
        LinearLayout resume = toolButton("全部开始", IconView.PLAY, t.accent, 1f);
        Ui.press(resume);
        Ui.click(resume, new Runnable() {
            @Override
            public void run() {
                DownloadEngine.get().resumeAll();
            }
        });
        LinearLayout removeAll = toolButton("删除全部", IconView.TRASH, t.danger, 1f);
        Ui.press(removeAll);
        Ui.click(removeAll, new Runnable() {
            @Override
            public void run() {
                confirmRemoveAll();
            }
        });
        toolbar.addView(pause, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        toolbar.addView(resume, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        toolbar.addView(removeAll, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        list = Ui.col(activity);
        page.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        wrap = new FrameLayout(activity);
        wrap.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        actionBar = Ui.row(activity);
        actionBar.setGravity(Gravity.CENTER);
        final TextView delBtn = Ui.button(activity, "删除所选（0）", 15, 0xFFFFFFFF,
                0xFFE5484D, 26, 46);
        delBtn.setPadding(Ui.dp(activity, 22), 0, Ui.dp(activity, 22), 0);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(activity, 46));
        actionBar.addView(delBtn, dlp);
        actionLabel = delBtn;
        Ui.press(delBtn);
        Ui.click(delBtn, new Runnable() {
            @Override
            public void run() {
                confirmRemoveSelected();
            }
        });
        FrameLayout.LayoutParams alp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        alp.bottomMargin = Ui.dp(activity, 22);
        wrap.addView(actionBar, alp);
        actionBar.setVisibility(View.GONE);
        refresh();
    }

    private void toggleSelected(String localId) {
        if (!selected.remove(localId)) selected.add(localId);
        Theme t = Ctx.theme();
        for (java.util.Map.Entry<String, Holder> e : holders.entrySet()) {
            Holder h = e.getValue();
            if (h.card == null) continue;
            if (selected.contains(e.getKey())) {
                h.card.setBackground(Ui.stroke(t.card, 18, 2.5f, t.accent, a));
            } else {
                h.card.setBackground(Ui.bg(t.card, 18, a));
            }
        }
        updateActionBar();
    }

    private void updateActionBar() {
        if (actionBar == null || actionLabel == null) return;
        if (selected.isEmpty()) {
            actionBar.setVisibility(View.GONE);
        } else {
            actionBar.setVisibility(View.VISIBLE);
            actionLabel.setText("删除所选（" + selected.size() + "）");
        }
    }

    private void confirmRemoveSelected() {
        final List<ComicTask> targets = new java.util.ArrayList<ComicTask>();
        for (ComicTask task : DownloadEngine.get().tasks()) {
            if (selected.contains(task.localId)) targets.add(task);
        }
        if (targets.isEmpty()) return;
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "删除任务", "将处理选中的 " + targets.size() + " 条任务，请选择处理方式");
        LinearLayout acts = Ui.col(a);
        TextView cancel = actionText("取消", Ctx.theme().accent);
        TextView record = actionText("仅删除记录", Ctx.theme().accent);
        TextView files = actionText("删除记录和本地文件", Ctx.theme().danger);
        Ui.click(cancel, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        });
        Ui.click(record, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                for (ComicTask task : targets) DownloadEngine.get().remove(task, false);
                selected.clear();
                refresh();
                a.toast("已删除 " + targets.size() + " 条记录");
            }
        });
        Ui.click(files, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                for (ComicTask task : targets) DownloadEngine.get().remove(task, true);
                selected.clear();
                refresh();
                a.toast("已删除 " + targets.size() + " 条记录及文件");
            }
        });
        acts.addView(cancel);
        acts.addView(record);
        acts.addView(files);
        box.addView(acts);
    }

    private LinearLayout toolButton(String label, int icon, int color, float alpha) {
        LinearLayout v = Ui.row(a);
        v.setAlpha(alpha);
        IconView ic = new IconView(a).icon(icon).color(color);
        v.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 16), Ui.dp(a, 16)));
        TextView tv = Ui.tv(a, label, 15, color, icon == IconView.TRASH);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Ui.dp(a, 6);
        v.addView(tv, lp);
        return v;
    }

    public View view() {
        return wrap;
    }

    public void refresh() {
        Theme t = Ctx.theme();
        List<ComicTask> tasks = DownloadEngine.get().tasks();
        StringBuilder sb = new StringBuilder();
        for (ComicTask task : tasks) sb.append(task.localId).append(';');
        String sig = sb.toString();
        if (tasks.isEmpty()) {
            if (signature.equals("empty")) return;
            signature = "empty";
            holders.clear();
            list.removeAllViews();
            TextView empty = Ui.tv(a, "暂无下载任务，去解析页添加吧", 14, t.text2, false);
            empty.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 120));
            p.topMargin = Ui.dp(a, 20);
            list.addView(empty, p);
            updateActionBar();
            return;
        }
        if (sig.equals(signature)) {
            for (ComicTask task : tasks) {
                Holder h = holders.get(task.localId);
                if (h != null) {
                    h.task = task;
                    setTextIfChanged(h.name, task.title);
                    setTextIfChanged(h.stat, statusText(task));
                    setTextIfChanged(h.speed, footerText(task));
                    updateBar(h, task);
                }
            }
            return;
        }
        signature = sig;
        holders.clear();
        list.removeAllViews();
        for (final ComicTask task : tasks) {
            list.addView(buildCard(task));
        }
        updateActionBar();
    }

    private LinearLayout buildCard(final ComicTask task) {
        Theme t = Ctx.theme();
        LinearLayout card = Ui.col(a);
        card.setBackground(Ui.bg(t.card, 18, a));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Ui.dp(a, 14);
        card.setLayoutParams(lp);

        LinearLayout main = Ui.row(a);
        LinearLayout iconWrap = new LinearLayout(a);
        iconWrap.setGravity(Gravity.CENTER);
        iconWrap.setBackground(Ui.bg(t.dark ? 0xFF292E38 : 0xFFE5E7EB, 23, a));
        IconView fileIcon = new IconView(a).icon(IconView.FILE).color(t.dark ? 0xFFF1F3F5 : 0xFF22262B);
        iconWrap.addView(fileIcon, new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));
        main.addView(iconWrap, new LinearLayout.LayoutParams(Ui.dp(a, 46), Ui.dp(a, 46)));

        LinearLayout info = Ui.col(a);
        final TextView name = Ui.tv(a, task.title, 17, t.text, false);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(name);
        TextView stat = Ui.tv(a, statusText(task), 14, t.text2, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(a, 4);
        info.addView(stat, slp);
        LinearLayout.LayoutParams infoLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        infoLp.leftMargin = Ui.dp(a, 14);
        infoLp.rightMargin = Ui.dp(a, 10);
        main.addView(info, infoLp);

        IconView open = new IconView(a).icon(IconView.OPEN).color(t.accent);
        main.addView(open, new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));
        Ui.click(open, new Runnable() {
            @Override
            public void run() {
                a.openTaskFolder(task);
            }
        });
        card.addView(main);

        ProgressView bar = new ProgressView(a);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 6));
        blp.topMargin = Ui.dp(a, 14);
        card.addView(bar, blp);

        LinearLayout footer = Ui.row(a);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = Ui.dp(a, 16);
        card.addView(footer, flp);

        TextView speed = Ui.tv(a, footerText(task), 14, t.text2, false);
        footer.addView(speed, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout del = Ui.row(a);
        IconView trash = new IconView(a).icon(IconView.TRASH).color(t.danger);
        del.addView(trash, new LinearLayout.LayoutParams(Ui.dp(a, 15), Ui.dp(a, 15)));
        TextView delText = Ui.tv(a, "删除", 14, t.danger, false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.leftMargin = Ui.dp(a, 5);
        del.addView(delText, dlp);
        Ui.click(del, new Runnable() {
            @Override
            public void run() {
                confirmRemove(task);
            }
        });
        footer.addView(del);

        Holder holder = new Holder();
        holder.task = task;
        holder.name = name;
        holder.stat = stat;
        holder.speed = speed;
        holder.bar = bar;
        holders.put(task.localId, holder);
        updateBar(holder, task);

        holder.card = card;
        Ui.click(card, new Runnable() {
            @Override
            public void run() {
                if (!selected.isEmpty()) {
                    toggleSelected(task.localId);
                    return;
                }
                if (task.state == ComicTask.ST_DONE) {
                    a.openReader(task);
                } else if (task.state == ComicTask.ST_ERROR || task.state == ComicTask.ST_PAUSED) {
                    DownloadEngine.get().start(task);
                }
            }
        });
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                toggleSelected(task.localId);
                return true;
            }
        });
        if (selected.contains(task.localId)) {
            card.setBackground(Ui.stroke(t.card, 18, 2.5f, t.accent, a));
        }
        return card;
    }

    private static void setTextIfChanged(TextView v, String text) {
        if (!v.getText().toString().equals(text)) v.setText(text);
    }

    private void updateBar(Holder h, ComicTask task) {
        int total = Math.max(task.totalPages, task.donePages);
        if (task.state == ComicTask.ST_RUNNING && total <= 0) {
            h.bar.setIndeterminate(true);
            h.bar.setProgress(0);
        } else {
            h.bar.setIndeterminate(false);
            if (task.state == ComicTask.ST_DONE) {
                h.bar.setProgress(1f);
            } else if (total > 0) {
                h.bar.setProgress((float) task.donePages / total);
            } else {
                h.bar.setProgress(0);
            }
        }
    }

    private String statusText(ComicTask task) {
        int done = task.donePages;
        int total = Math.max(task.totalPages, done);
        switch (task.state) {
            case ComicTask.ST_DONE:
                String dir = task.dirName == null ? "" : task.dirName;
                if (dir.startsWith(".")) dir = dir.substring(1);
                return "已完成 · " + total + " 页 · 「" + dir + "」";
            case ComicTask.ST_RUNNING:
                return "下载中 · " + done + "/" + total + " 页 · " + pct(done, total) + "%";
            case ComicTask.ST_PAUSED:
                return "已暂停 · " + done + "/" + total + " 页";
            case ComicTask.ST_ERROR:
                return "下载失败 · " + task.error;
            default:
                return "等待中 · " + done + "/" + total + " 页";
        }
    }

    private String footerText(ComicTask task) {
        if (task.state == ComicTask.ST_RUNNING && task.speed > 0) {
            return Fmt.speed(task.speed) + " · " + Fmt.size(task.bytes);
        }
        return Fmt.size(task.bytes);
    }

    private static int pct(int done, int total) {
        if (total <= 0) return 0;
        return (int) (done * 100L / total);
    }

    private void confirmRemove(final ComicTask task) {
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "删除任务", "「" + task.title + "」要如何处理？");
        LinearLayout actions = Ui.col(a);
        TextView cancel = actionText("取消", Ctx.theme().accent);
        TextView record = actionText("仅删除记录", Ctx.theme().accent);
        TextView files = actionText("删除记录和本地文件", Ctx.theme().danger);
        Ui.click(cancel, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        });
        Ui.click(record, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                DownloadEngine.get().remove(task, false);
                refresh();
            }
        });
        Ui.click(files, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                DownloadEngine.get().remove(task, true);
                refresh();
                a.toast("已删除：" + task.title);
            }
        });
        actions.addView(cancel);
        actions.addView(record);
        actions.addView(files);
        box.addView(actions);
    }

    private void confirmRemoveAll() {
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "删除全部", "将删除下载列表中的全部任务，请选择处理方式");
        LinearLayout actions = Ui.col(a);
        TextView cancel = actionText("取消", Ctx.theme().accent);
        TextView record = actionText("仅删除全部记录", Ctx.theme().accent);
        TextView files = actionText("删除记录和全部文件", Ctx.theme().danger);
        Ui.click(cancel, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        });
        Ui.click(record, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                List<ComicTask> tasks = DownloadEngine.get().tasks();
                for (ComicTask t : tasks) DownloadEngine.get().remove(t, false);
                refresh();
            }
        });
        Ui.click(files, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                List<ComicTask> tasks = DownloadEngine.get().tasks();
                for (ComicTask t : tasks) DownloadEngine.get().remove(t, true);
                refresh();
                a.toast("已删除全部任务");
            }
        });
        actions.addView(cancel);
        actions.addView(record);
        actions.addView(files);
        box.addView(actions);
    }

    private TextView actionText(String label, int color) {
        TextView v = Ui.tv(a, label, 16, color, true);
        v.setGravity(Gravity.END);
        v.setPadding(0, Ui.dp(a, 12), 0, Ui.dp(a, 12));
        return v;
    }
}
