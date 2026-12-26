package com.lifeme.downloadme;

import android.content.Context;

import com.yausername.youtubedl_android.mapper.VideoFormat;
import com.yausername.youtubedl_android.mapper.VideoInfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class Formats {

    public static class Option {
        public String label = "";
        public String sub = "";
        public String selector = "";
        public String audioFmt = "";
        public int kind = 0; // 0 video, 1 audio
        public long size = 0L;
        public boolean primary = false;
        public int height = 0;

        public Option(String label, String sub, String selector, int kind, long size, String audioFmt) {
            this.label = label; this.sub = sub; this.selector = selector;
            this.kind = kind; this.size = size; this.audioFmt = audioFmt;
        }
    }

    private static int score(VideoFormat f) {
        int s = f.getTbr();
        String v = f.getVcodec() == null ? "" : f.getVcodec();
        if (v.startsWith("avc1")) s += 3000;
        else if (v.startsWith("vp9") || v.startsWith("vp09")) s += 2000;
        else if (v.startsWith("av01")) s += 500;
        return s;
    }

    private static long sizeOf(VideoFormat f) {
        return f.getFileSize() > 0 ? f.getFileSize() : f.getFileSizeApproximate();
    }

    public static List<Option> build(Context c, VideoInfo info) {
        List<Option> out = new ArrayList<>();
        RemoteConfig cfg = RemoteConfig.peek();
        String bestSel = cfg != null ? cfg.bestSelector : "bv*+ba/bv*";
        String heightTpl = cfg != null ? cfg.heightSelector : "bv*[height<=%d]+ba/bv*[height<=%d]/bv*+ba/bv*";
        String m4aSel = cfg != null ? cfg.audioM4a : "bestaudio[ext=m4a]/bestaudio/best";
        String mp3Sel = cfg != null ? cfg.audioMp3 : "bestaudio/best";
        Option bestOption = new Option(c.getString(R.string.best_quality), c.getString(R.string.best_quality_sub),
                bestSel, 0, 0L, "");
        bestOption.primary = true;
        out.add(bestOption);

        List<VideoFormat> list = info.getFormats();
        if (list != null) {
            TreeMap<Integer, VideoFormat> best = new TreeMap<>(Collections.<Integer>reverseOrder());
            long audioSize = 0L;
            VideoFormat bestAudio = null;
            for (VideoFormat f : list) {
                if (f == null) continue;
                String v = f.getVcodec() == null ? "" : f.getVcodec();
                String a = f.getAcodec() == null ? "" : f.getAcodec();
                boolean hasVideo = !v.equals("none") && !v.isEmpty() && f.getHeight() > 0;
                boolean hasAudio = !a.equals("none") && !a.isEmpty();
                if (!hasVideo && hasAudio) {
                    if (bestAudio == null || f.getAbr() > bestAudio.getAbr()) bestAudio = f;
                }
                if (!hasVideo) continue;
                VideoFormat cur = best.get(f.getHeight());
                if (cur == null || score(f) > score(cur)) best.put(f.getHeight(), f);
            }
            if (bestAudio != null) audioSize = sizeOf(bestAudio);
            for (Map.Entry<Integer, VideoFormat> e : best.entrySet()) {
                VideoFormat f = e.getValue();
                String a = f.getAcodec() == null ? "" : f.getAcodec();
                boolean muxed = !a.equals("none") && !a.isEmpty();
                int h = e.getKey();
                String sel = String.format(heightTpl, h, h);
                String label = h + "p";
                if (f.getFps() > 30) label += " " + f.getFps() + "fps";
                long sz = sizeOf(f);
                if (!muxed && sz > 0) sz += audioSize;
                Option o = new Option(label, c.getString(muxed ? R.string.video_plus_audio : R.string.video_merge_audio),
                        sel, 0, sz, "");
                o.height = h;
                out.add(o);
            }
            out.add(new Option(c.getString(R.string.audio_m4a), c.getString(R.string.audio_m4a_sub),
                    m4aSel, 1, audioSize, "m4a"));
            out.add(new Option(c.getString(R.string.audio_mp3), c.getString(R.string.audio_mp3_sub),
                    mp3Sel, 1, audioSize, "mp3"));
        } else {
            out.add(new Option(c.getString(R.string.audio_m4a), c.getString(R.string.audio_m4a_sub),
                    m4aSel, 1, 0L, "m4a"));
            out.add(new Option(c.getString(R.string.audio_mp3), c.getString(R.string.audio_mp3_sub),
                    mp3Sel, 1, 0L, "mp3"));
        }
        return out;
    }
}
