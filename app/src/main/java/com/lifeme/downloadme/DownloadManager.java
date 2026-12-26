package com.lifeme.downloadme;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.documentfile.provider.DocumentFile;

import com.yausername.youtubedl_android.YoutubeDLRequest;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class DownloadManager {

    private static DownloadManager INSTANCE;

    public static synchronized DownloadManager get(Context c) {
        if (INSTANCE == null) INSTANCE = new DownloadManager(c.getApplicationContext());
        return INSTANCE;
    }

    private final Context ctx;
    private final List<DownloadItem> items = new ArrayList<>();
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private final Handler main = new Handler(Looper.getMainLooper());

    private DownloadManager(Context c) {
        ctx = c;
        items.addAll(DownloadStore.load(c));
        for (DownloadItem it : items) {
            if (it.status == DownloadItem.RUNNING || it.status == DownloadItem.QUEUED) {
                it.status = DownloadItem.FAILED;
                it.error = "interrupted";
                it.speed = "";
            }
        }
        save();
    }

    public List<DownloadItem> items() { return items; }

    public void addListener(Runnable r) { if (!listeners.contains(r)) listeners.add(r); }
    public void removeListener(Runnable r) { listeners.remove(r); }

    public void notifyListeners() {
        main.post(new Runnable() {
            @Override public void run() {
                for (Runnable r : listeners) {
                    try { r.run(); } catch (Throwable ignored) { }
                }
            }
        });
    }

    public DownloadItem running() {
        for (DownloadItem it : items) if (it.status == DownloadItem.RUNNING) return it;
        return null;
    }

    public void save() { DownloadStore.save(ctx, items); }

    public void enqueue(DownloadItem it) {
        items.add(0, it);
        it.status = DownloadItem.QUEUED;
        save();
        notifyListeners();
        ex.execute(task(it));
    }

    public void retry(final DownloadItem it) {
        it.status = DownloadItem.QUEUED;
        it.error = "";
        it.progress = 0f;
        it.speed = "";
        save();
        notifyListeners();
        ex.execute(task(it));
    }

    public void cancel(final DownloadItem it) {
        it.status = DownloadItem.CANCELED;
        it.speed = "";
        save();
        notifyListeners();
        new Thread(new Runnable() {
            @Override public void run() { Engine.cancel("dl-" + it.id); }
        }).start();
    }

    public void remove(final DownloadItem it) {
        items.remove(it);
        save();
        notifyListeners();
    }

    private Runnable task(final DownloadItem it) {
        return new Runnable() {
            @Override public void run() { DownloadManager.this.run(it); }
        };
    }

    private void run(final DownloadItem it) {
        if (it.status == DownloadItem.CANCELED) return;
        it.status = DownloadItem.RUNNING;
        it.error = "";
        it.speed = "";
        it.progress = 0f;
        save();
        notifyListeners();

        File work = new File(ctx.getCacheDir(), "work/" + it.id);
        deleteRec(work);
        work.mkdirs();

        try {
            RemoteConfig cfg = RemoteConfig.get(ctx);
            YoutubeDLRequest r = new YoutubeDLRequest(it.url);
            r.addOption("--no-playlist");
            r.addOption("--no-warnings");
            r.addOption("--no-mtime");
            r.addOption("-o", new File(work, "%(title).90B.%(ext)s").getAbsolutePath());
            r.addOption("--concurrent-fragments", String.valueOf(cfg.concurrentFragments));
            Engine.applyRules(ctx, r);
            if (it.kind == 1) {
                r.addOption("-f", cfg.audioMp3 != null && "mp3".equals(it.audioFmt) ? cfg.audioMp3 : cfg.audioM4a);
                r.addOption("-x");
                r.addOption("--audio-format", it.audioFmt == null || it.audioFmt.isEmpty() ? "m4a" : it.audioFmt);
                r.addOption("--audio-quality", cfg.audioQuality);
            } else {
                r.addOption("-f", it.selector == null || it.selector.isEmpty() ? "best" : it.selector);
                r.addOption("--merge-output-format", cfg.mergeFormat);
            }

            final long[] last = {0L};
            Engine.download(ctx, r, "dl-" + it.id, new Engine.Progress() {
                @Override public void on(float pct, long eta, String line) {
                    if (it.status == DownloadItem.CANCELED) return;
                    it.progress = pct;
                    String sp = parseSpeed(line);
                    if (sp != null) it.speed = sp;
                    long now = SystemClock.elapsedRealtime();
                    if (now - last[0] > 600) {
                        last[0] = now;
                        save();
                        notifyListeners();
                    }
                }
            });

            if (it.status == DownloadItem.CANCELED) { deleteRec(work); save(); notifyListeners(); return; }

            File out = biggest(work);
            if (out == null) throw new Exception("no output file");
            if (it.kind == 0 && looksAudioOnly(out.getName())) {
                throw new Exception("requested video but the site only returned audio (no video stream available)");
            }
            it.totalBytes = out.length();
            it.progress = 99f;
            it.speed = "";
            save();
            notifyListeners();

            copyToFolder(out, it);

            it.fileName = out.getName();
            it.progress = 100f;
            it.status = DownloadItem.DONE;
            deleteRec(work);
            save();
            notifyListeners();
            Notif.done(ctx, it.title, it.fileName);

        } catch (Throwable t) {
            String m = t.getMessage() == null ? "" : t.getMessage();
            if (it.status == DownloadItem.CANCELED || m.toLowerCase().contains("cancel")) {
                it.status = DownloadItem.CANCELED;
            } else {
                it.status = DownloadItem.FAILED;
                it.error = cleanError(m);
                it.errorDetail = shortDetail(m);
            }
            it.speed = "";
            deleteRec(work);
            save();
            notifyListeners();
        }
    }

    private void copyToFolder(File src, DownloadItem it) throws Exception {
        String uriStr = Prefs.folderUri(ctx);
        if (uriStr == null) throw new Exception("no folder");
        DocumentFile tree = DocumentFile.fromTreeUri(ctx, Uri.parse(uriStr));
        if (tree == null || !tree.canWrite()) throw new Exception("no folder");
        String name = src.getName();
        String mime = name.endsWith(".mp3") ? "audio/mpeg"
                : name.endsWith(".m4a") ? "audio/mp4"
                : name.endsWith(".webm") ? "video/webm" : "video/mp4";
        DocumentFile target = tree.findFile(name);
        if (target == null) target = tree.createFile(mime, name);
        if (target == null) throw new Exception("no folder");
        OutputStream os = ctx.getContentResolver().openOutputStream(target.getUri(), "w");
        if (os == null) throw new Exception("no folder");
        FileInputStream in = new FileInputStream(src);
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
        in.close();
        os.flush();
        os.close();
    }

    private static String shortDetail(String m) {
        String s = m.replace("\r", "");
        String[] lines = s.split("\n");
        String best = "";
        for (String l : lines) if (l.toLowerCase().contains("error")) best = l;
        if (best.isEmpty() && lines.length > 0) best = lines[lines.length - 1];
        best = best.replace("ERROR:", "").trim();
        if (best.length() > 240) best = best.substring(0, 240);
        return best;
    }

    private static String cleanError(String m) {
        String low = m.toLowerCase();
        if (low.contains("unsupported url") || low.contains("is not a valid url") || low.contains("no video formats")
                || low.contains("unable to extract") || low.contains("requested format is not available")) {
            return "unsupported";
        }
        String[] lines = m.split("\n");
        String best = "";
        for (String l : lines) {
            if (l.toLowerCase().contains("error")) best = l;
        }
        if (best.isEmpty()) best = lines.length > 0 ? lines[lines.length - 1] : m;
        best = best.replace("ERROR:", "").trim();
        if (best.length() > 180) best = best.substring(0, 180);
        return best.isEmpty() ? "unsupported" : best;
    }

    private static final Pattern SPEED = Pattern.compile("at\\s+([\\d.]+)\\s*([KMGT]?iB)/s");

    private static String parseSpeed(String line) {
        if (line == null) return null;
        Matcher m = SPEED.matcher(line);
        if (m.find()) return m.group(1) + " " + m.group(2) + "/s";
        return null;
    }

    private static boolean looksAudioOnly(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".m4a") || n.endsWith(".mp3") || n.endsWith(".opus") || n.endsWith(".aac") || n.endsWith(".ogg");
    }

    private static File biggest(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        File best = null;
        for (File f : files) {
            if (!f.isFile()) continue;
            String n = f.getName();
            if (n.endsWith(".part") || n.endsWith(".ytdl") || n.endsWith(".temp") || n.endsWith(".jpg") || n.endsWith(".webp")) continue;
            if (best == null || f.length() > best.length()) best = f;
        }
        return best;
    }

    private static void deleteRec(File f) {
        try {
            if (f == null || !f.exists()) return;
            File[] kids = f.listFiles();
            if (kids != null) for (File k : kids) deleteRec(k);
            f.delete();
        } catch (Throwable ignored) { }
    }
}
