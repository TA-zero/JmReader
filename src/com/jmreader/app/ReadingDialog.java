package com.jmreader.app;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** 阅读设置弹窗（设置页与阅读器共用）。 */
public final class ReadingDialog {
    private static final String[] ORIENTS = {"系统默认", "竖屏", "横屏", "自动旋转"};
    private static final String[] DIRECTIONS = {"从左至右", "从右至左", "从上至下"};
    private static final String[] SCALES = {"原始尺寸", "匹配宽度", "匹配长度", "匹配屏幕", "固定缩放"};

    private ReadingDialog() {
    }

    private static String pick(String[] arr, int idx) {
        if (idx < 0 || idx >= arr.length) return arr[0];
        return arr[idx];
    }

    private static void setSub(LinearLayout row, String text) {
        Object tag = row.getTag();
        if (tag instanceof TextView) ((TextView) tag).setText(text);
    }

    public static void show(final ModalHost modal, final ModalHost subModal, final Runnable onApply) {
        final Context c = modal.getContext();
        LinearLayout box = Dialogs.begin(modal, "阅读设置",
                "默认阅读顺序为从上至下翻页，可按需调整显示与翻页行为");

        final LinearLayout[] orientRowRef = new LinearLayout[1];
        final LinearLayout orientRow = Dialogs.valueRow(c, "屏幕方向",
                pick(ORIENTS, Cfg.rdInt(Cfg.K_ORIENT, 0)), new Runnable() {
                    @Override
                    public void run() {
                        Dialogs.choice(subModal, "屏幕方向", null, ORIENTS,
                                Cfg.rdInt(Cfg.K_ORIENT, 0), new Dialogs.Choice() {
                                    @Override
                                    public void onChoice(int index) {
                                        Cfg.setRdInt(Cfg.K_ORIENT, index);
                                        setSub(orientRowRef[0], ORIENTS[index]);
                                        apply(onApply);
                                    }
                                });
                    }
                });
        orientRowRef[0] = orientRow;
        box.addView(orientRow);
        box.addView(Ui.divider(c));

        final LinearLayout[] dirRowRef = new LinearLayout[1];
        final LinearLayout dirRow = Dialogs.valueRow(c, "阅读方向",
                pick(DIRECTIONS, Cfg.rdInt(Cfg.K_DIRECTION, 2)), new Runnable() {
                    @Override
                    public void run() {
                        Dialogs.choice(subModal, "阅读方向", null, DIRECTIONS,
                                Cfg.rdInt(Cfg.K_DIRECTION, 2), new Dialogs.Choice() {
                                    @Override
                                    public void onChoice(int index) {
                                        Cfg.setRdInt(Cfg.K_DIRECTION, index);
                                        setSub(dirRowRef[0], DIRECTIONS[index]);
                                        apply(onApply);
                                    }
                                });
                    }
                });
        dirRowRef[0] = dirRow;
        box.addView(dirRow);
        box.addView(Ui.divider(c));

        final LinearLayout[] scaleRowRef = new LinearLayout[1];
        final LinearLayout scaleRow = Dialogs.valueRow(c, "页面缩放",
                pick(SCALES, Cfg.rdInt(Cfg.K_SCALE, 3)), new Runnable() {
                    @Override
                    public void run() {
                        Dialogs.choice(subModal, "页面缩放", null, SCALES,
                                Cfg.rdInt(Cfg.K_SCALE, 3), new Dialogs.Choice() {
                                    @Override
                                    public void onChoice(int index) {
                                        Cfg.setRdInt(Cfg.K_SCALE, index);
                                        setSub(scaleRowRef[0], SCALES[index]);
                                        apply(onApply);
                                    }
                                });
                    }
                });
        scaleRowRef[0] = scaleRow;
        box.addView(scaleRow);
        box.addView(Ui.divider(c));

        box.addView(Dialogs.switchRow(c, "屏幕常亮", Cfg.rdBool(Cfg.K_KEEP_ON, true),
                new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.setRdBool(Cfg.K_KEEP_ON, checked);
                        apply(onApply);
                    }
                }));
        box.addView(Dialogs.switchRow(c, "显示进度", Cfg.rdBool(Cfg.K_SHOW_PROGRESS, true),
                new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.setRdBool(Cfg.K_SHOW_PROGRESS, checked);
                        apply(onApply);
                    }
                }));
        box.addView(Dialogs.switchRow(c, "显示页面间隔", Cfg.rdBool(Cfg.K_PAGE_GAP, false),
                new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.setRdBool(Cfg.K_PAGE_GAP, checked);
                        apply(onApply);
                    }
                }));
        box.addView(Dialogs.switchRow(c, "使用音量键翻页", Cfg.rdBool(Cfg.K_VOL_KEYS, true),
                new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.setRdBool(Cfg.K_VOL_KEYS, checked);
                        apply(onApply);
                    }
                }));
        box.addView(Dialogs.switchRow(c, "反转音量键翻页方向", Cfg.rdBool(Cfg.K_INVERT_VOL, false),
                new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.setRdBool(Cfg.K_INVERT_VOL, checked);
                        apply(onApply);
                    }
                }));
        box.addView(Dialogs.switchRow(c, "全屏", Cfg.rdBool(Cfg.K_FULLSCREEN, true),
                new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.setRdBool(Cfg.K_FULLSCREEN, checked);
                        apply(onApply);
                    }
                }));

        final TextView brightLabel = Ui.tv(c, "屏幕亮度", 13.5f, Ctx.theme().text2, false);
        final SeekBar seek = new SeekBar(c);
        seek.setMax(100);
        seek.setProgress(Cfg.rdInt(Cfg.K_BRIGHTNESS, 35));
        try {
            seek.setProgressTintList(android.content.res.ColorStateList.valueOf(Ctx.theme().accent));
            seek.setThumbTintList(android.content.res.ColorStateList.valueOf(Ctx.theme().accent));
        } catch (Throwable ignored) {
        }
        boolean custom = Cfg.rdBool(Cfg.K_CUSTOM_BRIGHT, false);
        seek.setEnabled(custom);
        brightLabel.setAlpha(custom ? 1f : 0.55f);
        box.addView(Dialogs.switchRow(c, "自定义屏幕亮度", custom,
                new ToggleSwitch.OnChange() {
                    @Override
                    public void onChanged(boolean checked) {
                        Cfg.setRdBool(Cfg.K_CUSTOM_BRIGHT, checked);
                        seek.setEnabled(checked);
                        brightLabel.setAlpha(checked ? 1f : 0.55f);
                        apply(onApply);
                    }
                }));
        LinearLayout brightBox = Ui.col(c);
        brightBox.setPadding(0, Ui.dp(c, 6), 0, 0);
        brightBox.addView(brightLabel);
        brightBox.addView(seek, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(brightBox);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                if (!fromUser) return;
                Cfg.setRdInt(Cfg.K_BRIGHTNESS, progress);
                apply(onApply);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });

        final ModalHost m = modal;
        Dialogs.actions(box, "取消", "确定", new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                apply(onApply);
            }
        }, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                apply(onApply);
            }
        });
    }

    private static void apply(Runnable onApply) {
        if (onApply != null) onApply.run();
    }
}
