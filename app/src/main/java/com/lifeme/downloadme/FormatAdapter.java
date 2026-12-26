package com.lifeme.downloadme;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class FormatAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {

    public interface OnPick { void onPick(Formats.Option o); }

    private static final int TYPE_HEADER = 0, TYPE_ITEM = 1;

    private final List<Object> data;
    private final OnPick cb;

    public FormatAdapter(List<Object> data, OnPick cb) {
        this.data = data;
        this.cb = cb;
    }

    @Override public int getItemViewType(int position) {
        return data.get(position) instanceof String ? TYPE_HEADER : TYPE_ITEM;
    }

    @NonNull @Override public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == TYPE_HEADER) {
            TextView tv = new TextView(parent.getContext());
            tv.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            float d = parent.getResources().getDisplayMetrics().density;
            tv.setPadding(0, (int) (10 * d), 0, (int) (8 * d));
            tv.setTextSize(12f);
            tv.setTypeface(Typeface.DEFAULT_BOLD);
            tv.setGravity(Gravity.START);
            tv.setTextColor(parent.getContext().getColor(R.color.muted));
            return new HeaderVH(tv);
        }
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_format, parent, false);
        return new ItemVH(v);
    }

    @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
        Object row = data.get(position);
        if (holder instanceof HeaderVH) {
            ((HeaderVH) holder).tv.setText((String) row);
            return;
        }
        final Formats.Option o = (Formats.Option) row;
        ItemVH h = (ItemVH) holder;
        h.label.setText(o.label);
        h.sub.setText(o.sub);
        h.size.setText(Fmt.size(o.size));
        h.icon.setImageResource(o.kind == 1 ? R.drawable.ic_music : R.drawable.ic_video);
        if (o.primary) {
            h.itemView.setBackgroundResource(R.drawable.btn_gradient);
            h.label.setTextColor(h.itemView.getContext().getColor(R.color.white));
            h.sub.setTextColor(h.itemView.getContext().getColor(R.color.white));
            h.size.setTextColor(h.itemView.getContext().getColor(R.color.white));
            h.icon.setColorFilter(h.itemView.getContext().getColor(R.color.white));
        }
        h.itemView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cb.onPick(o); }
        });
    }

    @Override public int getItemCount() { return data.size(); }

    static class HeaderVH extends RecyclerView.ViewHolder {
        TextView tv;
        HeaderVH(TextView v) { super(v); tv = v; }
    }

    static class ItemVH extends RecyclerView.ViewHolder {
        TextView label, sub, size;
        ImageView icon;
        ItemVH(View v) {
            super(v);
            label = v.findViewById(R.id.tv_label);
            sub = v.findViewById(R.id.tv_sub);
            size = v.findViewById(R.id.tv_size);
            icon = v.findViewById(R.id.iv_kind);
        }
    }
}
