package com.lifeme.downloadme;

import android.content.Context;

import com.yausername.ffmpeg.FFmpeg;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.youtubedl_android.mapper.VideoInfo;

import java.io.File;

import kotlin.Unit;
import kotlin.jvm.functions.Function3;

public class Engine {
    public interface Progress { void on(float pct, long etaSec, String line); }

    private static final Object LOCK = new Object();
    private static volatile boolean ready = false;
    private static volatile String lastError = null;
    private static volatile String stage = "idle";
    private static volatile boolean ffmpegReady = false;

    public static void initAsync(final Context ctx) {
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try { init(ctx); } catch (Throwable ignored) { }
            }
        });
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    public static void init(Context ctx) throws Exception {
        synchronized (LOCK) {
            if (ready) return;
            try {
                stage = "python+yt-dlp";
                YoutubeDL.getInstance().init(ctx);
                stage = "ffmpeg";
                try {
                    FFmpeg.getInstance().init(ctx);
                    ffmpegReady = true;
                } catch (Throwable tf) {
                    ffmpegReady = false;
                }
                stage = "ready";
                ready = true;
                lastError = null;
            } catch (Throwable t) {
                stage = "failed";
                lastError = describe(t);
                throw new Exception(lastError, t);
            }
        }
    }

    public static boolean isReady() { return ready; }
    public static boolean isFfmpegReady() { return ffmpegReady; }
    public static String lastError() { return lastError; }
    public static String stage() { return stage; }

    public static String describe(Throwable t) {
        if (t == null) return "";
        StringBuilder sb = new StringBuilder();
        sb.append(t.getClass().getSimpleName());
        if (t.getMessage() != null && !t.getMessage().isEmpty()) sb.append(": ").append(t.getMessage());
        Throwable c = t.getCause();
        if (c != null && c != t) {
            sb.append("  <- ").append(c.getClass().getSimpleName());
            if (c.getMessage() != null && !c.getMessage().isEmpty()) sb.append(": ").append(c.getMessage());
        }
        String s = sb.toString();
        if (s.length() > 300) s = s.substring(0, 300);
        return s;
    }

    /** What the engine can see on disk: proves whether the native payload was extracted at install. */
    public static String nativeCheck(Context c) {
        try {
            File dir = new File(c.getApplicationInfo().nativeLibraryDir);
            boolean py = new File(dir, "libpython.zip.so").exists();
            boolean pybin = new File(dir, "libpython.so").exists();
            boolean ff = new File(dir, "libffmpeg.zip.so").exists();
            File unpacked = new File(c.getNoBackupFilesDir(), "youtubedl-android");
            return "libs: python.zip=" + py + " python=" + pybin + " ffmpeg=" + ff
                    + " | dir=" + unpacked.exists();
        } catch (Throwable t) {
            return "diag error: " + describe(t);
        }
    }

    public static VideoInfo info(Context c, String url) throws Exception {
        if (!ready) init(c);
        YoutubeDLRequest r = new YoutubeDLRequest(url);
        r.addOption("--no-playlist");
        r.addOption("--no-warnings");
        applyRules(c, r);
        return YoutubeDL.getInstance().getInfo(r);
    }

    /** Applies the remotely configurable yt-dlp rules to a request. */
    public static void applyRules(Context c, YoutubeDLRequest r) {
        RemoteConfig cfg = RemoteConfig.peek();
        if (cfg == null) return;
        for (String a : cfg.extractorArgs) r.addOption("--extractor-args", a);
        r.addOption("--socket-timeout", String.valueOf(cfg.socketTimeout));
        r.addOption("--retries", String.valueOf(cfg.retries));
        for (String a : cfg.extraArgs) {
            int sp = a.indexOf(' ');
            if (sp > 2) r.addOption(a.substring(0, sp), a.substring(sp + 1).trim());
            else r.addOption(a);
        }
    }

    public static void download(Context c, YoutubeDLRequest req, String processId, final Progress cb) throws Exception {
        if (!ready) init(c);
        Function3<Float, Long, String, Unit> fn = new Function3<Float, Long, String, Unit>() {
            @Override public Unit invoke(Float p, Long eta, String line) {
                if (cb != null) cb.on(p == null ? 0f : p, eta == null ? 0L : eta, line);
                return Unit.INSTANCE;
            }
        };
        YoutubeDL.getInstance().execute(req, processId, fn);
    }

    public static boolean cancel(String processId) {
        try { return YoutubeDL.getInstance().destroyProcessById(processId); }
        catch (Throwable t) { return false; }
    }

    /** Returns null on success, otherwise the real error text. */
    public static String update(Context c) {
        try {
            if (!ready) init(c);
            YoutubeDL.getInstance().updateYoutubeDL(c, YoutubeDL.UpdateChannel.STABLE.INSTANCE);
            return null;
        } catch (Throwable t) {
            return describe(t);
        }
    }

    public static String version(Context c) {
        try { return YoutubeDL.getInstance().versionName(c); }
        catch (Throwable t) { return ""; }
    }
}
