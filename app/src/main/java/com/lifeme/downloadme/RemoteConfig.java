package com.lifeme.downloadme;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Rules the app fetches at launch so a change on the site side can be fixed by editing one
 * JSON file instead of shipping a new APK.
 *
 * Safety: a remote file is only applied when it parses and validates completely. Anything
 * missing, malformed or out of range is thrown away and the last good copy (or the built-in
 * defaults) stays in force, so a bad file can never leave the app without working rules.
 */
public class RemoteConfig {

    public static final String URL =
            "https://raw.githubusercontent.com/ym652008-hash/download-me/main/config/download-me-config.json";
    private static final int SCHEMA = 1;
    private static final String PREFS = "remote_config";
    private static final String KEY_JSON = "json";
    private static final String KEY_TS = "ts";

    // selectors and download rules
    public String bestSelector = "bv*+ba/bv*";
    public String heightSelector = "bv*[height<=%d]+ba/bv*[height<=%d]/bv*+ba/bv*";
    public String videoSuffix = "%s+bestaudio[ext=m4a]/%s+bestaudio";
    public String audioM4a = "bestaudio[ext=m4a]/bestaudio/best";
    public String audioMp3 = "bestaudio/best";
    public String mergeFormat = "mp4";
    public String audioQuality = "0";
    public int concurrentFragments = 2;
    public int retries = 10;
    public int socketTimeout = 20;
    public final List<String> extractorArgs = new ArrayList<>();
    public final List<String> extraArgs = new ArrayList<>();

    // engine upkeep
    public String minYtdlp = "";
    public long engineCheckHours = 24;
    public boolean killSwitch = false;
    public String killMessage = "";

    // bookkeeping
    public String source = "built-in";
    public long updatedAt = 0L;

    private static volatile RemoteConfig INSTANCE;
    private static volatile boolean refreshing = false;
    private static volatile long lastRefreshEnd = 0L;

    public static synchronized RemoteConfig get(Context c) {
        if (INSTANCE == null) {
            RemoteConfig cfg = new RemoteConfig();
            cfg.loadCache(c);
            INSTANCE = cfg;
            refreshAsync(c);
        }
        return INSTANCE;
    }

    public static RemoteConfig peek() { return INSTANCE; }

    /**
     * Waits (briefly, on a worker thread) for a launch refresh that is already in flight so the
     * first extraction of a session uses today's rules. Never blocks longer than maxMs, and the
     * cached or built-in rules are already in place if it times out.
     */
    public static void awaitFresh(long maxMs) {
        long until = System.currentTimeMillis() + maxMs;
        while (refreshing && System.currentTimeMillis() < until) {
            try { Thread.sleep(50); } catch (InterruptedException e) { return; }
        }
    }

    /** Applies cached rules if they are still valid; keeps defaults otherwise. */
    private void loadCache(Context c) {
        try {
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String json = sp.getString(KEY_JSON, null);
            if (json == null) return;
            RemoteConfig tmp = new RemoteConfig();
            if (tmp.apply(json)) {
                copyFrom(tmp);
                source = "cache";
                updatedAt = sp.getLong(KEY_TS, 0L);
            }
        } catch (Throwable ignored) { }
    }

