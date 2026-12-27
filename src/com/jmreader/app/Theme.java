package com.jmreader.app;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.util.TypedValue;

/** 主题色板，对应设计稿的浅色/深色变量。 */
public final class Theme {
    public boolean dark;
    public int outer;
    public int page;
    public int card;
    public int nav;
    public int border;
    public int text;
    public int text2;
    public int accent;
    public int pill;
    public int danger;
    public int track;
    public int inputBorder;
    public int black;

    private Theme() {
    }

    public static Theme build(Context c) {
        Theme t = new Theme();
        int mode = Cfg.themeMode();
        boolean sysDark = (c.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        t.dark = mode == 2 || (mode == 0 && sysDark);
        t.accent = parseColor(Cfg.accent(), 0xFF365285);
        if (t.dark) {
            t.outer = 0xFF07080A;
            t.page = 0xFF101216;
            t.card = 0xFF1A1D24;
            t.nav = 0xFF15181E;
            t.border = 0xFF242933;
            t.text = 0xFFF1F3F5;
            t.text2 = 0xFF9AA0A8;
            t.danger = 0xFFF06565;
            t.track = 0xFF2B313D;
            t.inputBorder = 0xFF3D4450;
            t.black = 0xFF0D0F12;
            t.pill = blend(t.card, t.accent, 0.28f);
        } else {
            t.outer = 0xFFE9ECF1;
            t.page = 0xFFF8F9FB;
            t.card = 0xFFF2F4F8;
            t.nav = 0xFFF4F5F7;
            t.border = 0xFFECEEF2;
            t.text = 0xFF14171A;
            t.text2 = 0xFF666C75;
            t.danger = 0xFFC92A2A;
            t.track = 0xFFDFE3EA;
            t.inputBorder = 0xFF8F949D;
            t.black = 0xFF0D0F12;
            t.pill = blend(0xFFFFFFFF, t.accent, 0.14f);
        }
        return t;
    }

    public static int parseColor(String s, int def) {
        try {
            return Color.parseColor(s);
        } catch (Exception e) {
            return def;
        }
    }

    public static int blend(int a, int b, float f) {
        if (f < 0f) f = 0f;
        if (f > 1f) f = 1f;
        int aa = (int) (Color.alpha(a) * (1 - f) + Color.alpha(b) * f);
        int rr = (int) (Color.red(a) * (1 - f) + Color.red(b) * f);
        int gg = (int) (Color.green(a) * (1 - f) + Color.green(b) * f);
        int bb = (int) (Color.blue(a) * (1 - f) + Color.blue(b) * f);
        return Color.argb(aa, rr, gg, bb);
    }

    public static int alpha(int color, float a) {
        return Color.argb((int) (255 * a), Color.red(color), Color.green(color), Color.blue(color));
    }

    public static float dp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics());
    }

    public static int dpi(Context c, float v) {
        return (int) (dp(c, v) + 0.5f);
    }
}
