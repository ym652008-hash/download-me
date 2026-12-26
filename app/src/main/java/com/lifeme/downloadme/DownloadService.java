package com.lifeme.downloadme;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

public class DownloadService extends Service {

    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            DownloadManager m = DownloadManager.get(DownloadService.this);
            DownloadItem running = m.running();
            if (running == null) {
                stopForeground(true);
                stopSelf();
                return;
            }
            startForeground(7, Notif.progress(DownloadService.this, running));
            handler.postDelayed(this, 1000);
        }
    };

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        Notif.createChannel(this);
        startForeground(7, Notif.progress(this, null));
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, 800);
        return START_STICKY;
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
