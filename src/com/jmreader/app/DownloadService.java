package com.jmreader.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import java.util.List;

/** 前台下载服务：通知栏进度 + 保持唤醒。 */
public class DownloadService extends Service {
    private static final int NID = 1001;
    private static final String CHANNEL = "download";
    private static volatile DownloadService inst;

    private PowerManager.WakeLock lock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private DownloadEngine.Listener listener;
    private boolean foreground = false;

    public static void start(Context c) {
        try {
            Intent i = new Intent(c, DownloadService.class);
            if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
        } catch (Throwable t) {
            Logs.w("service", "启动服务失败: " + t.getMessage());
        }
    }

    public static void refresh(Context c) {
        if (inst != null) {
            inst.update();
            return;
        }
        DownloadEngine e = DownloadEngine.get();
        if (e.activeCount() > 0 && (Cfg.notifyBar() || Cfg.wakelock())) {
            start(c);
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        Ctx.init(this);
        createChannel();
        listener = new DownloadEngine.Listener() {
            @Override
            public void onTasksChanged() {
                update();
            }

            @Override
            public void onMessage(String msg) {
            }
        };
        DownloadEngine.get().addListener(listener);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!foreground) {
            try {
                startForeground(NID, build());
                foreground = true;
            } catch (Throwable t) {
                Logs.w("service", "前台通知失败: " + t.getMessage());
            }
        }
        updateLock();
        update();
        return START_STICKY;
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        NotificationChannel ch = new NotificationChannel(CHANNEL, "下载进度",
                NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private void updateLock() {
        boolean need = Cfg.wakelock() && DownloadEngine.get().activeCount() > 0;
        if (need && lock == null) {
            PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
            lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "jmreader:download");
            lock.setReferenceCounted(false);
            try {
                lock.acquire();
            } catch (Throwable ignored) {
            }
        } else if (!need && lock != null) {
            try {
                if (lock.isHeld()) lock.release();
            } catch (Throwable ignored) {
            }
            lock = null;
        }
    }

    private void update() {
        handler.post(new Runnable() {
            @Override
            public void run() {
                DownloadEngine e = DownloadEngine.get();
                if (e.activeCount() <= 0) {
                    stopSelf();
                    return;
                }
                updateLock();
                if (foreground && Cfg.notifyBar()) {
                    try {
                        NotificationManager nm =
                                (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
                        nm.notify(NID, build());
                    } catch (Throwable ignored) {
                    }
                }
            }
        });
    }

    private Notification build() {
        List<ComicTask> tasks = DownloadEngine.get().tasks();
        int active = 0;
        int done = 0;
        int total = 0;
        long speed = 0;
        String title = "正在下载";
        for (ComicTask t : tasks) {
            if (t.state == ComicTask.ST_RUNNING || t.state == ComicTask.ST_QUEUED) {
                active++;
                done += t.donePages;
                total += Math.max(t.totalPages, t.donePages);
                speed += t.speed;
            }
        }
        if (active == 0) {
            title = "禁漫阁";
        } else if (active == 1) {
            for (ComicTask t : tasks) {
                if (t.state == ComicTask.ST_RUNNING || t.state == ComicTask.ST_QUEUED) {
                    title = t.title;
                    break;
                }
            }
        }
        int pct = total > 0 ? (int) (done * 100L / total) : 0;
        String text = active > 1 ? (active + " 个任务 · " + pct + "%")
                : (done + "/" + Math.max(total, done) + " 页 · " + pct + "%");
        if (speed > 0) text = text + " · " + Fmt.speed(speed);

        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi = PendingIntent.getActivity(this, 0, open,
                Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0);

        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        b.setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(pi);
        if (Build.VERSION.SDK_INT >= 21) {
            b.setProgress(100, pct, false);
        }
        return b.build();
    }

    @Override
    public void onDestroy() {
        if (listener != null) DownloadEngine.get().removeListener(listener);
        if (lock != null) {
            try {
                if (lock.isHeld()) lock.release();
            } catch (Throwable ignored) {
            }
            lock = null;
        }
        if (foreground) {
            try {
                stopForeground(true);
            } catch (Throwable ignored) {
            }
            foreground = false;
        }
        inst = null;
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
