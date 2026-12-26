package com.lifeme.downloadme;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class FormatAdapter extends RecyclerView.Adapter<FormatAdapter.VH> {

    public interface OnPick { void onPick(Formats.Option o); }

    private final List<Formats.Option> data;
    private final OnPick cb;

    public FormatAdapter(List<Formats.Option> data, OnPick cb) {
        this.data = data;
        this.cb = cb;
    }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_format, parent, false);
        return new VH(v);
    }

    @Override public void onBindViewHolder(@NonNull VH h, int position) {
        final Formats.Option o = data.get(position);
        h.label.setText(o.label);
        h.sub.setText(o.sub);
        h.size.setText(Fmt.size(o.size));
        h.icon.setImageResource(o.kind == 1 ? R.drawable.ic_music : R.drawable.ic_video);
        h.itemView.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { cb.onPick(o); }
        });
    }

    @Override public int getItemCount() { return data.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView label, sub, size;
        ImageView icon;
        VH(View v) {
            super(v);
            label = v.findViewById(R.id.tv_label);
            sub = v.findViewById(R.id.tv_sub);
            size = v.findViewById(R.id.tv_size);
            icon = v.findViewById(R.id.iv_kind);
        }
    }
}
