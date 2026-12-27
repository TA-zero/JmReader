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

    private final List<View> pageViews = new ArrayList<View>();
    private final List<FrameLayout> navWraps = new ArrayList<FrameLayout>();
    private final List<IconView> navIcons = new ArrayList<IconView>();
    private final List<TextView> navLabels = new ArrayList<TextView>();

    private int tab = 0;
    private String lastParseText = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ctx.init(this);
        DownloadEngine.get().ensureLoaded();
        DownloadEngine.get().addListener(this);
        buildUi(false);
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

        pageViews.clear();
        pageViews.add(parsePage.view());
        pageViews.add(downloadsPage.view());
        pageViews.add(libraryPage.view());
        pageViews.add(settingsPage.view());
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

        root.addView(buildNav(), navParams());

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

        int[] icons = {IconView.LINK, IconView.DOWNLOAD, IconView.BOOK, IconView.GEAR};
        String[] labels = {"解析", "下载", "阅读", "设置"};
        for (int i = 0; i < icons.length; i++) {
            final int idx = i;
            LinearLayout item = Ui.col(this);
            item.setGravity(Gravity.CENTER);
            FrameLayout iconWrap = new FrameLayout(this);
            iconWrap.setBackground(Ui.bg(0x00000000, 17, this));
            IconView icon = new IconView(this).icon(icons[i]).color(t.text2);
            FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(
                    Ui.dp(this, 22), Ui.dp(this, 22), Gravity.CENTER);
            iconWrap.addView(icon, ip);
            item.addView(iconWrap, new LinearLayout.LayoutParams(
                    Ui.dp(this, 54), Ui.dp(this, 34)));
            TextView label = Ui.tv(this, labels[i], 12, t.text2, false);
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
            boolean active = i == index;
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
        DownloadEngine.get().removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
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
