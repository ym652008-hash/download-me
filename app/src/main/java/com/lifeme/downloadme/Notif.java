package com.lifeme.downloadme;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import androidx.core.app.NotificationCompat;

public class Notif {
    public static final String CHANNEL = "downloads";

    public static void createChannel(Context c) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL, c.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
    }

    public static Notification progress(Context c, DownloadItem it) {
        NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(c.getString(R.string.app_name))
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_LOW);
        if (it == null) {
            b.setContentText(c.getString(R.string.notif_running));
        } else {
            b.setContentTitle(it.title)
                    .setContentText(c.getString(R.string.downloading) + " " + (int) it.progress + "%")
                    .setProgress(100, (int) it.progress, false);
        }
        Intent open = new Intent(c, MainActivity.class);
        b.setContentIntent(android.app.PendingIntent.getActivity(c, 1, open, android.app.PendingIntent.FLAG_IMMUTABLE));
        return b.build();
    }

    public static void done(Context c, String title, String file) {
        try {
            NotificationCompat.Builder b = new NotificationCompat.Builder(c, CHANNEL)
                    .setSmallIcon(R.drawable.ic_check)
                    .setContentTitle(title)
                    .setContentText(c.getString(R.string.done))
                    .setAutoCancel(true);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify((int) (System.currentTimeMillis() % 100000), b.build());
        } catch (Throwable ignored) { }
    }
}
