package com.lifeme.downloadme;

import android.content.Context;
import android.content.SharedPreferences;

public class Prefs {
    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("downloadme", Context.MODE_PRIVATE);
    }
    public static String lang(Context c) { return sp(c).getString("lang", "ar"); }
    public static void setLang(Context c, String v) { sp(c).edit().putString("lang", v).apply(); }
    public static String folderUri(Context c) { return sp(c).getString("folder_uri", null); }
    public static void setFolderUri(Context c, String v) { sp(c).edit().putString("folder_uri", v).apply(); }
    public static String folderName(Context c) { return sp(c).getString("folder_name", ""); }
    public static void setFolderName(Context c, String v) { sp(c).edit().putString("folder_name", v).apply(); }
    public static String vaultPin(Context c) { return sp(c).getString("vault_pin", ""); }
    public static void setVaultPin(Context c, String v) { sp(c).edit().putString("vault_pin", v).apply(); }
    public static String lastError(Context c) { return sp(c).getString("last_error", ""); }
    public static void setLastError(Context c, String v) { sp(c).edit().putString("last_error", v).apply(); }
    public static long lastEngineUpdate(Context c) { return sp(c).getLong("last_engine_update", 0L); }
    public static void setLastEngineUpdate(Context c, long v) { sp(c).edit().putLong("last_engine_update", v).apply(); }
}
