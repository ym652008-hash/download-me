package com.lifeme.downloadme;

import android.app.Application;
import android.content.Context;

public class App extends Application {

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override public void onCreate() {
        super.onCreate();
        Notif.createChannel(this);
        Engine.initAsync(this);
        DownloadManager.get(this);
        RemoteConfig.get(this);
        upkeep();
    }

    /** Applies remote rules and keeps the extractor current in the background. */
    private void upkeep() {
        final Context ctx = this;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    RemoteConfig cfg = RemoteConfig.get(ctx);
                    Engine.init(ctx);
                    String installed = Engine.version(ctx);
                    if (!RemoteConfig.versionAtLeast(installed, cfg.minYtdlp)) {
                        long last = Prefs.lastEngineUpdate(ctx);
                        if (System.currentTimeMillis() - last > cfg.engineCheckHours * 3600000L) {
                            String err = Engine.update(ctx);
                            if (err == null) Prefs.setLastEngineUpdate(ctx, System.currentTimeMillis());
                        }
                    }
                } catch (Throwable ignored) { }
            }
        });
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }
}
