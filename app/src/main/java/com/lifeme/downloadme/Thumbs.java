package com.lifeme.downloadme;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

public class Thumbs {
    private static final LruCache<String, Bitmap> cache = new LruCache<>(24);

    public static void load(final ImageView iv, final String url) {
        if (url == null || url.isEmpty()) { iv.setTag(null); iv.setImageDrawable(null); return; }
        Bitmap b = cache.get(url);
        if (b != null) { iv.setTag(url); iv.setImageBitmap(b); return; }
        iv.setTag(url);
        iv.setImageDrawable(null);
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setConnectTimeout(8000);
                    c.setReadTimeout(8000);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0");
                    InputStream in = c.getInputStream();
                    final Bitmap bm = BitmapFactory.decodeStream(in);
                    in.close();
                    if (bm != null) {
                        cache.put(url, bm);
                        iv.post(new Runnable() {
                            @Override public void run() {
                                if (url.equals(iv.getTag())) iv.setImageBitmap(bm);
                            }
                        });
                    }
                } catch (Throwable ignored) { }
            }
        });
        t.start();
    }
}
