package com.jmreader.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** 漫画详细页：封面、编号、作者、标签、章节与进入阅读。 */
public class DetailActivity extends Activity {
    private String title = "";
    private String dirUri = "";
    private String storeKind = "";
    private String albumId = "";
    private String author = "";
    private int chapterCount = 0;

    private ScrollView scroll;
    private View chapterCard;
    private TextView pageValue;
    private TextView chapterValue;
    private LinearLayout tagBox;
    private LinearLayout chapterList;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Ctx.init(this);
        if (Cfg.noShot()) {
            getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        }
        title = safe(getIntent().getStringExtra("title"));
        dirUri = safe(getIntent().getStringExtra("dirUri"));
        storeKind = safe(getIntent().getStringExtra("storeKind"));
        albumId = safe(getIntent().getStringExtra("albumId"));
        author = safe(getIntent().getStringExtra("author"));
        chapterCount = getIntent().getIntExtra("chapterCount", 0);
        buildUi();
        loadLocal();
        loadTags();
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }

    private void buildUi() {
        Theme t = Ctx.theme();
        Window w = getWindow();
        w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(t.page));
        w.setStatusBarColor(t.page);

        final FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(t.page);

        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout page = Ui.col(this);
        page.setPadding(Ui.dp(this, 16), Ui.dp(this, 48), Ui.dp(this, 16), Ui.dp(this, 104));
        scroll.addView(page, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // 顶部卡片：封面 + 标题 + 作者 + 统计
        LinearLayout head = Ui.row(this);
        head.setBackground(Ui.bg(t.card, 22, this));
        head.setPadding(Ui.dp(this, 16), Ui.dp(this, 18), Ui.dp(this, 16), Ui.dp(this, 18));
        page.addView(head);

        ImageView cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Ui.bg(t.dark ? 0xFF232730 : 0xFFDDE3EC, 16, this));
        head.addView(cover, new LinearLayout.LayoutParams(Ui.dp(this, 112), Ui.dp(this, 150)));

        LinearLayout info = Ui.col(this);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.leftMargin = Ui.dp(this, 16);
        head.addView(info, ilp);

        TextView name = Ui.tv(this, title.length() > 0 ? title : "未命名", 21, t.text, true);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(name);

        TextView authorTag = Ui.tv(this, author.length() > 0 ? author : "未知作者", 13, t.text2, false);
        authorTag.setBackground(Ui.bg(t.dark ? 0xFF2A2F3A : 0xFFEFF1F4, 13, this));
        authorTag.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        LinearLayout.LayoutParams atLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        atLp.topMargin = Ui.dp(this, 10);
        info.addView(authorTag, atLp);

        TextView idLine = Ui.tv(this, albumId.length() > 0 ? "编号 " + albumId : "编号未知",
                13, t.text2, false);
        LinearLayout.LayoutParams idLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        idLp.topMargin = Ui.dp(this, 8);
        info.addView(idLine, idLp);

        LinearLayout stats = Ui.row(this);
        LinearLayout.LayoutParams stLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stLp.topMargin = Ui.dp(this, 14);
        info.addView(stats, stLp);
        pageValue = Ui.tv(this, "-", 18, t.text, true);
        chapterValue = Ui.tv(this, chapterCount > 0 ? String.valueOf(chapterCount) : "-",
                18, t.text, true);
        stats.addView(statBox("页数", pageValue), new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        gap.leftMargin = Ui.dp(this, 10);
        stats.addView(statBox("章节", chapterValue), gap);

        // 内容信息卡片
        LinearLayout infoCard = Ui.col(this);
        infoCard.setBackground(Ui.bg(t.card, 22, this));
        infoCard.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        icLp.topMargin = Ui.dp(this, 16);
        page.addView(infoCard, icLp);

        infoCard.addView(Ui.tv(this, "内容信息", 17, t.text, true));
        TextView tagTitle = Ui.tv(this, "标签", 13, t.text2, false);
        LinearLayout.LayoutParams ttLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ttLp.topMargin = Ui.dp(this, 14);
        infoCard.addView(tagTitle, ttLp);
        tagBox = Ui.col(this);
        LinearLayout.LayoutParams tbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tbLp.topMargin = Ui.dp(this, 8);
        infoCard.addView(tagBox, tbLp);
        tagBox.addView(tagChip("加载中…"));

        // 章节目录卡片
        LinearLayout chapters = Ui.col(this);
        chapters.setBackground(Ui.bg(t.card, 22, this));
        chapters.setPadding(Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18), Ui.dp(this, 18));
        LinearLayout.LayoutParams chLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chLp.topMargin = Ui.dp(this, 16);
        page.addView(chapters, chLp);
        chapterCard = chapters;

        LinearLayout chHead = Ui.row(this);
        chHead.addView(Ui.tv(this, "章节目录", 17, t.text, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        chHead.addView(Ui.tv(this, "共 " + (chapterCount > 0 ? chapterCount : 0) + " 章",
                13, t.text2, false));
        chapters.addView(chHead);
        chapterList = Ui.col(this);
        chapters.addView(chapterList);
        chapterList.addView(chapterRow(1, "加载中…"));

        // 底部操作栏
        LinearLayout bottom = Ui.row(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setBackgroundColor(t.nav);
        bottom.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 16), 0);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 68), Gravity.BOTTOM);
        root.addView(bottom, blp);

        LinearLayout back = Ui.row(this);
        back.setGravity(Gravity.CENTER);
        IconView backIcon = new IconView(this).icon(IconView.BACK).color(t.text);
        back.addView(backIcon, new LinearLayout.LayoutParams(Ui.dp(this, 20), Ui.dp(this, 20)));
        Ui.click(back, new Runnable() {
            @Override
            public void run() {
                finish();
            }
        });
        back.setPadding(Ui.dp(this, 8), Ui.dp(this, 10), Ui.dp(this, 8), Ui.dp(this, 10));
        bottom.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        bottom.addView(new View(this), new LinearLayout.LayoutParams(
                0, 1, 1f));

        TextView chapterBtn = Ui.button(this, "章节", 15, t.text, t.dark ? 0xFF2A2F3A : 0xFFEFF1F4, 22, 44);
        chapterBtn.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
        Ui.click(chapterBtn, new Runnable() {
            @Override
            public void run() {
                if (chapterCard != null) scroll.smoothScrollTo(0, chapterCard.getTop());
            }
        });
        bottom.addView(chapterBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44)));

        if (dirUri.length() == 0) {
            // 未下载：可直接在线阅读（云端解析，不占空间），也可以加入下载
            TextView downloadBtn = Ui.button(this, "下载", 15, t.text,
                    t.dark ? 0xFF2A2F3A : 0xFFEFF1F4, 22, 44);
            downloadBtn.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), 0);
            Ui.click(downloadBtn, new Runnable() {
                @Override
                public void run() {
                    downloadHere();
                }
            });
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44));
            dlp.leftMargin = Ui.dp(this, 8);
            bottom.addView(downloadBtn, dlp);

            TextView onlineBtn = Ui.button(this, "在线阅读", 15, 0xFFFFFFFF, t.accent, 22, 44);
            onlineBtn.setPadding(Ui.dp(this, 18), 0, Ui.dp(this, 18), 0);
            Ui.click(onlineBtn, new Runnable() {
                @Override
                public void run() {
                    openOnline("", "");
                }
            });
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44));
            olp.leftMargin = Ui.dp(this, 8);
            bottom.addView(onlineBtn, olp);
        } else {
            TextView readBtn = Ui.button(this, "阅读", 15, 0xFFFFFFFF, t.accent, 22, 44);
            readBtn.setPadding(Ui.dp(this, 26), 0, Ui.dp(this, 26), 0);
            Ui.click(readBtn, new Runnable() {
                @Override
                public void run() {
                    openLocal();
                }
            });
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, Ui.dp(this, 44));
            rlp.leftMargin = Ui.dp(this, 10);
            bottom.addView(readBtn, rlp);
        }

        setContentView(root);
        loadCover(cover);
    }

    private void openLocal() {
        Intent i = new Intent(DetailActivity.this, ReaderActivity.class);
        i.putExtra("title", title);
        i.putExtra("dirUri", dirUri);
        i.putExtra("storeKind", storeKind);
        if (albumId.length() > 0) i.putExtra("albumId", albumId);
        startActivity(i);
    }

    /** 云端在线阅读：不下载，进入阅读页后解析章节图片。 */
    private void openOnline(String chapterId, String chapterName) {
        if (albumId.length() == 0) {
            android.widget.Toast.makeText(this, "缺少漫画编号",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        Intent i = new Intent(DetailActivity.this, ReaderActivity.class);
        i.putExtra("online", true);
        i.putExtra("title", title);
        i.putExtra("albumId", albumId);
        i.putExtra("dirUri", "");
        i.putExtra("storeKind", "");
        i.putExtra("chapterId", chapterId == null ? "" : chapterId);
        i.putExtra("chapterName", chapterName == null ? "" : chapterName);
        startActivity(i);
    }

    /** 未下载时从详细页直接加入下载队列。 */
    private void downloadHere() {
        if (albumId.length() == 0) {
            android.widget.Toast.makeText(this, "缺少漫画编号",
                    android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        android.widget.Toast.makeText(this, "正在加入下载…",
                android.widget.Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                try {
                    Album album = JmClient.get().getAlbum(albumId);
                    ComicTask task = DownloadEngine.get().findByAlbum(album.id);
                    if (task == null) task = DownloadEngine.get().add(album);
                    DownloadEngine.get().start(task);
                    ok = true;
                } catch (Exception ignored) {
                }
                final boolean success = ok;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (success) {
                            DownloadService.start(DetailActivity.this);
                            android.widget.Toast.makeText(DetailActivity.this,
                                    "已加入下载列表", android.widget.Toast.LENGTH_SHORT).show();
                        } else {
                            android.widget.Toast.makeText(DetailActivity.this,
                                    "加入下载失败，请检查网络", android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            }
        }).start();
    }

    private View statBox(String label, TextView value) {
        Theme t = Ctx.theme();
        LinearLayout box = Ui.col(this);
        box.setGravity(Gravity.CENTER);
        box.setBackground(Ui.bg(t.dark ? 0xFF2A2F3A : 0xFFEFF1F4, 15, this));
        box.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 10));
        box.addView(value);
        TextView l = Ui.tv(this, label, 12, t.text2, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Ui.dp(this, 3);
        box.addView(l, lp);
        return box;
    }

    private TextView tagChip(String text) {
        Theme t = Ctx.theme();
        TextView chip = Ui.tv(this, text, 13, t.text, false);
        chip.setBackground(Ui.bg(t.dark ? 0xFF2A2F3A : 0xFFEFF1F4, 12, this));
        chip.setPadding(Ui.dp(this, 12), Ui.dp(this, 5), Ui.dp(this, 12), Ui.dp(this, 5));
        return chip;
    }

    private View chapterRow(int index, String name) {
        Theme t = Ctx.theme();
        LinearLayout row = Ui.row(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(Ui.bg(t.dark ? 0xFF2A2F3A : 0xFFEFF1F4, 14, this));
        row.setPadding(Ui.dp(this, 14), Ui.dp(this, 13), Ui.dp(this, 14), Ui.dp(this, 13));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = Ui.dp(this, 10);
        row.setLayoutParams(rlp);
        row.addView(Ui.tv(this, String.valueOf(index), 13, t.text2, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.12f));
        row.addView(Ui.tv(this, name, 15, t.text, false),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private void loadCover(final ImageView iv) {
        if (dirUri == null || dirUri.length() == 0) {
            loadRemoteCover(iv);
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bm = null;
                InputStream is = null;
                try {
                    Vault.Dir dir = Vault.openDir(storeKind, dirUri);
                    Vault.Item item = dir == null ? null : dir.find("cover.jpg");
                    if (item == null && dir != null) {
                        for (Vault.Item it : dir.list()) {
                            if (it.name().toLowerCase().endsWith(".jpg")
                                    && !it.name().equals("cover.jpg")) {
                                if (item == null || it.name().compareTo(item.name()) < 0) item = it;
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
                    }
                } catch (Throwable t) {
                    Logs.w("detail", "封面加载失败: " + t.getMessage());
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
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            iv.setImageBitmap(result);
                        }
                    });
                }
            }
        }).start();
    }

    /** 未下载时直接用标准封面图（小图，秒出）。 */
    private void loadRemoteCover(final ImageView iv) {
        if (albumId.length() == 0) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                Bitmap bm = null;
                try {
                    String url = JmClient.get().coverUrl(albumId, "");
                    bm = LocalCache.cover(url, 2);
                    if (bm == null) {
                        byte[] data = JmClient.get().cover(albumId);
                        if (data != null && data.length > 0) {
                            LocalCache.saveCover(url, data);
                            BitmapFactory.Options opt = new BitmapFactory.Options();
                            opt.inPreferredConfig = Bitmap.Config.RGB_565;
                            opt.inSampleSize = 2;
                            bm = BitmapFactory.decodeByteArray(data, 0, data.length, opt);
                        }
                    }
                } catch (Throwable t) {
                    Logs.w("detail", "在线封面加载失败: " + t.getMessage());
                }
                final Bitmap result = bm;
                if (result == null) return;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        iv.setImageBitmap(result);
                    }
                });
            }
        }).start();
    }

    private void loadLocal() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                int pages = 0;
                final TreeSet<Integer> chapters = new TreeSet<Integer>();
                try {
                    Vault.Dir dir = Vault.openDir(storeKind, dirUri);
                    if (dir != null) {
                        for (Vault.Item it : dir.list()) {
                            String n = it.name();
                            String lower = n.toLowerCase();
                            if (!lower.endsWith(".jpg") || n.equals("cover.jpg")) continue;
                            pages++;
                            int dash = n.indexOf('-');
                            if (dash > 0) {
                                try {
                                    chapters.add(Integer.parseInt(n.substring(0, dash)));
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    }
                } catch (Throwable t) {
                    Logs.w("detail", "读取目录失败: " + t.getMessage());
                }
                final int pageTotal = pages;
                final int chapTotal = chapters.size();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (pageTotal > 0) pageValue.setText(String.valueOf(pageTotal));
                        if (chapTotal > 0) {
                            chapterValue.setText(String.valueOf(chapTotal));
                        } else if (chapterCount > 0) {
                            chapterValue.setText(String.valueOf(chapterCount));
                        }
                    }
                });
            }
        }).start();
    }

    private void loadTags() {
        if (albumId.length() == 0) {
            showTags(new ArrayList<String>());
            showLocalChapter();
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                List<String> tags = new ArrayList<String>();
                List<Chapter> chapters = new ArrayList<Chapter>();
                int photos = 0;
                String albumName = "";
                try {
                    Album album = JmClient.get().getAlbum(albumId);
                    if (album != null) {
                        if (album.tags != null) tags.addAll(album.tags);
                        if (author.length() == 0 && album.author != null) author = album.author;
                        if (album.chapters != null) chapters.addAll(album.chapters);
                        photos = album.pageCount;
                        if (album.name != null) albumName = album.name;
                    }
                } catch (Throwable t) {
                    Logs.w("detail", "标签加载失败: " + t.getMessage());
                }
                // /album 不一定带总页数：单章本子直接取章节图片数，保证页数能显示
                if (dirUri.length() == 0 && photos <= 0 && chapters.size() == 1) {
                    try {
                        Chapter c = JmClient.get().getChapter(chapters.get(0).id);
                        photos = c.images.size();
                    } catch (Throwable t) {
                        Logs.w("detail", "获取页数失败: " + t.getMessage());
                    }
                }
                final List<String> result = tags;
                final List<Chapter> chs = chapters;
                final int totalPhotos = photos;
                final String name = albumName;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        showTags(result);
                        if (title.length() == 0 && name.length() > 0) title = name;
                        if (dirUri.length() == 0 && totalPhotos > 0) {
                            pageValue.setText(String.valueOf(totalPhotos));
                        }
                        if (!chs.isEmpty()) {
                            chapterValue.setText(String.valueOf(chs.size()));
                            if (dirUri.length() == 0) showChapters(chs);
                            else showLocalChapter();
                        } else {
                            showLocalChapter();
                        }
                    }
                });
            }
        }).start();
    }

    /** 未下载时按章节列表展示，点击直接云端阅读。 */
    private void showChapters(List<Chapter> list) {
        if (chapterList == null) return;
        chapterList.removeAllViews();
        int limit = Math.min(list.size(), 60);
        for (int i = 0; i < limit; i++) {
            final Chapter c = list.get(i);
            String name = c.name != null && c.name.length() > 0 ? c.name : ("第 " + (i + 1) + " 章");
            View row = chapterRow(c.sort > 0 ? c.sort : i + 1, name);
            Ui.click(row, new Runnable() {
                @Override
                public void run() {
                    openOnline(c.id, c.name);
                }
            });
            chapterList.addView(row);
        }
        if (list.size() > limit) {
            TextView more = Ui.tv(this, "共 " + list.size() + " 章，其余章节可在阅读页右上角切换",
                    12, Ctx.theme().text2, false);
            more.setPadding(Ui.dp(this, 4), Ui.dp(this, 10), Ui.dp(this, 4), Ui.dp(this, 4));
            chapterList.addView(more);
        }
    }

    private void showLocalChapter() {
        if (chapterList == null) return;
        chapterList.removeAllViews();
        View row = chapterRow(1, dirUri.length() == 0 ? "在线阅读（未下载）" : "本地已下载内容");
        Ui.click(row, new Runnable() {
            @Override
            public void run() {
                if (dirUri.length() == 0) openOnline("", "");
                else openLocal();
            }
        });
        chapterList.addView(row);
    }

    private void showTags(List<String> tags) {
        if (tagBox == null) return;
        tagBox.removeAllViews();
        if (tags.isEmpty()) {
            tagBox.addView(tagChip("暂无标签"));
            return;
        }
        LinearLayout row = null;
        for (int i = 0; i < tags.size(); i++) {
            if (i % 3 == 0) {
                row = Ui.row(this);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) lp.topMargin = Ui.dp(this, 8);
                tagBox.addView(row, lp);
            }
            TextView chip = tagChip(tags.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(this, 8);
            row.addView(chip, lp);
        }
    }

    private static byte[] readAll(InputStream is) throws Exception {
        java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
        return bos.toByteArray();
    }
}
