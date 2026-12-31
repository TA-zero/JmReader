package com.jmreader.app;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 四位数字应用锁：冷启动时盖在主界面最上层。 */
public class LockScreen {
    private final Activity a;
    private final String pin;
    private final Runnable onUnlock;
    private final FrameLayout root;
    private final TextView dots;
    private final TextView hint;
    private final StringBuilder input = new StringBuilder();

    public LockScreen(Activity activity, String pin, Runnable onUnlock) {
        this.a = activity;
        this.pin = pin == null ? "" : pin;
        this.onUnlock = onUnlock;
        Theme t = Ctx.theme();

        root = new FrameLayout(activity);
        root.setBackgroundColor(t.page);
        root.setClickable(true);
        root.setFocusable(true);

        LinearLayout box = Ui.col(activity);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(Ui.dp(activity, 24), 0, Ui.dp(activity, 24), 0);
        root.addView(box, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));

        TextView title = Ui.tv(activity, "禁漫阁", 24, t.text, true);
        title.setGravity(Gravity.CENTER);
        box.addView(title);
        hint = Ui.tv(activity, "输入四位数字密码", 14, t.text2, false);
        hint.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hp.topMargin = Ui.dp(activity, 10);
        box.addView(hint, hp);

        dots = Ui.tv(activity, "○ ○ ○ ○", 20, t.accent, false);
        dots.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dp.topMargin = Ui.dp(activity, 22);
        dp.bottomMargin = Ui.dp(activity, 18);
        box.addView(dots, dp);

        // 自绘键盘：数字直接画在视图内，任何窗口尺寸都不会出现只显示一列的问题
        LockPad pad = new LockPad(activity, new LockPad.Listener() {
            @Override
            public void onKey(String key) {
                press(key);
            }
        });
        box.addView(pad, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void press(String key) {
        if ("⌫".equals(key)) {
            if (input.length() > 0) input.deleteCharAt(input.length() - 1);
            hint.setText("输入四位数字密码");
            hint.setTextColor(Ctx.theme().text2);
            update();
            return;
        }
        if (input.length() >= 4) return;
        input.append(key);
        update();
        if (input.length() < 4) return;
        if (input.toString().equals(pin)) {
            root.animate().alpha(0f).setDuration(150).start();
            root.postDelayed(new Runnable() {
                @Override
                public void run() {
                    if (onUnlock != null) onUnlock.run();
                }
            }, 160);
        } else {
            root.postDelayed(new Runnable() {
                @Override
                public void run() {
                    input.setLength(0);
                    update();
                    hint.setText("密码错误，请重试");
                    hint.setTextColor(0xFFE5484D);
                    root.animate().translationX(10f).setDuration(60).withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            root.animate().translationX(0f).setDuration(60).start();
                        }
                    }).start();
                }
            }, 120);
        }
    }

    private void update() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) sb.append(' ');
            sb.append(i < input.length() ? "●" : "○");
        }
        dots.setText(sb.toString());
    }

    public View view() {
        return root;
    }
}
