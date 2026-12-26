package com.lifeme.downloadme;

import java.util.Locale;

public class Fmt {
    public static String size(long b) {
        if (b <= 0) return "";
        String[] u = {"B", "KB", "MB", "GB", "TB"};
        int i = 0;
        double v = b;
        while (v >= 1024 && i < u.length - 1) { v /= 1024; i++; }
        if (i == 0) return (long) v + " B";
        return String.format(Locale.US, v >= 100 ? "%.0f %s" : v >= 10 ? "%.1f %s" : "%.2f %s", v, u[i]);
    }
    public static String duration(int sec) {
        if (sec <= 0) return "";
        int h = sec / 3600, m = (sec % 3600) / 60, s = sec % 60;
        if (h > 0) return String.format(Locale.US, "%d:%02d:%02d", h, m, s);
        return String.format(Locale.US, "%d:%02d", m, s);
    }
}
