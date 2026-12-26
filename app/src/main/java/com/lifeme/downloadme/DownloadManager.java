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
        it.errorDetail = "";
        it.note = "";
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

    /**
     * Runs one download. The chosen quality is a preference, not a hard requirement: if the site
     * cannot serve that exact stream, the next selector in the chain is tried, ending with the
     * best available video, so a missing height never fails the download.
     */
    private void run(final DownloadItem it) {
        if (it.status == DownloadItem.CANCELED) return;
        it.status = DownloadItem.RUNNING;
        it.error = "";
        it.errorDetail = "";
        it.note = "";
        it.speed = "";
        it.progress = 0f;
        save();
        notifyListeners();

        RemoteConfig cfg = RemoteConfig.get(ctx);
        File work = new File(ctx.getCacheDir(), "work/" + it.id);
        deleteRec(work);
        work.mkdirs();

        if (it.direct) {
            try {
                runDirect(it, work);
                File out = biggest(work);
                if (out == null) throw new Exception("no output file");
                it.totalBytes = out.length();
                it.progress = 99f;
                it.speed = "";
                save();
                notifyListeners();
                String prevNote = it.note;
                it.note = "saving";
                save();
                notifyListeners();
                it.fileName = copyToFolder(out, it);
                it.note = prevNote;
                it.progress = 100f;
                it.status = DownloadItem.DONE;
                deleteRec(work);
                save();
                notifyListeners();
                Notif.done(ctx, it.title, it.fileName);
            } catch (Throwable t) {
                fail(it, t, work);
            }
            return;
        }

        List<String> selectors = new ArrayList<>();
        if (it.kind == 1) {
            selectors.add("mp3".equals(it.audioFmt) ? cfg.audioMp3 : cfg.audioM4a);
            selectors.add("ba/b");
        } else {
            if (it.selector != null && !it.selector.isEmpty()) selectors.add(it.selector);
            if (cfg.bestSelector != null && !cfg.bestSelector.isEmpty()) selectors.add(cfg.bestSelector);
            selectors.add("bv*+ba/bv*");
        }

        Throwable last = null;
        boolean ok = false;
        for (int i = 0; i < selectors.size(); i++) {
            if (it.status == DownloadItem.CANCELED) break;
            try {
                deleteRec(work);
                work.mkdirs();
                attempt(it, cfg, selectors.get(i), work);
                ok = true;
                if (i > 0 && it.kind == 0) it.note = "quality_fallback";
                break;
            } catch (Throwable t) {
                last = t;
                if (!isFormatError(t)) break;
            }
        }

        if (!ok) {
            fail(it, last, work);
            return;
        }

        try {
            File out = biggest(work);
            if (out == null) throw new Exception("no output file");
            if (it.kind == 0 && looksAudioOnly(out.getName())) {
                throw new VideoMissingException();
            }
            it.totalBytes = out.length();
            it.progress = 99f;
            it.speed = "";
            save();
            notifyListeners();

            String prevNote = it.note;
            it.note = "saving";
            save();
            notifyListeners();
            String savedName = copyToFolder(out, it);
            it.note = prevNote;

            it.fileName = savedName;
            it.progress = 100f;
            it.status = DownloadItem.DONE;
            deleteRec(work);
            save();
            notifyListeners();
            Notif.done(ctx, it.title, it.fileName);
        } catch (Throwable t) {
            fail(it, t, work);
        }
    }

    /** Plain file download for a media URL the browser could see directly (no extractor involved). */
    private void runDirect(final DownloadItem it, File work) throws Exception {
        java.net.HttpURLConnection c = null;
        try {
            java.net.URL u = new java.net.URL(it.url);
            c = (java.net.HttpURLConnection) u.openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(true);
            c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14; SM-A155F) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36");
            if (it.referer != null && !it.referer.isEmpty()) c.setRequestProperty("Referer", it.referer);
            int code = c.getResponseCode();
            if (code != 200) throw new Exception("http " + code);
            long total = c.getContentLengthLong();
            String name = fileNameFor(it.url, c.getHeaderField("Content-Disposition"), c.getContentType());
            File out = new File(work, name);
            java.io.InputStream in = c.getInputStream();
            java.io.FileOutputStream fos = new java.io.FileOutputStream(out);
            byte[] buf = new byte[64 * 1024];
            int n;
            long done = 0;
            long start = SystemClock.elapsedRealtime();
            long lastTick = 0;
            while ((n = in.read(buf)) > 0) {
                if (it.status == DownloadItem.CANCELED) {
                    fos.close();
                    throw new Exception("canceled");
                }
                fos.write(buf, 0, n);
                done += n;
                if (total > 0) it.progress = (float) (done * 100.0 / total);
                long now = SystemClock.elapsedRealtime();
                if (now - lastTick > 600) {
                    lastTick = now;
                    long secs = Math.max(1, (now - start) / 1000);
                    it.speed = Fmt.size(done / secs) + "/s";
                    save();
                    notifyListeners();
                }
            }
            fos.flush();
            fos.close();
            in.close();
        } finally {
            if (c != null) try { c.disconnect(); } catch (Throwable ignored) { }
        }
    }

    private static String fileNameFor(String url, String disposition, String contentType) {
        String name = null;
        try {
            if (disposition != null) {
                int i = disposition.toLowerCase().indexOf("filename=");
                if (i >= 0) {
                    name = disposition.substring(i + 9).replace("\"", "").trim();
                    int semi = name.indexOf(';');
                    if (semi > 0) name = name.substring(0, semi);
                }
            }
        } catch (Throwable ignored) { }
        if (name == null || name.isEmpty()) {
            try {
                String path = android.net.Uri.parse(url).getLastPathSegment();
                if (path != null && !path.isEmpty()) name = android.net.Uri.decode(path);
            } catch (Throwable ignored) { }
        }
        if (name == null || name.isEmpty()) name = "download";
        if (!name.contains(".")) {
            String ext = "bin";
            if (contentType != null) {
                if (contentType.contains("mpeg") && contentType.contains("audio")) ext = "mp3";
                else if (contentType.contains("audio/mp4")) ext = "m4a";
                else if (contentType.startsWith("audio/")) ext = "m4a";
                else if (contentType.contains("webm")) ext = "webm";
                else if (contentType.startsWith("video/")) ext = "mp4";
            }
            name = name + "." + ext;
        }
        return name;
    }

    private void attempt(final DownloadItem it, RemoteConfig cfg, String selector, File work) throws Exception {
        YoutubeDLRequest r = new YoutubeDLRequest(it.url);
        r.addOption("--no-playlist");
        r.addOption("--no-warnings");
        r.addOption("--no-mtime");
        r.addOption("-o", new File(work, "%(title).90B.%(ext)s").getAbsolutePath());
        r.addOption("--concurrent-fragments", String.valueOf(cfg.concurrentFragments));
        Engine.applyRules(ctx, r);
        if (it.kind == 1) {
            r.addOption("-f", selector);
            r.addOption("-x");
            r.addOption("--audio-format", it.audioFmt == null || it.audioFmt.isEmpty() ? "m4a" : it.audioFmt);
            r.addOption("--audio-quality", cfg.audioQuality);
        } else {
            r.addOption("-f", selector);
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
    }

    private static class VideoMissingException extends Exception { }

    private void fail(DownloadItem it, Throwable t, File work) {
        String m = t == null ? "" : (t.getMessage() == null ? "" : t.getMessage());
        if (it.status == DownloadItem.CANCELED || m.toLowerCase().contains("cancel")) {
            it.status = DownloadItem.CANCELED;
        } else {
            it.status = DownloadItem.FAILED;
            if (t instanceof VideoMissingException) it.error = "video_missing";
            else it.error = errorCode(m);
            it.errorDetail = shortDetail(m);
            Prefs.setLastError(ctx, it.error + " · " + it.errorDetail);
        }
        it.speed = "";
        deleteRec(work);
        save();
        notifyListeners();
    }

    private static boolean isFormatError(Throwable t) {
        String m = t == null || t.getMessage() == null ? "" : t.getMessage().toLowerCase();
        return m.contains("requested format")
                || m.contains("format is not available")
                || m.contains("no video formats")
                || m.contains("no formats found")
                || m.contains("requested downloading of");
    }

    /** Copies into the chosen folder without ever overwriting an earlier download. */
    private String copyToFolder(File src, DownloadItem it) throws Exception {
        String uriStr = Prefs.folderUri(ctx);
        if (uriStr == null) throw new Exception("no folder");
        DocumentFile tree = DocumentFile.fromTreeUri(ctx, Uri.parse(uriStr));
        if (tree == null || !tree.canWrite()) throw new Exception("no folder");
        String name = src.getName();
        String mime = name.endsWith(".mp3") ? "audio/mpeg"
                : name.endsWith(".m4a") ? "audio/mp4"
                : name.endsWith(".webm") ? "video/webm" : "video/mp4";
        DocumentFile target = tree.findFile(name);
        if (target != null) {
            String base = name, ext = "";
            int dot = name.lastIndexOf('.');
            if (dot > 0) { base = name.substring(0, dot); ext = name.substring(dot); }
            for (int i = 2; i <= 50; i++) {
                String candidate = base + " (" + i + ")" + ext;
                if (tree.findFile(candidate) == null) { name = candidate; target = null; break; }
            }
        }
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
        return name;
    }

    /** Short machine code the UI turns into one Arabic line. */
    private static String errorCode(String m) {
        String low = m.toLowerCase();
        if (low.contains("sign in") || low.contains("login") || low.contains("log in")
                || low.contains("authentication") || low.contains("account")) return "login";
        if (low.contains("bot") || low.contains("confirm you")) return "bot";
        if (isFormatErrorText(low)) return "format";
        if (low.contains("unsupported url") || low.contains("is not a valid url")
                || low.contains("unable to extract") || low.contains("no video formats")) return "unsupported";
        if (low.contains("no folder")) return "no_folder";
        return "";
    }

    private static boolean isFormatErrorText(String low) {
        return low.contains("requested format") || low.contains("format is not available")
                || low.contains("requested downloading of");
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

    private static boolean looksAudioOnly(String name) {
        String n = name.toLowerCase();
        return n.endsWith(".m4a") || n.endsWith(".mp3") || n.endsWith(".opus")
                || n.endsWith(".aac") || n.endsWith(".ogg");
    }

    private static final Pattern SPEED = Pattern.compile("at\\s+([\\d.]+)\\s*([KMGT]?iB)/s");

    private static String parseSpeed(String line) {
        if (line == null) return null;
        Matcher m = SPEED.matcher(line);
        if (m.find()) return m.group(1) + " " + m.group(2) + "/s";
        return null;
    }

    private static File biggest(File dir) {
        File[] files = dir.listFiles();
        if (files == null) return null;
        File best = null;
        for (File f : files) {
            if (!f.isFile()) continue;
            String n = f.getName();
            if (n.endsWith(".part") || n.endsWith(".ytdl") || n.endsWith(".temp")
                    || n.endsWith(".jpg") || n.endsWith(".webp")) continue;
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
