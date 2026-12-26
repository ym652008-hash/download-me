package com.lifeme.downloadme;

import org.json.JSONObject;

public class DownloadItem {
    public static final int QUEUED = 0, RUNNING = 1, DONE = 2, FAILED = 3, CANCELED = 4;

    public String id = "";
    public String url = "";
    public String title = "";
    public String thumb = "";
    public String label = "";
    public String selector = "";
    public String audioFmt = "";
    public String fileName = "";
    public String error = "";
    public String errorDetail = "";
    public String note = "";
    public boolean direct = false;
    public String referer = "";
    public String speed = "";
    public int kind = 0; // 0 video, 1 audio
    public int status = QUEUED;
    public float progress = 0f;
    public long totalBytes = 0L;
    public long createdAt = 0L;

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id); o.put("url", url); o.put("title", title); o.put("thumb", thumb);
            o.put("label", label); o.put("selector", selector); o.put("audioFmt", audioFmt);
            o.put("fileName", fileName); o.put("error", error); o.put("errorDetail", errorDetail); o.put("note", note); o.put("direct", direct); o.put("referer", referer); o.put("kind", kind);
            o.put("status", status); o.put("totalBytes", totalBytes); o.put("createdAt", createdAt);
        } catch (Exception ignored) { }
        return o;
    }

    public static DownloadItem fromJson(JSONObject o) {
        DownloadItem it = new DownloadItem();
        it.id = o.optString("id", "");
        it.url = o.optString("url", "");
        it.title = o.optString("title", "");
        it.thumb = o.optString("thumb", "");
        it.label = o.optString("label", "");
        it.selector = o.optString("selector", "");
        it.audioFmt = o.optString("audioFmt", "");
        it.fileName = o.optString("fileName", "");
        it.error = o.optString("error", "");
        it.errorDetail = o.optString("errorDetail", "");
        it.note = o.optString("note", "");
        it.direct = o.optBoolean("direct", false);
        it.referer = o.optString("referer", "");
        it.kind = o.optInt("kind", 0);
        it.status = o.optInt("status", QUEUED);
        it.totalBytes = o.optLong("totalBytes", 0L);
        it.createdAt = o.optLong("createdAt", 0L);
        return it;
    }
}
