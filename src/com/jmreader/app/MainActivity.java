package com.jmreader.app;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 主界面：解析 / 下载 / 阅读 / 设置。 */
public class MainActivity extends Activity implements DownloadEngine.Listener {
    private static final int REQ_TREE = 1001;
    private static final int REQ_NOTIFY = 1002;

    private FrameLayout root;
    private FrameLayout content;
    private ToastHost toasts;
    private ModalHost modal;
    private ModalHost subModal;

    private ParsePage parsePage;
    private DownloadsPage downloadsPage;
    private LibraryPage libraryPage;
    private SettingsPage settingsPage;
    private RecommendPage recommendPage;

    private final List<View> pageViews = new ArrayList<View>();
    private final List<FrameLayout> navWraps = new ArrayList<FrameLayout>();
    private final List<IconView> navIcons = new ArrayList<IconView>();
    private final List<TextView> navLabels = new ArrayList<TextView>();
    private final List<Integer> navIndexes = new ArrayList<Integer>();

    private int tab = 0;
    private View lockView;
    private View navView;
    private String lastParseText = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ctx.init(this);
        // 每次进入软件清理推荐缓存与在线阅读临时缓存，避免缓存越攒越大
        LocalCache.clearOnLaunch();
        UpdateManager.deleteOldApk(this);
        tab = Cfg.defaultTab();
        DownloadEngine.get().ensureLoaded();
        DownloadEngine.get().addListener(this);
        buildUi(false);
        applySecureFlag();
        if (Cfg.lockPin().length() == 4) showLockScreen();
        DownloadEngine.get().resumeInterrupted();
        // 上次被直接杀掉可能留下解压临时文件，进入软件时先清理
        new Thread(new Runnable() {
            @Override
            public void run() {
                PackUtil.cleanTempAll();
            }
        }).start();
        if (DownloadEngine.get().legacyReset()) {
            toast("检测到旧版本图片，已标记为待重新下载，请在下载页重新开始任务");
        }
        // 每天首次进入软件自动检测一次更新
        if (Cfg.autoUpdate()) {
            final String today = UpdateManager.today();
            if (!today.equals(Cfg.lastUpdateCheck())) {
                Cfg.lastUpdateCheck(today);
                new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        // 应用锁未解锁时不弹更新窗，避免盖在密码页上
                        if (lockView == null) checkUpdate(false);
                    }
                }, 2500);
            }
        }
    }

    private void buildUi(boolean reopenTheme) {
        Theme t = Ctx.theme();
        Window w = getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(t.page));

        root = new FrameLayout(this);
        root.setBackgroundColor(t.outer);

        content = new FrameLayout(this);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        cp.bottomMargin = Ui.dp(this, 77);
        root.addView(content, cp);

        parsePage = new ParsePage(this);
        downloadsPage = new DownloadsPage(this);
        libraryPage = new LibraryPage(this);
        settingsPage = new SettingsPage(this);
        recommendPage = new RecommendPage(this);

        pageViews.clear();
        pageViews.add(parsePage.view());
        pageViews.add(downloadsPage.view());
        pageViews.add(libraryPage.view());
        pageViews.add(settingsPage.view());
        pageViews.add(recommendPage.view());
        for (View v : pageViews) {
            content.addView(v, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        if (lastParseText.length() > 0) {
            parsePage.setText(lastParseText);
            parsePage.view().postDelayed(new Runnable() {
                @Override
                public void run() {
                    // 保持输入内容
                }
            }, 0);
        }

        navView = buildNav();
        root.addView(navView, navParams());

        toasts = new ToastHost(this);
        root.addView(toasts, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        modal = new ModalHost(this);
        root.addView(modal, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        subModal = new ModalHost(this);
        root.addView(subModal, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        setContentView(root);
        applySystemBars();
        switchTab(tab);
    }

    private static final String[] PAGE_IDS = {"parse", "download", "library", "settings", "recommend"};
    private static final String[] PAGE_NAMES = {"解析", "下载", "阅读", "设置", "推荐"};
    private static final int[] PAGE_ICONS = {IconView.LINK, IconView.DOWNLOAD, IconView.BOOK,
            IconView.GEAR, IconView.HEART};

    /** 按用户设置生成底栏顺序，缺失项按默认顺序补齐；被隐藏的页面跳过（设置页始终显示）。 */
    private static java.util.List<Integer> navOrder() {
        java.util.List<Integer> out = new java.util.ArrayList<Integer>();
        java.util.Set<Integer> used = new java.util.HashSet<Integer>();
        java.util.List<String> hidden = Cfg.navHidden();
        String raw = Cfg.navOrder();
        if (raw != null) {
            for (String id : raw.split(",")) {
                String key = id.trim();
                for (int i = 0; i < PAGE_IDS.length; i++) {
                    if (PAGE_IDS[i].equals(key) && used.add(i)) {
                        if (!hidden.contains(key) || i == 3) out.add(i);
                        break;
                    }
                }
            }
        }
        for (int i = 0; i < PAGE_IDS.length; i++) {
            if (used.add(i) && (!hidden.contains(PAGE_IDS[i]) || i == 3)) out.add(i);
        }
        return out;
    }

    private FrameLayout.LayoutParams navParams() {
        FrameLayout.LayoutParams np = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 77));
        np.gravity = Gravity.BOTTOM;
        return np;
    }

    private View buildNav() {
        Theme t = Ctx.theme();
        navWraps.clear();
        navIcons.clear();
        navLabels.clear();
        navIndexes.clear();

        FrameLayout wrap = new FrameLayout(this);
        wrap.setBackgroundColor(t.nav);
        View line = new View(this);
        line.setBackgroundColor(t.border);
        wrap.addView(line, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Ui.dp(this, 0.7f))));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(0, 0, 0, Ui.dp(this, 6));
        bar.setGravity(Gravity.CENTER_VERTICAL);
        wrap.addView(bar, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        for (final int idx : navOrder()) {
            LinearLayout item = Ui.col(this);
            item.setGravity(Gravity.CENTER);
            FrameLayout iconWrap = new FrameLayout(this);
            iconWrap.setBackground(Ui.bg(0x00000000, 17, this));
            IconView icon = new IconView(this).icon(PAGE_ICONS[idx]).color(t.text2);
            FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(
                    Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER);
            iconWrap.addView(icon, ip);
            item.addView(iconWrap, new LinearLayout.LayoutParams(
                    Ui.dp(this, 54), Ui.dp(this, 34)));
            TextView label = Ui.tv(this, PAGE_NAMES[idx], 12, t.text2, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 4);
            item.addView(label, lp);
            Ui.press(item);
            Ui.click(item, new Runnable() {
                @Override
                public void run() {
                    switchTab(idx);
                }
            });
            bar.addView(item, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            navWraps.add(iconWrap);
            navIcons.add(icon);
            navLabels.add(label);
            navIndexes.add(idx);
        }
        // 当前页被隐藏时自动切到第一个可见页面
        if (navIndexes.isEmpty() || !navIndexes.contains(tab)) {
            tab = navIndexes.isEmpty() ? 0 : navIndexes.get(0);
        }
        return wrap;
    }

    public void switchTab(int index) {
        tab = index;
        Theme t = Ctx.theme();
        for (int i = 0; i < pageViews.size(); i++) {
            pageViews.get(i).setVisibility(i == index ? View.VISIBLE : View.GONE);
        }
        if (index >= 0 && index < pageViews.size()) {
            pageViews.get(index).setAlpha(0f);
            pageViews.get(index).animate().alpha(1f).setDuration(160).start();
        }
        for (int i = 0; i < navWraps.size(); i++) {
            boolean active = navIndexes.size() > i && navIndexes.get(i) == index;
            navWraps.get(i).setBackground(active ? Ui.bg(t.pill, 17, this)
                    : Ui.bg(0x00000000, 17, this));
            navIcons.get(i).color(active ? t.accent : t.text2);
            navLabels.get(i).setTextColor(active ? t.text : t.text2);
            navLabels.get(i).setTypeface(active ? android.graphics.Typeface.DEFAULT_BOLD
                    : android.graphics.Typeface.DEFAULT);
        }
        if (index == 0 && parsePage != null) parsePage.onDownloadChanged();
        if (index == 1 && downloadsPage != null) downloadsPage.refresh();
        if (libraryPage != null) {
            libraryPage.setActive(index == 2);
            if (index == 2) libraryPage.refresh();
        }
        if (index == 3 && settingsPage != null) settingsPage.refresh();
        if (recommendPage != null) recommendPage.setActive(index == 4);
    }

    private void applySystemBars() {
        Theme t = Ctx.theme();
        Window w = getWindow();
        w.setStatusBarColor(t.page);
        w.setNavigationBarColor(t.nav);
        if (Build.VERSION.SDK_INT >= 23) {
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (!t.dark && Build.VERSION.SDK_INT >= 26) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            if (t.dark) flags = 0;
            w.getDecorView().setSystemUiVisibility(flags);
        }
    }

    /** 底栏顺序变化后只重建底栏，不重建整个界面。 */
    public void applyNavOrder() {
        if (root == null) return;
        int index = navView == null ? -1 : root.indexOfChild(navView);
        if (navView != null) root.removeView(navView);
        navView = buildNav();
        navView.setAlpha(0f);
        if (index < 0) {
            root.addView(navView, navParams());
        } else {
            root.addView(navView, index, navParams());
        }
        navView.animate().alpha(1f).setDuration(180).start();
        switchTab(tab);
    }

    /** 防截屏/防录屏，同时让最近任务卡片显示为纯色。 */
    public void applySecureFlag() {
        try {
            if (Cfg.noShot()) {
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            } else {
                getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Throwable ignored) {
        }
    }

    private void showLockScreen() {
        final FrameLayout overlay = new FrameLayout(this);
        LockScreen screen = new LockScreen(this, Cfg.lockPin(), new Runnable() {
            @Override
            public void run() {
                try {
                    root.removeView(overlay);
                } catch (Throwable ignored) {
                }
                lockView = null;
            }
        });
        overlay.addView(screen.view(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        lockView = overlay;
        root.addView(overlay, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    /** 用系统浏览器打开链接。 */
    public void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)));
        } catch (Throwable t) {
            toast("无法打开浏览器");
        }
    }

    public void rebuild(boolean reopenTheme) {
        if (parsePage != null) lastParseText = parsePage.currentText();
        buildUi(reopenTheme);
    }

    public Theme theme() {
        return Ctx.theme();
    }

    public ToastHost toasts() {
        return toasts;
    }

    public void toast(String msg) {
        if (toasts != null) toasts.toast(msg);
    }

    public ModalHost modal() {
        return modal;
    }

    public ModalHost subModal() {
        return subModal;
    }

    public void pickFolder() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(i, REQ_TREE);
        } catch (Exception e) {
            toast("无法打开目录选择器：" + e.getMessage());
        }
    }

    public void openReader(ComicTask task) {
        openReaderDir(task.title, task.dirUri, task.storeKind, task.albumId);
    }

    public void openReaderDir(String title, String dirUri, String storeKind) {
        openReaderDir(title, dirUri, storeKind, "");
    }

    public void openReaderDir(String title, String dirUri, String storeKind, String albumId) {
        if (dirUri == null || dirUri.length() == 0) {
            toast("漫画目录不存在");
            return;
        }
        Intent i = new Intent(this, ReaderActivity.class);
        i.putExtra("title", title);
        i.putExtra("dirUri", dirUri);
        i.putExtra("storeKind", storeKind);
        if (albumId != null && albumId.length() > 0) i.putExtra("albumId", albumId);
        try {
            startActivity(i);
        } catch (Exception e) {
            toast("打开阅读器失败：" + e.getMessage());
        }
    }

    public void openTaskFolder(ComicTask task) {
        try {
            Vault.Dir dir = Vault.openDir(task.storeKind, task.dirUri);
            Uri uri = Uri.parse(dir.uri());
            Intent i = new Intent(Intent.ACTION_VIEW);
            i.setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR);
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(i);
        } catch (Exception e) {
            toast("目录位置：" + Vault.rootLabel() + "/" + task.dirName);
        }
    }

    public void ensureNotificationPermission(boolean request) {
        if (Build.VERSION.SDK_INT < 33) return;
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) {
            return;
        }
        if (request) {
            try {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
            } catch (Throwable ignored) {
            }
        }
    }

    public void requestIgnoreBattery() {
        try {
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable t) {
            toast("请在系统设置中允许应用后台运行");
        }
    }

    /** 检查更新：manual=true 时无论结果如何都会提示。 */
    public void checkUpdate(final boolean manual) {
        if (manual) toast("正在检查更新…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                UpdateManager.Release rel = null;
                String err = "";
                try {
                    rel = UpdateManager.fetchLatest();
                } catch (Throwable t) {
                    err = JmClient.get().friendly(t);
                }
                final UpdateManager.Release result = rel;
                final String error = err;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) return;
                        if (result == null) {
                            if (manual) {
                                Dialogs.info(modal, "检查更新",
                                        "检查失败：" + (error.length() == 0 ? "请检查网络" : error));
                            }
                            return;
                        }
                        String current = UpdateManager.currentVersion(MainActivity.this);
                        if (!UpdateManager.isNewer(result.version, current)) {
                            if (manual) Dialogs.info(modal, "检查更新", "已是最新版本 v" + current);
                            return;
                        }
                        showUpdateDialog(result);
                    }
                });
            }
        }).start();
    }

    private void showUpdateDialog(final UpdateManager.Release rel) {
        String notes = rel.notes == null ? "" : rel.notes.trim();
        if (notes.length() > 200) notes = notes.substring(0, 200) + "…";
        String desc = "当前版本 v" + UpdateManager.currentVersion(this)
                + "\n最新版本 v" + rel.version
                + (notes.length() > 0 ? "\n\n更新内容：\n" + notes : "");
        Dialogs.confirm(modal, "发现新版本", desc,
                rel.apkUrl.length() > 0 ? "立即更新" : "打开发布页", new Runnable() {
                    @Override
                    public void run() {
                        if (rel.apkUrl.length() > 0) {
                            startUpdate(rel);
                            return;
                        }
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(rel.pageUrl)));
                        } catch (Throwable ignored) {
                        }
                    }
                });
    }

    /** 内置下载器下载更新包，完成后自动请求安装。 */
    private void startUpdate(final UpdateManager.Release rel) {
        final Theme t = Ctx.theme();
        final LinearLayout box = Dialogs.begin(modal, "正在下载更新",
                "v" + rel.version + " · 内置下载器");
        final ProgressView bar = new ProgressView(this);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 8));
        blp.topMargin = Ui.dp(this, 6);
        box.addView(bar, blp);
        final TextView status = Ui.tv(this, "准备下载…", 13, t.text2, false);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = Ui.dp(this, 12);
        box.addView(status, slp);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    java.util.Map<String, String> headers = new java.util.LinkedHashMap<String, String>();
                    headers.put("user-agent", "JmReader-Updater");
                    Http.Resp resp = Http.get(rel.apkUrl, headers, new Http.Progress() {
                        @Override
                        public void onProgress(long read, long total) {
                            if (total <= 0) return;
                            final int percent = (int) Math.min(100, read * 100 / total);
                            runOnUiThread(new Runnable() {
                                @Override
                                public void run() {
                                    if (!modal.isShowing()) return;
                                    bar.setProgress(percent / 100f);
                                    status.setText(percent + "%");
                                }
                            });
                        }
                    });
                    if (resp.code != 200 || resp.body.length < 1024) {
                        throw new java.io.IOException("HTTP " + resp.code);
                    }
                    final java.io.File f = UpdateManager.apkFile(MainActivity.this);
                    java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
                    fo.write(resp.body);
                    fo.close();
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            modal.dismiss();
                            toast("下载完成，请按系统提示完成安装");
                            UpdateManager.install(MainActivity.this, f);
                        }
                    });
                } catch (Throwable e) {
                    final String msg = JmClient.get().friendly(e);
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            modal.dismiss();
                            toast("更新下载失败：" + msg);
                        }
                    });
                }
            }
        }).start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_TREE && resultCode == RESULT_OK && data != null) {
            Uri uri = data.getData();
            if (uri == null) return;
            try {
                getContentResolver().takePersistableUriPermission(uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            } catch (Throwable t) {
                Logs.w("main", "持久化目录授权失败: " + t.getMessage());
            }
            Cfg.tree(uri.toString());
            if (settingsPage != null) settingsPage.refresh();
            toast("保存目录已更新：" + Vault.rootLabel());
        }
        if (requestCode == ParsePage.REQ_IMPORT && resultCode == RESULT_OK) {
            if (parsePage != null) parsePage.onImportResult(data);
        }
    }

    @Override
    public void onTasksChanged() {
        if (parsePage != null) parsePage.onDownloadChanged();
        if (downloadsPage != null) downloadsPage.refresh();
        if (libraryPage != null) libraryPage.refresh();
    }

    @Override
    public void onMessage(String msg) {
        toast(msg);
        if (parsePage != null) parsePage.onDownloadChanged();
    }

    @Override
    protected void onDestroy() {
        if (recommendPage != null) recommendPage.destroy();
        DownloadEngine.get().removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (lockView != null && lockView.getParent() != null) {
            return;
        }
        if (subModal != null && subModal.isShowing()) {
            subModal.dismiss();
            return;
        }
        if (modal != null && modal.isShowing()) {
            modal.dismiss();
            return;
        }
        if (tab != 0) {
            switchTab(0);
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        return super.onKeyDown(keyCode, event);
    }
}
