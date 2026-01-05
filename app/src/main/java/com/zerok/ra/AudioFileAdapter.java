package com.zerok.ra;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.io.File;
import java.util.List;

public class AudioFileAdapter extends RecyclerView.Adapter<AudioFileAdapter.ViewHolder> {
    private List<String> filePaths;
    private OnPlayClickListener listener;

    public interface OnPlayClickListener {
        void onPlayClick(String filePath);
    }

    public AudioFileAdapter(List<String> filePaths, OnPlayClickListener listener) {
        this.filePaths = filePaths;
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_audio_file, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        String filePath = filePaths.get(position);
        File file = new File(filePath);

        holder.fileNameTextView.setText(file.getName());
        holder.fileSizeTextView.setText(formatFileSize(file.length()));

        holder.playButton.setOnClickListener(v -> {
            if (listener != null) {
                listener.onPlayClick(filePath);
            }
        });
    }

    @Override
    public int getItemCount() {
        return filePaths.size();
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        TextView fileNameTextView;
        TextView fileSizeTextView;
        Button playButton;

        ViewHolder(View itemView) {
            super(itemView);
            fileNameTextView = itemView.findViewById(R.id.text_file_name);
            fileSizeTextView = itemView.findViewById(R.id.text_file_size);
            playButton = itemView.findViewById(R.id.button_play);
        }
    }

    private String formatFileSize(long size) {
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format("%.1f KB", size / 1024.0);
        return String.format("%.1f MB", size / (1024.0 * 1024.0));
    }
}
