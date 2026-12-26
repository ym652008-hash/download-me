package com.lifeme.downloadme;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;

public class DownloadAdapter extends RecyclerView.Adapter<DownloadAdapter.VH> {

    public interface Actions {
        void onCancel(DownloadItem it);
        void onRetry(DownloadItem it);
        void onOpen(DownloadItem it);
    }

    private final List<DownloadItem> data;
    private final Actions actions;

    public DownloadAdapter(List<DownloadItem> data, Actions actions) {
        this.data = data;
        this.actions = actions;
    }

    @NonNull @Override public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_download, parent, false);
        return new VH(v);
    }

    @Override public void onBindViewHolder(@NonNull VH h, int position) {
        final DownloadItem it = data.get(position);
        h.title.setText(it.title == null || it.title.isEmpty() ? it.url : it.title);
        Thumbs.load(h.thumb, it.thumb);

        int p = (int) Math.max(0, Math.min(100, it.progress));
        h.pb.setProgress(p);

        String status;
        switch (it.status) {
            case DownloadItem.RUNNING:
                status = h.itemView.getContext().getString(R.string.downloading) + " " + p + "%";
                if (it.speed != null && !it.speed.isEmpty()) status += " · " + it.speed;
                break;
            case DownloadItem.DONE:
                status = h.itemView.getContext().getString(R.string.done) + (it.fileName.isEmpty() ? "" : " · " + it.fileName);
                break;
            case DownloadItem.FAILED:
                if ("unsupported".equals(it.error)) status = h.itemView.getContext().getString(R.string.unsupported_short);
                else if ("interrupted".equals(it.error)) status = h.itemView.getContext().getString(R.string.failed);
                else if ("no folder".equals(it.error)) status = h.itemView.getContext().getString(R.string.need_folder);
                else status = h.itemView.getContext().getString(R.string.failed) + (it.error.isEmpty() ? "" : " · " + it.error);
                break;
            case DownloadItem.CANCELED:
                status = h.itemView.getContext().getString(R.string.canceled);
                break;
            default:
                status = h.itemView.getContext().getString(R.string.queued);
        }
        String line = status;
        if (it.label != null && !it.label.isEmpty()) line = line + " · " + it.label;
        if (it.status == DownloadItem.FAILED && it.errorDetail != null && !it.errorDetail.isEmpty()
                && !it.errorDetail.equals(it.error)) {
            line = line + "\n" + it.errorDetail;
        }
        h.status.setText(line);

        if (it.status == DownloadItem.RUNNING || it.status == DownloadItem.QUEUED) {
            h.action.setImageResource(R.drawable.ic_close);
            h.action.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { actions.onCancel(it); }
            });
        } else if (it.status == DownloadItem.DONE) {
            h.action.setImageResource(R.drawable.ic_video);
            h.action.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { actions.onOpen(it); }
            });
        } else {
            h.action.setImageResource(R.drawable.ic_refresh);
            h.action.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { actions.onRetry(it); }
            });
        }
    }

    @Override public int getItemCount() { return data.size(); }

    static class VH extends RecyclerView.ViewHolder {
        TextView title, status;
        ImageView thumb;
        ImageButton action;
        ProgressBar pb;
        VH(View v) {
            super(v);
            title = v.findViewById(R.id.tv_title);
            status = v.findViewById(R.id.tv_status);
            thumb = v.findViewById(R.id.iv_thumb);
            action = v.findViewById(R.id.btn_action);
            pb = v.findViewById(R.id.pb);
        }
    }
}
