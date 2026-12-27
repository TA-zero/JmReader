package com.jmreader.app;

import android.content.Context;

/** 全局上下文与主题单例。 */
public final class Ctx {
    private static Context app;
    private static Theme theme;

    private Ctx() {
    }

    public static void init(Context c) {
        if (app == null) {
            app = c.getApplicationContext();
            Cfg.init(app);
            Logs.init(app);
            theme = Theme.build(app);
        }
    }

    public static Context app() {
        return app;
    }

    public static Theme theme() {
        return theme;
    }

    public static void reloadTheme() {
        theme = Theme.build(app);
    }
}
