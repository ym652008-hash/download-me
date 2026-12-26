package com.lifeme.downloadme;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.util.LruCache;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.List;

public class VaultAdapter extends RecyclerView.Adapter<VaultAdapter.VH> {

    public interface OnTap { void onTap(VaultItem item); }

    private final List<VaultItem> data;
    private final OnTap cb;
    private static final LruCache<String, Bitmap> cache = new LruCache<>(32);

    public VaultAdapter(List<VaultItem> data, OnTap cb) {
        this.data = data;
        this.cb = cb;
    }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_vault, parent, false);
        return new VH(v);
    }

    @Override public void onBindViewHolder(@NonNull VH h, int position) {
        final VaultItem it = data.get(position);
        h.thumb.setImageDrawable(null);
        h.type.setVisibility(it.video ? View.VISIBLE : View.GONE);
        if (it.audio) {
            h.thumb.setScaleType(ImageView.ScaleType.CENTER);
            h.thumb.setImageResource(R.drawable.ic_music);
            h.itemView.setOnClickListener(v -> cb.onTap(it));
            return;
        }
        h.thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        h.thumb.setTag(it.id);
        final File f = VaultStore.file(h.itemView.getContext(), it);
        final String key = it.id;
        Bitmap cached = cache.get(key);
        if (cached != null) {
            h.thumb.setImageBitmap(cached);
        } else {
            new Thread(() -> {
                Bitmap bm = null;
                try {
                    if (it.video) {
                        MediaMetadataRetriever r = new MediaMetadataRetriever();
                        r.setDataSource(f.getAbsolutePath());
                        bm = r.getFrameAtTime(0);
                        r.release();
                    } else {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inSampleSize = 4;
                        bm = BitmapFactory.decodeFile(f.getAbsolutePath(), o);
                    }
                } catch (Throwable ignored) { }
                final Bitmap out = bm;
                if (out != null) {
                    cache.put(key, out);
                    h.thumb.post(() -> {
                        if (key.equals(h.thumb.getTag())) h.thumb.setImageBitmap(out);
                    });
                }
            }).start();
        }
        h.itemView.setOnClickListener(v -> cb.onTap(it));
    }

    @Override public int getItemCount() { return data.size(); }

    static class VH extends RecyclerView.ViewHolder {
        ImageView thumb, type;
        VH(View v) {
            super(v);
            thumb = v.findViewById(R.id.iv_vault);
            type = v.findViewById(R.id.iv_vault_type);
        }
    }
}
