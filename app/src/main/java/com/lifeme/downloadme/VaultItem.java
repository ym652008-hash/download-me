package com.lifeme.downloadme;

import org.json.JSONObject;

public class VaultItem {
    public String id = "";
    public String name = "";
    public String ext = "";
    public String mime = "";
    public boolean video = false;
    public boolean audio = false;
    public long size = 0L;
    public long addedAt = 0L;

    public JSONObject toJson() {
        JSONObject o = new JSONObject();
        try {
            o.put("id", id); o.put("name", name); o.put("ext", ext); o.put("mime", mime);
            o.put("video", video); o.put("audio", audio); o.put("size", size); o.put("addedAt", addedAt);
        } catch (Exception ignored) { }
        return o;
    }

    public static VaultItem fromJson(JSONObject o) {
        VaultItem v = new VaultItem();
        v.id = o.optString("id", "");
        v.name = o.optString("name", "");
        v.ext = o.optString("ext", "");
        v.mime = o.optString("mime", "");
        v.video = o.optBoolean("video", false);
        v.audio = o.optBoolean("audio", false);
        v.size = o.optLong("size", 0);
        v.addedAt = o.optLong("addedAt", 0);
        return v;
    }
}
