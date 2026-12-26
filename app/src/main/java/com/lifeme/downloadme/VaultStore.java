package com.lifeme.downloadme;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The hidden vault. Files live in the app's no-backup private directory: not readable by the
 * gallery or a file manager, never uploaded by Android's automatic backup, and gone if the app
 * is uninstalled or its data is cleared. Nothing here touches the downloads list.
 */
public class VaultStore {

    private static File dir(Context c) {
        File d = new File(c.getNoBackupFilesDir(), "vault");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    private static File index(Context c) { return new File(dir(c), "index.json"); }

    public static File file(Context c, VaultItem it) { return new File(dir(c), it.id + "." + it.ext); }

    public static List<VaultItem> list(Context c) {
        List<VaultItem> out = new ArrayList<>();
        try {
            File f = index(c);
            if (!f.exists()) return out;
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            JSONArray arr = new JSONArray(s);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                VaultItem v = VaultItem.fromJson(o);
                if (file(c, v).exists()) out.add(v);
            }
        } catch (Throwable ignored) { }
        return out;
    }

    private static void save(Context c, List<VaultItem> items) {
        try {
            JSONArray arr = new JSONArray();
            for (VaultItem v : items) arr.put(v.toJson());
            FileOutputStream fos = new FileOutputStream(index(c));
            fos.write(arr.toString().getBytes(StandardCharsets.UTF_8));
            fos.close();
        } catch (Throwable ignored) { }
    }

    public static String extFromName(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot >= name.length() - 1) return "";
        String e = name.substring(dot + 1).toLowerCase();
        return e.matches("[a-z0-9]{2,5}") ? e : "";
    }

    public static String mimeForName(String name) {
        String e = extFromName(name);
        if (e.equals("mp3")) return "audio/mpeg";
        if (e.equals("m4a")) return "audio/mp4";
        if (e.equals("aac")) return "audio/aac";
        if (e.equals("ogg") || e.equals("opus")) return "audio/ogg";
        if (e.equals("wav")) return "audio/wav";
        if (e.equals("flac")) return "audio/flac";
        if (e.equals("mp4") || e.equals("m4v")) return "video/mp4";
        if (e.equals("webm")) return "video/webm";
        if (e.equals("mkv")) return "video/x-matroska";
        if (e.equals("mov")) return "video/quicktime";
        if (e.equals("png")) return "image/png";
        if (e.equals("webp")) return "image/webp";
        if (e.equals("gif")) return "image/gif";
        return "image/jpeg";
    }

    /** Copies an already-open stream into the vault and indexes it. */
    public static VaultItem importStream(Context c, String displayName, String mime, InputStream in) throws Exception {
        if (in == null) throw new Exception("cannot open");
        boolean video = mime.startsWith("video");
        boolean audio = mime.startsWith("audio");
        String ext = extFromName(displayName);
        if (ext.isEmpty()) ext = extFor(mime, Uri.parse("file:///" + (displayName == null ? "x" : displayName)));
        String id = UUID.randomUUID().toString().replace("-", "");
        File dest = new File(dir(c), id + "." + ext);
        FileOutputStream out = new FileOutputStream(dest);
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
        out.close();
        in.close();

        VaultItem v = new VaultItem();
        v.id = id;
        v.ext = ext;
        v.mime = mime;
        v.video = video;
        v.audio = audio;
        v.size = dest.length();
        v.addedAt = System.currentTimeMillis();
        v.name = displayName == null || displayName.isEmpty() ? ("item." + ext) : displayName;
        List<VaultItem> items = list(c);
        items.add(0, v);
        save(c, items);
        return v;
    }

    public static VaultItem importUri(Context c, Uri uri) throws Exception {
        ContentResolver cr = c.getContentResolver();
        String mime = cr.getType(uri);
        if (mime == null) mime = "";
        boolean video = mime.startsWith("video");
        boolean audio = mime.startsWith("audio");
        String ext = extFor(mime, uri);
        String id = UUID.randomUUID().toString().replace("-", "");
        File dest = new File(dir(c), id + "." + ext);

        InputStream in = cr.openInputStream(uri);
        if (in == null) throw new Exception("cannot open");
        FileOutputStream out = new FileOutputStream(dest);
        byte[] buf = new byte[64 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
        out.close();
        in.close();

        VaultItem v = new VaultItem();
        v.id = id;
        v.ext = ext;
        v.mime = mime;
        v.video = video;
        v.audio = audio;
        v.size = dest.length();
        v.addedAt = System.currentTimeMillis();
        v.name = displayName(cr, uri, video ? "video" : (audio ? "audio" : "photo"));
        List<VaultItem> items = list(c);
        items.add(0, v);
        save(c, items);
        return v;
    }

    public static void delete(Context c, VaultItem v) {
        try { file(c, v).delete(); } catch (Throwable ignored) { }
        List<VaultItem> items = list(c);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).id.equals(v.id)) { items.remove(i); break; }
        }
        save(c, items);
    }

    private static String displayName(ContentResolver cr, Uri uri, String fallback) {
        Cursor cur = null;
        try {
            cur = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (cur != null && cur.moveToFirst()) {
                int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (i >= 0) {
                    String s = cur.getString(i);
                    if (s != null && !s.isEmpty()) return s;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (cur != null) try { cur.close(); } catch (Throwable ignored) { }
        }
        return fallback;
    }

    private static String extFor(String mime, Uri uri) {
        if (mime.contains("jpeg")) return "jpg";
        if (mime.contains("png")) return "png";
        if (mime.contains("webp")) return "webp";
        if (mime.contains("gif")) return "gif";
        if (mime.contains("heic")) return "heic";
        if (mime.contains("mp4")) return "mp4";
        if (mime.contains("3gpp")) return "3gp";
        if (mime.contains("webm")) return "webm";
        if (mime.contains("quicktime")) return "mov";
        if (mime.contains("mkv")) return "mkv";
        if (mime.contains("mpeg")) return "mp3";
        if (mime.contains("audio/mp4") || mime.contains("x-m4a")) return "m4a";
        if (mime.contains("ogg")) return "ogg";
        if (mime.contains("wav") || mime.contains("x-wav")) return "wav";
        if (mime.contains("flac")) return "flac";
        if (mime.contains("aac")) return "aac";
        if (mime.contains("opus")) return "opus";
        String last = uri.getLastPathSegment();
        if (last != null) {
            int dot = last.lastIndexOf('.');
            if (dot > 0 && dot < last.length() - 1) {
                String e = last.substring(dot + 1).toLowerCase();
                if (e.matches("[a-z0-9]{2,5}")) return e;
            }
        }
        if (mime.startsWith("video")) return "mp4";
        if (mime.startsWith("audio")) return "m4a";
        return "jpg";
    }

    public static String mimeFor(VaultItem v) {
        if (v.mime != null && !v.mime.isEmpty()) return v.mime;
        if (v.video) return "video/mp4";
        if (v.audio) return "audio/mpeg";
        return "image/jpeg";
    }
}