    public static void refreshAsync(final Context c) {
        Thread t = new Thread(new Runnable() {
            @Override public void run() { refresh(c); }
        });
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** Fetches and applies the remote file. Returns true when a valid file was applied. */
    public static boolean refresh(Context c) {
        refreshing = true;
        HttpURLConnection conn = null;
        try {
            URL u = new URL(URL + "?t=" + (System.currentTimeMillis() / 60000L));
            conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Cache-Control", "no-cache");
            conn.setRequestProperty("User-Agent", "DownloadMe/" + Build.APP_VERSION);
            if (conn.getResponseCode() != 200) return false;
            InputStream in = conn.getInputStream();
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            int total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > 256 * 1024) { in.close(); return false; }
                bos.write(buf, 0, n);
            }
            in.close();
            String json = new String(bos.toByteArray(), StandardCharsets.UTF_8);

            RemoteConfig candidate = new RemoteConfig();
            if (!candidate.apply(json)) return false;

            RemoteConfig live = INSTANCE;
            if (live == null) {
                INSTANCE = candidate;
                live = candidate;
            } else {
                synchronized (RemoteConfig.class) {
                    live.copyFrom(candidate);
                }
            }
            live.source = "remote";
            live.updatedAt = System.currentTimeMillis();
            SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            sp.edit().putString(KEY_JSON, json).putLong(KEY_TS, live.updatedAt).apply();
            return true;
        } catch (Throwable t) {
            return false;
        } finally {
            if (conn != null) try { conn.disconnect(); } catch (Throwable ignored) { }
            refreshing = false;
            lastRefreshEnd = System.currentTimeMillis();
        }
    }

    private void copyFrom(RemoteConfig o) {
        bestSelector = o.bestSelector;
        heightSelector = o.heightSelector;
        videoSuffix = o.videoSuffix;
        audioM4a = o.audioM4a;
        audioMp3 = o.audioMp3;
        mergeFormat = o.mergeFormat;
        audioQuality = o.audioQuality;
        concurrentFragments = o.concurrentFragments;
        retries = o.retries;
        socketTimeout = o.socketTimeout;
        extractorArgs.clear();
        extractorArgs.addAll(o.extractorArgs);
        extraArgs.clear();
        extraArgs.addAll(o.extraArgs);
        minYtdlp = o.minYtdlp;
        engineCheckHours = o.engineCheckHours;
        killSwitch = o.killSwitch;
        killMessage = o.killMessage;
    }

    /** Parses and validates; returns false (leaving this object untouched) on any problem. */
    boolean apply(String json) {
        try {
            JSONObject o = new JSONObject(json);
            if (o.optInt("schema", -1) != SCHEMA) return false;

            String best = selector(o.optString("best_selector", null));
            String vsuffix = selector(o.optString("video_suffix", null));
            String hsel = selector(o.optString("height_selector", null));
            if (hsel != null && !hsel.contains("%d")) return false;
            String m4a = selector(o.optString("audio_m4a_selector", null));
            String mp3 = selector(o.optString("audio_mp3_selector", null));
            String merge = text(o.optString("merge_format", null), 12);
            String quality = text(o.optString("audio_quality", null), 6);

            int fragments = o.optInt("concurrent_fragments", -1);
            if (fragments < 1 || fragments > 8) fragments = -1;
            int retries = o.optInt("retries", -1);
            if (retries < 0 || retries > 30) retries = -1;
            int sock = o.optInt("socket_timeout", -1);
            if (sock < 5 || sock > 120) sock = -1;
            long hours = o.optLong("engine_check_hours", -1L);
            if (hours < 1 || hours > 168) hours = -1L;

            String minVer = o.optString("min_ytdlp", "");
            if (!minVer.isEmpty() && !minVer.matches("^[0-9]{4}\\.[0-9]{2}\\.[0-9]{2}(\\.[0-9]+)?$")) return false;

            List<String> ex = argList(o.optJSONArray("extractor_args"), 8, false);
            List<String> extra = argList(o.optJSONArray("extra_args"), 20, true);
            if (ex == null || extra == null) return false;

            boolean kill = o.optBoolean("kill_switch", false);
            String killMsg = text(o.optString("kill_message", ""), 300);

            // commit only after everything validated
            if (best != null) bestSelector = best;
            if (vsuffix != null && vsuffix.contains("%s")) videoSuffix = vsuffix;
            if (hsel != null) heightSelector = hsel;
            if (m4a != null) audioM4a = m4a;
            if (mp3 != null) audioMp3 = mp3;
            if (merge != null) mergeFormat = merge;
            if (quality != null) audioQuality = quality;
            if (fragments > 0) concurrentFragments = fragments;
            if (retries >= 0) this.retries = retries;
            if (sock > 0) socketTimeout = sock;
            if (hours > 0) engineCheckHours = hours;
            minYtdlp = minVer;
            extractorArgs.clear();
            extractorArgs.addAll(ex);
            extraArgs.clear();
            extraArgs.addAll(extra);
            killSwitch = kill;
            killMessage = killMsg == null ? "" : killMsg;
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static String text(String s, int max) {
        if (s == null) return null;
        s = s.trim();
        if (s.isEmpty()) return null;
        if (s.length() > max) return null;
        return s;
    }

    private static final String SELECTOR_CHARS = "^[A-Za-z0-9_.*+\\[\\]=<>:/%\\- ]{1,200}$";

    private static String selector(String s) {
        s = text(s, 200);
        if (s == null) return null;
        if (!s.matches(SELECTOR_CHARS)) return null;
        return s;
    }

    private static final String ARG_CHARS = "^[A-Za-z0-9 .,_=:+/\\-\\[\\]%*<>()@]*$";

    private static List<String> argList(JSONArray arr, int max, boolean mustStartDashes) {
        List<String> out = new ArrayList<>();
        if (arr == null) return out;
        if (arr.length() > max) return null;
        for (int i = 0; i < arr.length(); i++) {
            String s = arr.optString(i, null);
            s = text(s, 200);
            if (s == null) return null;
            if (mustStartDashes && !s.startsWith("--")) return null;
            if (!s.matches(ARG_CHARS)) return null;
            out.add(s);
        }
        return out;
    }

    public static boolean versionAtLeast(String installed, String min) {
        if (min == null || min.isEmpty()) return true;
        if (installed == null || installed.isEmpty()) return false;
        int[] a = nums(installed), b = nums(min);
        for (int i = 0; i < 4; i++) {
            if (a[i] != b[i]) return a[i] > b[i];
        }
        return true;
    }

    private static int[] nums(String v) {
        int[] out = new int[]{0, 0, 0, 0};
        try {
            String[] parts = v.split("\\.");
            for (int i = 0; i < parts.length && i < 4; i++) {
                StringBuilder d = new StringBuilder();
                for (char ch : parts[i].toCharArray()) if (Character.isDigit(ch)) d.append(ch);
                out[i] = d.length() == 0 ? 0 : Integer.parseInt(d.toString());
            }
        } catch (Throwable ignored) { }
        return out;
    }
}
