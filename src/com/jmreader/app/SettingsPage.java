package com.jmreader.app;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** 设置页。 */
public class SettingsPage {
    private final MainActivity a;
    private final LinearLayout page;
    private final ScrollView scroll;
    private TextView threadsDesc;
    private TextView dirDesc;
    private TextView maxDesc;
    private TextView speedDesc;
    private TextView retryDesc;
    private TextView themeDesc;
    private TextView lockDesc;
    private TextView defaultDesc;
    private TextView clickDetailDesc;
    private TextView progressDesc;

    public SettingsPage(MainActivity activity) {
        this.a = activity;
        Theme t = Ctx.theme();

        scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        page = Ui.col(activity);
        page.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 44), Ui.dp(activity, 20), Ui.dp(activity, 92));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        page.addView(Ui.tv(activity, "设置", 28, t.text, true));

        group("下载");
        threadsDesc = addCard(IconView.SLIDERS, "并发下载数", "并发下载数 " + Cfg.threads() + "（默认 16，最高 64，实际生效）",
                null, new Runnable() {
                    @Override
                    public void run() {
                        openThreads();
                    }
                });
        addSwitchCard(IconView.REFRESH, "自动选择高速线路",
                "自动测速解析与图片线路，并让多线程分散到不同高速线路下载",
                Cfg.autoDomain(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.autoDomain(checked);
                        if (checked) JmClient.get().refreshDomains();
                    }
                });
        dirDesc = addCard(IconView.FOLDER, "下载保存目录", dirSummary(), null, new Runnable() {
            @Override
            public void run() {
                a.pickFolder();
            }
        });
        maxDesc = addCard(IconView.LAYERS, "最大同时下载任务数",
                "同时下载 " + Cfg.maxTasks() + " 个任务（限制后台并发，避免设备压力过大）",
                null, new Runnable() {
                    @Override
                    public void run() {
                        openMaxTasks();
                    }
                });
        speedDesc = addCard(IconView.GEAR, "下载速度限制", speedSummary(), null, new Runnable() {
            @Override
            public void run() {
                openSpeed();
            }
        });
        retryDesc = addCard(IconView.REFRESH, "失败自动重试", retrySummary(), null, new Runnable() {
            @Override
            public void run() {
                openRetry();
            }
        });
        addSwitchCard(IconView.WAKE, "锁屏后保持下载",
                "开启后下载时获取唤醒锁维持网络，并可加入电池优化白名单",
                Cfg.wakelock(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.wakelock(checked);
                        if (checked) a.requestIgnoreBattery();
                    }
                });
        addSwitchCard(IconView.BELL, "通知栏下载进度",
                "完整通知：进度条 + 下载速度",
                Cfg.notifyBar(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.notifyBar(checked);
                        if (checked) a.ensureNotificationPermission(true);
                    }
                });
        addSwitchCard(IconView.BAN, "禁止媒体扫描",
                "阻止相册或其他媒体工具扫描已下载的漫画图片",
                Cfg.noMedia(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.noMedia(checked);
                    }
                });
        addSwitchCard(IconView.TRASH, "完成后自动删除下载记录",
                "下载完成的漫画自动从下载列表移除，本地文件与阅读页不受影响",
                Cfg.autoDelRecord(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.autoDelRecord(checked);
                    }
                });
        addSwitchCard(IconView.DOWNLOAD, "下载前询问",
                "解析出结果后先弹出确认框，关闭后解析完成即静默开始下载",
                Cfg.askDownload(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.askDownload(checked);
                    }
                });

        group("阅读");
        clickDetailDesc = addCard(IconView.OPEN, "点击漫画时",
                Cfg.clickDetail() ? "先进入详细页" : "直接开始阅读",
                null, new Runnable() {
                    @Override
                    public void run() {
                        openClickDetail();
                    }
                });
        addCard(IconView.BOOK, "阅读设置", "屏幕方向、阅读方向、缩放、页面间隔与亮度等",
                null, new Runnable() {
                    @Override
                    public void run() {
                        ReadingDialog.show(a.modal(), a.subModal(), null);
                    }
                });
        addSwitchCard(IconView.BOOK, "保存阅读进度",
                "记住每本漫画看到第几页，下次打开自动接着看",
                Cfg.keepProgress(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.keepProgress(checked);
                        a.toast(checked ? "已开启保存阅读进度" : "已关闭保存阅读进度");
                    }
                });
        progressDesc = addCard(IconView.TRASH, "重置阅读进度", progressSummary(), null, new Runnable() {
            @Override
            public void run() {
                resetProgress();
            }
        });

        group("外观");
        themeDesc = addCard(IconView.PALETTE, "主题与外观", themeSummary(), null, new Runnable() {
            @Override
            public void run() {
                openTheme();
            }
        });

        group("通用");
        defaultDesc = addCard(IconView.LAYERS, "默认进入页面", "冷启动后自动打开的页面：" + tabName(Cfg.defaultTab()),
                null, new Runnable() {
                    @Override
                    public void run() {
                        openDefaultTab();
                    }
                });
        addCard(IconView.SLIDERS, "底栏调整", "长按拖动调整底栏页面的先后顺序",
                null, new Runnable() {
                    @Override
                    public void run() {
                        openNavOrder();
                    }
                });
        lockDesc = addCard(IconView.FILE, "应用锁",
                Cfg.lockPin().length() == 4 ? "已开启，进入软件需输入四位数字密码" : "未开启，点击设置四位数字密码",
                null, new Runnable() {
                    @Override
                    public void run() {
                        openLock();
                    }
                });
        addSwitchCard(IconView.BAN, "防止截屏",
                "禁止截屏与录屏，并让最近任务卡片显示为纯色",
                Cfg.noShot(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.noShot(checked);
                        a.applySecureFlag();
                    }
                });
        addCard(IconView.LOG, "导出日志", "导出崩溃日志与应用信息，便于排查问题",
                null, new Runnable() {
                    @Override
                    public void run() {
                        exportLog();
                    }
                });
        addCard(IconView.TRASH, "清除缓存", "清除应用内日志记录与临时缓存，不会删除已下载漫画和已导出的日志",
                null, new Runnable() {
                    @Override
                    public void run() {
                        clearCache();
                    }
                });

        group("推荐");
        addSwitchCard(IconView.HEART, "推荐缓存", "每日/每周推荐按天与周缓存，过期后进入推荐页重新缓存",
                Cfg.recCache(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.recCache(checked);
                        if (!checked) LocalCache.clearAll();
                        a.toast(checked ? "已开启推荐缓存" : "已关闭推荐缓存并清理缓存");
                    }
                });
        addSwitchCard(IconView.REFRESH, "推荐自动刷新", "进入推荐页自动解析；关闭后仅有缓存时展示，可手动刷新",
                Cfg.recAutoRefresh(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.recAutoRefresh(checked);
                        a.toast(checked ? "已开启推荐自动刷新" : "已关闭推荐自动刷新，可在推荐页右上角手动刷新");
                    }
                });

        group("关于");
        addCard(IconView.INFO, "关于禁漫阁", "版本信息、支持平台与技术说明",
                null, new Runnable() {
                    @Override
                    public void run() {
                        showAbout();
                    }
                });
        addCard(IconView.HEART, "支持开发", "微信扫码捐赠，支持项目持续维护",
                null, new Runnable() {
                    @Override
                    public void run() {
                        showDonate();
                    }
                });

        group("更新");
        addCard(IconView.REFRESH, "检查更新", "从 GitHub Releases 获取最新版本，内置下载并安装",
                null, new Runnable() {
                    @Override
                    public void run() {
                        a.checkUpdate(true);
                    }
                });
        addSwitchCard(IconView.BELL, "自动检测更新", "每天首次进入软件时自动检测一次",
                Cfg.autoUpdate(), new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.autoUpdate(checked);
                        a.toast(checked ? "已开启自动检测更新" : "已关闭自动检测更新");
                    }
                });
    }

    private static String tabName(int index) {
        switch (index) {
            case 1: return "下载";
            case 2: return "阅读";
            case 3: return "设置";
            case 4: return "推荐";
            default: return "解析";
        }
    }

    private void openDefaultTab() {
        final String[] names = {"解析", "下载", "阅读", "设置", "推荐"};
        Dialogs.choice(a.modal(), "默认进入页面", "冷启动后自动打开的页面",
                names, Cfg.defaultTab(), new Dialogs.Choice() {
                    @Override
                    public void onChoice(int index) {
                        Cfg.defaultTab(index);
                        if (defaultDesc != null) {
                            defaultDesc.setText("冷启动后自动打开的页面：" + names[index]);
                        }
                        a.toast("默认进入：" + names[index]);
                    }
                });
    }

    private static String navName(String id) {
        if ("parse".equals(id)) return "解析";
        if ("download".equals(id)) return "下载";
        if ("library".equals(id)) return "阅读";
        if ("settings".equals(id)) return "设置";
        if ("recommend".equals(id)) return "推荐";
        return null;
    }

    private void openNavOrder() {
        final Theme t = Ctx.theme();
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "底栏调整", "长按条目并上下拖动，松手后点击保存");
        final LinearLayout listBox = Ui.col(a);
        box.addView(listBox);

        final java.util.List<String> ids = new java.util.ArrayList<String>();
        for (String s : Cfg.navOrder().split(",")) {
            String k = s.trim();
            if (navName(k) != null && !ids.contains(k)) ids.add(k);
        }
        for (String k : new String[]{"parse", "download", "library", "settings", "recommend"}) {
            if (!ids.contains(k)) ids.add(k);
        }
        final java.util.List<String> hiddenIds = Cfg.navHidden();

        final int rowH = Ui.dp(a, 56);
        final Runnable[] render = new Runnable[1];
        final String[] dragging = new String[]{null};
        render[0] = new Runnable() {
            @Override
            public void run() {
                listBox.removeAllViews();
                for (int i = 0; i < ids.size(); i++) {
                    final String id = ids.get(i);
                    LinearLayout row = Ui.row(a);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(Ui.dp(a, 14), 0, Ui.dp(a, 14), 0);
                    row.setBackground(Ui.bg(t.dark ? 0xFF2A2F3A : 0xFFEFF1F4, 14, a));
                    TextView handle = Ui.tv(a, "≡", 20, t.text2, false);
                    row.addView(handle, new LinearLayout.LayoutParams(Ui.dp(a, 30),
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                    TextView name = Ui.tv(a, navName(id), 16, t.text, false);
                    row.addView(name, new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    // 隐藏按钮：设置页固定显示，不提供隐藏
                    if (!"settings".equals(id)) {
                        final boolean isHidden = hiddenIds.contains(id);
                        TextView hideBtn = Ui.tv(a, isHidden ? "显示" : "隐藏", 13,
                                isHidden ? t.accent : t.text2, true);
                        hideBtn.setPadding(Ui.dp(a, 10), Ui.dp(a, 6), Ui.dp(a, 10), Ui.dp(a, 6));
                        Ui.click(hideBtn, new Runnable() {
                            @Override
                            public void run() {
                                if (hiddenIds.contains(id)) hiddenIds.remove(id);
                                else hiddenIds.add(id);
                                render[0].run();
                            }
                        });
                        row.addView(hideBtn, new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.WRAP_CONTENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT));
                        if (isHidden) {
                            name.setTextColor(t.text2);
                            name.setText(navName(id) + "（已隐藏）");
                        }
                    }
                    LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(a, 48));
                    rlp.bottomMargin = Ui.dp(a, 8);
                    listBox.addView(row, rlp);
                    if (id.equals(dragging[0])) {
                        row.setAlpha(0.6f);
                        row.setBackground(Ui.stroke(t.card, 14, 2f, t.accent, a));
                    }
                    row.setOnTouchListener(new View.OnTouchListener() {
                        float downY;
                        boolean active;

                        @Override
                        public boolean onTouch(final View v, android.view.MotionEvent e) {
                            int action = e.getActionMasked();
                            if (action == android.view.MotionEvent.ACTION_DOWN) {
                                downY = e.getRawY();
                                active = false;
                                v.postDelayed(new Runnable() {
                                    @Override
                                    public void run() {
                                        active = true;
                                        dragging[0] = id;
                                        v.setAlpha(0.8f);
                                        v.setElevation(Ui.dp(a, 8));
                                    }
                                }, 240);
                                return true;
                            }
                            if (action == android.view.MotionEvent.ACTION_MOVE) {
                                if (active) v.setTranslationY(e.getRawY() - downY);
                                return true;
                            }
                            if (action == android.view.MotionEvent.ACTION_UP
                                    || action == android.view.MotionEvent.ACTION_CANCEL) {
                                if (active) {
                                    float delta = e.getRawY() - downY;
                                    int from = ids.indexOf(id);
                                    int to = Math.max(0, Math.min(ids.size() - 1,
                                            from + Math.round(delta / rowH)));
                                    if (from >= 0 && to != from) {
                                        ids.remove(from);
                                        ids.add(to, id);
                                    }
                                    v.setAlpha(1f);
                                    v.setTranslationY(0f);
                                    active = false;
                                    v.post(new Runnable() {
                                        @Override
                                        public void run() {
                                            dragging[0] = null;
                                            try {
                                                render[0].run();
                                            } catch (Throwable ignored) {
                                            }
                                        }
                                    });
                                }
                                active = false;
                                return true;
                            }
                            return false;
                        }
                    });
                }
            }
        };
        render[0].run();
        Dialogs.actions(box, "取消", "保存", new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        }, new Runnable() {
            @Override
            public void run() {
                StringBuilder sb = new StringBuilder();
                for (String id : ids) {
                    if (sb.length() > 0) sb.append(',');
                    sb.append(id);
                }
                Cfg.navOrder(sb.toString());
                Cfg.navHidden(hiddenIds);
                m.dismiss();
                a.applyNavOrder();
                a.toast("底栏已更新（隐藏 " + hiddenIds.size() + " 个页面）");
            }
        });
    }

    private void openClickDetail() {
        final String[] names = {"先进入详细页", "直接开始阅读"};
        Dialogs.choice(a.modal(), "点击漫画时", "在阅读页点击漫画后的动作",
                names, Cfg.clickDetail() ? 0 : 1, new Dialogs.Choice() {
                    @Override
                    public void onChoice(int index) {
                        Cfg.clickDetail(index == 0);
                        if (clickDetailDesc != null) clickDetailDesc.setText(names[index]);
                        a.toast(names[index]);
                    }
                });
    }

    private void openLock() {
        if (Cfg.lockPin().length() == 4) {
            Dialogs.choice(a.modal(), "应用锁", "当前已开启四位数字密码",
                    new String[]{"修改密码", "关闭应用锁"}, 0, new Dialogs.Choice() {
                        @Override
                        public void onChoice(int index) {
                            if (index == 1) {
                                Cfg.lockPin("");
                                if (lockDesc != null) lockDesc.setText("未开启，点击设置四位数字密码");
                                a.toast("应用锁已关闭");
                            } else {
                                askPin();
                            }
                        }
                    });
        } else {
            askPin();
        }
    }

    private void askPin() {
        final LinearLayout box = Dialogs.begin(a.modal(), "设置应用锁", "请输入四位数字密码");
        final EditText et = Dialogs.numberInput(a, "四位数字");
        box.addView(et);
        Dialogs.actions(box, "取消", "保存", new Runnable() {
            @Override
            public void run() {
                a.modal().dismiss();
            }
        }, new Runnable() {
            @Override
            public void run() {
                String pin = et.getText().toString().trim();
                if (pin.length() != 4) {
                    a.toast("请输入四位数字");
                    return;
                }
                Cfg.lockPin(pin);
                if (lockDesc != null) lockDesc.setText("已开启，进入软件需输入四位数字密码");
                a.modal().dismiss();
                a.toast("应用锁已开启");
            }
        });
    }

    public ScrollView view() {
        return scroll;
    }

    public void refresh() {
        if (lockDesc != null) {
            lockDesc.setText(Cfg.lockPin().length() == 4
                    ? "已开启，进入软件需输入四位数字密码" : "未开启，点击设置四位数字密码");
        }
        if (defaultDesc != null) {
            defaultDesc.setText("冷启动后自动打开的页面：" + tabName(Cfg.defaultTab()));
        }
        threadsDesc.setText("并发下载数 " + Cfg.threads() + "（默认 16，最高 64，实际生效）");
        dirDesc.setText(dirSummary());
        maxDesc.setText("同时下载 " + Cfg.maxTasks() + " 个任务（限制后台并发，避免设备压力过大）");
        speedDesc.setText(speedSummary());
        retryDesc.setText(retrySummary());
        themeDesc.setText(themeSummary());
    }

    private String dirSummary() {
        return Vault.rootLabel() + "（保存时以漫画目录名创建文件夹）";
    }

    private String speedSummary() {
        int kb = Cfg.speedKb();
        if (kb <= 0) return "不限速";
        if (kb % 1024 == 0) return (kb / 1024) + ".0 MB/s";
        return kb + " KB/s（自定义）";
    }

    private String retrySummary() {
        int n = Cfg.retry();
        return n <= 0 ? "不自动重试" : "失败后自动重试 " + n + " 次（断点续传）";
    }

    private String themeSummary() {
        int mode = Cfg.themeMode();
        String name = mode == 1 ? "浅色" : (mode == 2 ? "深色" : "跟随系统");
        return "外观模式：" + name;
    }

    private void group(String label) {
        TextView tv = Ui.tv(a, label, 13, Ctx.theme().text2, false);
        tv.setPadding(Ui.dp(a, 4), Ui.dp(a, 18), 0, Ui.dp(a, 10));
        page.addView(tv);
    }

    /** 添加可点击设置卡片，返回描述控件。 */
    private TextView addCard(int icon, String title, String desc, View right, final Runnable onClick) {
        Theme t = Ctx.theme();
        LinearLayout card = Ui.row(a);
        card.setBackground(Ui.bg(t.card, 18, a));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = Ui.dp(a, 14);
        page.addView(card, clp);

        IconView ic = new IconView(a).icon(icon).color(t.text);
        card.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));

        LinearLayout content = Ui.col(a);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.leftMargin = Ui.dp(a, 14);
        card.addView(content, cLp);
        content.addView(Ui.tv(a, title, 17, t.text, false));
        TextView d = Ui.tv(a, desc, 13.5f, t.text2, false);
        d.setLineSpacing(Ui.dp(a, 1), 1f);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(a, 4);
        content.addView(d, dlp);

        if (right != null) {
            card.addView(right);
        } else {
            card.addView(Ui.chevron(a));
        }
        if (onClick != null) Ui.click(card, onClick);
        return d;
    }

    private void addSwitchCard(int icon, String title, String desc, boolean checked,
                               final ToggleSwitch.OnChange onChange) {
        Theme t = Ctx.theme();
        LinearLayout card = Ui.row(a);
        card.setBackground(Ui.bg(t.card, 18, a));
        card.setPadding(Ui.dp(a, 16), Ui.dp(a, 18), Ui.dp(a, 16), Ui.dp(a, 18));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = Ui.dp(a, 14);
        page.addView(card, clp);

        IconView ic = new IconView(a).icon(icon).color(t.text);
        card.addView(ic, new LinearLayout.LayoutParams(Ui.dp(a, 22), Ui.dp(a, 22)));

        LinearLayout content = Ui.col(a);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cLp.leftMargin = Ui.dp(a, 14);
        cLp.rightMargin = Ui.dp(a, 10);
        card.addView(content, cLp);
        content.addView(Ui.tv(a, title, 17, t.text, false));
        TextView d = Ui.tv(a, desc, 13.5f, t.text2, false);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = Ui.dp(a, 4);
        content.addView(d, dlp);

        final ToggleSwitch sw = new ToggleSwitch(a);
        sw.init(checked);
        sw.setOnChange(onChange);
        card.addView(sw);
        Ui.click(card, new Runnable() {
            @Override
            public void run() {
                sw.setChecked(!sw.isChecked());
            }
        });
    }

    // ==================== 弹窗 ====================

    private void openTheme() {
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "主题与外观", "选择应用的明暗外观");
        final String[] opts = {"跟随系统", "浅色", "深色"};
        Dialogs.ChoiceList list = new Dialogs.ChoiceList(a);
        int current = Cfg.themeMode();
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            list.add(opts[i], i == current, i, new Dialogs.Choice() {
                @Override
                public void onChoice(int index) {
                    Cfg.themeMode(idx);
                    Ctx.reloadTheme();
                    m.dismiss();
                    a.rebuild(false);
                }
            });
        }
        box.addView(list);
        Dialogs.actions(box, "取消", null, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        }, null);
    }

    private void openThreads() {
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "下载线路", "选择并发下载数（默认 16，最高 64）");
        final int[] opts = {4, 8, 16, 24, 32, 48, 64};
        Dialogs.ChoiceList list = new Dialogs.ChoiceList(a);
        int current = -1;
        for (int i = 0; i < opts.length; i++) {
            if (opts[i] == Cfg.threads()) current = i;
        }
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            list.add(opts[i] + " 线程", i == current, i, new Dialogs.Choice() {
                @Override
                public void onChoice(int index) {
                    Cfg.threads(opts[idx]);
                    refresh();
                    m.dismiss();
                }
            });
        }
        box.addView(list);
        Dialogs.actions(box, "取消", null, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        }, null);
    }

    private void openMaxTasks() {
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "最大同时下载任务数", null);
        final int[] opts = {1, 2, 3, 5, 8};
        Dialogs.ChoiceList list = new Dialogs.ChoiceList(a);
        int current = 1;
        for (int i = 0; i < opts.length; i++) {
            if (opts[i] == Cfg.maxTasks()) current = i;
        }
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            list.add("同时下载 " + opts[i] + " 个任务", i == current, i, new Dialogs.Choice() {
                @Override
                public void onChoice(int index) {
                    Cfg.maxTasks(opts[idx]);
                    refresh();
                    m.dismiss();
                }
            });
        }
        box.addView(list);
        Dialogs.actions(box, "取消", null, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        }, null);
    }

    private void openRetry() {
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "失败自动重试", null);
        final int[] opts = {0, 1, 2, 3, 5, 8, 10};
        Dialogs.ChoiceList list = new Dialogs.ChoiceList(a);
        int current = 3;
        for (int i = 0; i < opts.length; i++) {
            if (opts[i] == Cfg.retry()) current = i;
        }
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            String label = opts[i] == 0 ? "不自动重试" : ("失败后自动重试 " + opts[i] + " 次");
            list.add(label, i == current, i, new Dialogs.Choice() {
                @Override
                public void onChoice(int index) {
                    Cfg.retry(opts[idx]);
                    refresh();
                    m.dismiss();
                }
            });
        }
        box.addView(list);
        Dialogs.actions(box, "取消", null, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        }, null);
    }

    private void openSpeed() {
        final ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "下载速度限制", null);
        final int[] opts = {0, 1024, 2048, 5120, 10240};
        final String[] labels = {"不限速", "1.0 MB/s", "2.0 MB/s", "5.0 MB/s", "10 MB/s"};
        int current = -1;
        for (int i = 0; i < opts.length; i++) {
            if (opts[i] == Cfg.speedKb()) current = i;
        }
        Dialogs.ChoiceList list = new Dialogs.ChoiceList(a);
        for (int i = 0; i < opts.length; i++) {
            final int idx = i;
            list.add(labels[i], i == current, i, new Dialogs.Choice() {
                @Override
                public void onChoice(int index) {
                    Cfg.speedKb(opts[idx]);
                    refresh();
                    m.dismiss();
                }
            });
        }
        box.addView(list);
        box.addView(Ui.divider(a));
        LinearLayout custom = Ui.col(a);
        custom.setPadding(0, Ui.dp(a, 14), 0, 0);
        custom.addView(Ui.tv(a, "自定义限速（KB/s）", 13.5f, Ctx.theme().text2, false));
        final EditText et = Dialogs.numberInput(a, "例如 512");
        int kb = Cfg.speedKb();
        if (kb > 0 && kb != 1024 && kb != 2048 && kb != 5120 && kb != 10240) {
            et.setText(String.valueOf(kb));
        }
        LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.topMargin = Ui.dp(a, 8);
        custom.addView(et, elp);
        LinearLayout confirmRow = Ui.row(a);
        confirmRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crp.topMargin = Ui.dp(a, 6);
        custom.addView(confirmRow, crp);
        TextView ok = Ui.tv(a, "确定", 16, Ctx.theme().accent, true);
        Ui.pad(ok, 6, 8, 6, 8);
        Ui.click(ok, new Runnable() {
            @Override
            public void run() {
                String v = et.getText().toString().trim();
                int kb2 = (int) JmUtil.parseLong(v, 0);
                Cfg.speedKb(Math.max(0, kb2));
                refresh();
                m.dismiss();
            }
        });
        confirmRow.addView(ok);
        box.addView(custom);
    }

    private void exportLog() {
        try {
            byte[] log = new byte[0];
            if (Logs.file() != null && Logs.file().exists()) {
                java.io.FileInputStream fis = new java.io.FileInputStream(Logs.file());
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = fis.read(buf)) != -1) bos.write(buf, 0, n);
                fis.close();
                log = bos.toByteArray();
            }
            Vault.Dir root = Vault.current().root();
            String name = "jmreader-log-" + System.currentTimeMillis() + ".txt";
            Vault.Item item = root.createFile(name, "text/plain");
            java.io.OutputStream os = item.openOut();
            try {
                os.write(Logs.deviceInfo().getBytes("UTF-8"));
                os.write("\n".getBytes("UTF-8"));
                os.write(log);
                os.flush();
            } finally {
                os.close();
            }
            Dialogs.info(a.modal(), "导出日志", "日志已保存到所选目录：\n" + name
                    + "\n\n保存位置：" + Vault.rootLabel());
        } catch (Exception e) {
            Dialogs.info(a.modal(), "导出日志", "导出失败：" + e.getMessage());
        }
    }

    private String progressSummary() {
        int n = ProgressStore.count();
        return n > 0 ? "已记录 " + n + " 本的阅读进度，点击可全部清除" : "暂无阅读进度记录";
    }

    private void resetProgress() {
        if (ProgressStore.count() == 0) {
            a.toast("暂无阅读进度记录");
            return;
        }
        Dialogs.confirm(a.modal(), "重置阅读进度",
                "将清除所有漫画的阅读进度，下次打开会从第一页开始。\n不会删除已下载的漫画文件。",
                "重置", new Runnable() {
                    @Override
                    public void run() {
                        ProgressStore.clearAll();
                        if (progressDesc != null) progressDesc.setText(progressSummary());
                        a.toast("阅读进度已重置");
                    }
                });
    }

    private void clearCache() {
        Dialogs.confirm(a.modal(), "清除缓存",
                "将清除应用内的日志记录与临时缓存。\n不会删除已下载的漫画，也不会删除已经导出的日志文件。",
                "清除", new Runnable() {
                    @Override
                    public void run() {
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                long freed = 0;
                                try {
                                    freed += Logs.clear();
                                } catch (Throwable ignored) {
                                }
                                try {
                                    JmClient.get().clearMemoryCache();
                                } catch (Throwable ignored) {
                                }
                                try {
                                    freed += PackUtil.cleanTempAll();
                                } catch (Throwable ignored) {
                                }
                                try {
                                    freed += clearDir(a.getCacheDir());
                                    freed += clearDir(a.getCodeCacheDir());
                                    freed += clearDir(a.getExternalCacheDir());
                                } catch (Throwable ignored) {
                                }
                                final long total = freed;
                                a.runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        a.toast(total > 0 ? "已清除缓存 " + Fmt.size(total) : "缓存已清理");
                                    }
                                });
                            }
                        }).start();
                    }
                });
    }

    private static long clearDir(java.io.File dir) {
        if (dir == null || !dir.exists()) return 0;
        java.io.File[] list = dir.listFiles();
        if (list == null) return 0;
        long total = 0;
        for (java.io.File f : list) {
            if (f.isDirectory()) {
                total += clearDir(f);
            } else {
                long len = f.length();
                if (f.delete()) total += len;
            }
        }
        return total;
    }

    /** 关于弹窗：开发者与 GitHub 地址，地址可点击跳转浏览器。 */
    private void showAbout() {
        Theme t = Ctx.theme();
        LinearLayout box = Dialogs.begin(a.modal(), "关于禁漫阁",
                "版本：v1.2.9\n开发者：TAzero\n支持 Android 漫画解析、下载与本地阅读。\n"
                        + "技术实现：Java + C（JNI），无第三方运行时依赖。");
        TextView link = Ui.tv(a, "GitHub：https://github.com/TA-zero/JmReader", 14, t.accent, false);
        link.setPadding(0, Ui.dp(a, 8), 0, Ui.dp(a, 8));
        Ui.click(link, new Runnable() {
            @Override
            public void run() {
                a.openUrl("https://github.com/TA-zero/JmReader");
            }
        });
        box.addView(link);
        Dialogs.actions(box, null, "关闭", null, new Runnable() {
            @Override
            public void run() {
                a.modal().dismiss();
            }
        });
    }

    private void showDonate() {
        ModalHost m = a.modal();
        LinearLayout box = Dialogs.begin(m, "支持开发", "感谢支持!");
        ImageView iv = new ImageView(a);
        iv.setImageResource(R.drawable.donate_placeholder);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                Ui.dp(a, 200), Ui.dp(a, 200));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(iv, lp);
        Dialogs.actions(box, null, "关闭", null, new Runnable() {
            @Override
            public void run() {
                a.modal().dismiss();
            }
        });
    }
}
