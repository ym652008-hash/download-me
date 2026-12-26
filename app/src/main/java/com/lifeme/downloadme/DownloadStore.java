package com.lifeme.downloadme;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class DownloadStore {
    private static File file(Context c) { return new File(c.getFilesDir(), "downloads.json"); }

    public static void save(Context c, List<DownloadItem> items) {
        try {
            JSONArray arr = new JSONArray();
            for (DownloadItem it : items) arr.put(it.toJson());
            FileOutputStream fos = new FileOutputStream(file(c));
            fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            fos.close();
        } catch (Exception ignored) { }
    }

    public static List<DownloadItem> load(Context c) {
        List<DownloadItem> out = new ArrayList<>();
        try {
            File f = file(c);
            if (!f.exists()) return out;
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(DownloadItem.fromJson(o));
            }
        } catch (Exception ignored) { }
        return out;
    }
}
