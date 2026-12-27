package com.jmreader.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 通用弹窗组件。 */
public final class Dialogs {
    public interface Choice {
        void onChoice(int index);
    }

    private Dialogs() {
    }

    /** 单选圆点。 */
    public static class RadioDot extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean checked;

        public RadioDot(Context c) {
            super(c);
        }

        public void setChecked(boolean v) {
            checked = v;
            invalidate();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int s = Theme.dpi(getContext(), 22);
            setMeasuredDimension(s, s);
        }

        @Override
        protected void onDraw(Canvas c) {
            Theme t = Ctx.theme();
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float r = Math.min(cx, cy) - Theme.dp(getContext(), 1.2f);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Theme.dp(getContext(), 1.8f));
            paint.setColor(checked ? t.accent : t.text2);
            c.drawCircle(cx, cy, r, paint);
            if (checked) {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(t.accent);
                c.drawCircle(cx, cy, r - Theme.dp(getContext(), 4.5f), paint);
            }
        }
    }

    /** 单选列表。 */
    public static class ChoiceList extends LinearLayout {
        private final List<RadioDot> dots = new ArrayList<RadioDot>();
        private int selected = -1;

        public ChoiceList(Context c) {
            super(c);
            setOrientation(VERTICAL);
        }

        public void add(String label, boolean checked, final int index, final Choice cb) {
            Context c = getContext();
            LinearLayout row = Ui.row(c);
            row.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
            RadioDot dot = new RadioDot(c);
            dot.setChecked(checked);
            TextView tv = Ui.tv(c, label, 16, Ctx.theme().text, false);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tp.leftMargin = Ui.dp(c, 16);
            row.addView(dot, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            row.addView(tv, tp);
            Ui.click(row, new Runnable() {
                @Override
                public void run() {
                    setSelected(index);
                    cb.onChoice(index);
                }
            });
            dots.add(dot);
            if (checked) selected = index;
            addView(row);
        }

        public void setSelected(int index) {
            selected = index;
            for (int i = 0; i < dots.size(); i++) dots.get(i).setChecked(i == index);
        }

        public int selected() {
            return selected;
        }
    }

    public static LinearLayout begin(ModalHost modal, String title, String subtitle) {
        Context c = modal.getContext();
        LinearLayout box = modal.open();
        TextView t = modal.title(title);
        box.addView(t);
        if (subtitle != null && subtitle.length() > 0) {
            TextView s = modal.subtitle(subtitle);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = Ui.dp(c, 10);
            p.bottomMargin = Ui.dp(c, 18);
            s.setLayoutParams(p);
            box.addView(s);
        } else {
            box.addView(Ui.spacer(c, 14));
        }
        return box;
    }

    public static void actions(LinearLayout box, String cancel, String ok,
                               final Runnable onCancel, final Runnable onOk) {
        Context c = box.getContext();
        LinearLayout row = Ui.row(c);
        row.setGravity(Gravity.END);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.topMargin = Ui.dp(c, 14);
        row.setLayoutParams(rp);
        if (cancel != null) {
            TextView cancelBtn = Ui.tv(c, cancel, 16, Ctx.theme().accent, true);
            Ui.pad(cancelBtn, 6, 8, 6, 8);
            Ui.click(cancelBtn, new Runnable() {
                @Override
                public void run() {
                    if (onCancel != null) onCancel.run();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.rightMargin = Ui.dp(c, 16);
            row.addView(cancelBtn, lp);
        }
        if (ok != null) {
            TextView okBtn = Ui.tv(c, ok, 16, Ctx.theme().accent, true);
            Ui.pad(okBtn, 6, 8, 6, 8);
            Ui.click(okBtn, new Runnable() {
                @Override
                public void run() {
                    if (onOk != null) onOk.run();
                }
            });
            row.addView(okBtn);
        }
        box.addView(row);
    }

    public static LinearLayout valueRow(Context c, String title, String sub, final Runnable onClick) {
        LinearLayout row = Ui.row(c);
        row.setPadding(0, Ui.dp(c, 12), 0, Ui.dp(c, 12));
        LinearLayout main = Ui.col(c);
        main.addView(Ui.tv(c, title, 16, Ctx.theme().text, false));
        final TextView subView = Ui.tv(c, sub, 13.5f, Ctx.theme().text2, false);
        if (sub != null && sub.length() > 0) {
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.topMargin = Ui.dp(c, 2);
            subView.setLayoutParams(sp);
            main.addView(subView);
        }
        row.addView(main, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(Ui.chevron(c));
        if (onClick != null) Ui.click(row, onClick);
        row.setTag(subView);
        return row;
    }

    public static LinearLayout switchRow(Context c, String label, boolean checked,
                                         ToggleSwitch.OnChange onChange) {
        LinearLayout row = Ui.row(c);
        row.setPadding(0, Ui.dp(c, 10), 0, Ui.dp(c, 10));
        TextView tv = Ui.tv(c, label, 16, Ctx.theme().text, false);
        row.addView(tv, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ToggleSwitch sw = new ToggleSwitch(c);
        sw.init(checked);
        sw.setOnChange(onChange);
        row.addView(sw);
        return row;
    }

    public static void info(final ModalHost modal, String title, String desc) {
        LinearLayout box = begin(modal, title, desc);
        actions(box, null, "知道了", null, new Runnable() {
            @Override
            public void run() {
                modal.dismiss();
            }
        });
    }

    public static void confirm(ModalHost modal, String title, String desc,
                               String okText, final Runnable onOk) {
        final ModalHost m = modal;
        LinearLayout box = begin(modal, title, desc);
        actions(box, "取消", okText, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        }, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
                if (onOk != null) onOk.run();
            }
        });
    }

    public static void choice(ModalHost modal, String title, String subtitle,
                              String[] options, int current, final Choice cb) {
        final ModalHost m = modal;
        LinearLayout box = begin(modal, title, subtitle);
        ChoiceList list = new ChoiceList(modal.getContext());
        for (int i = 0; i < options.length; i++) {
            final int idx = i;
            list.add(options[i], i == current, i, new Choice() {
                @Override
                public void onChoice(int index) {
                    if (cb != null) cb.onChoice(index);
                    m.dismiss();
                }
            });
        }
        box.addView(list);
        actions(box, "取消", null, new Runnable() {
            @Override
            public void run() {
                m.dismiss();
            }
        }, null);
    }

    public static EditText numberInput(Context c, String hint) {
        EditText et = new EditText(c);
        et.setHint(hint);
        et.setHintTextColor(Ctx.theme().text2);
        et.setTextColor(Ctx.theme().text);
        et.setTextSize(16);
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        et.setBackground(Ui.stroke(0x00000000, 8, 1.5f, Ctx.theme().text2, c));
        Ui.pad(et, 14, 12, 14, 12);
        return et;
    }
}
