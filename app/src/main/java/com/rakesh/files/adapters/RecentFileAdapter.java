package com.rakesh.files.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.rakesh.files.R;
import com.rakesh.files.models.RecentFileItem;

import java.util.List;

public class RecentFileAdapter extends RecyclerView.Adapter<RecentFileAdapter.RecentFileViewHolder> {

    private List<RecentFileItem> recentFiles;
    private OnRecentFileClickListener clickListener;
    private boolean isScrolling = false;

    public RecentFileAdapter(List<RecentFileItem> recentFiles) {
        this.recentFiles = recentFiles;
    }

    @NonNull
    @Override
    public RecentFileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.recent_item, parent, false);
        return new RecentFileViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull RecentFileViewHolder holder, int position) {
        RecentFileItem fileItem = recentFiles.get(position);
        holder.bind(fileItem);

        // Clear animations for smooth scrolling
        holder.itemView.clearAnimation();

        // Fast animation for recent items
        if (!isScrolling) {
            holder.itemView.setAlpha(0f);
            holder.itemView.animate()
                    .alpha(1f)
                    .setDuration(150)
                    .setStartDelay(Math.min(position * 10L, 100L))
                    .start();
        } else {
            holder.itemView.setAlpha(1f);
        }

        holder.itemView.setOnClickListener(v -> {
            v.animate()
                    .scaleX(0.97f).scaleY(0.97f)
                    .setDuration(60)
                    .withEndAction(() -> v.animate()
                            .scaleX(1f).scaleY(1f)
                            .setDuration(60)
                            .withEndAction(() -> {
                                if (clickListener != null) {
                                    clickListener.onRecentFileClick(fileItem);
                                }
                            })
                            .start())
                    .start();
        });

        holder.itemView.setOnLongClickListener(v -> {
            v.animate()
                    .scaleX(0.95f).scaleY(0.95f)
                    .setDuration(80)
                    .withEndAction(() -> v.animate()
                            .scaleX(1f).scaleY(1f)
                            .setDuration(80)
                            .withEndAction(() -> {
                                if (clickListener != null) {
                                    clickListener.onRecentFileLongClick(fileItem);
                                }
                            })
                            .start())
                    .start();
            return true;
        });
    }

    public void setScrolling(boolean scrolling) {
        isScrolling = scrolling;
    }

    @Override
    public int getItemCount() {
        return recentFiles.size();
    }

    public void updateData(List<RecentFileItem> newFiles) {
        this.recentFiles = newFiles;
        notifyDataSetChanged();
    }

    static class RecentFileViewHolder extends RecyclerView.ViewHolder {
        private ImageView fileIcon;
        private TextView fileName;
        private TextView fileInfo;

        public RecentFileViewHolder(@NonNull View itemView) {
            super(itemView);
            fileIcon = itemView.findViewById(R.id.file_icon);
            fileName = itemView.findViewById(R.id.file_name);
            fileInfo = itemView.findViewById(R.id.file_info);
        }

        public void bind(RecentFileItem fileItem) {
            fileName.setText(fileItem.getFileName());

            // Build info string: size + time ago
            String info = fileItem.getFormattedSize() + " • " + fileItem.getFormattedTime();
            fileInfo.setText(info);

            // Set icon based on file type
            setFileIcon(fileItem.getFileExtension());
        }

        private void setFileIcon(String extension) {
            int iconRes = R.drawable.ic_file_default;

            if (extension == null || extension.isEmpty()) {
                fileIcon.setImageResource(iconRes);
                return;
            }

            switch (extension.toLowerCase()) {
                case "pdf":
                    iconRes = R.drawable.ic_pdf;
                    break;
                case "doc":
                case "docx":
                case "txt":
                case "rtf":
                case "xls":
                case "xlsx":
                case "ppt":
                case "pptx":
                    iconRes = R.drawable.ic_document;
                    break;
                case "jpg":
                case "jpeg":
                case "png":
                case "gif":
                case "bmp":
                case "webp":
                    iconRes = R.drawable.ic_image;
                    break;
                case "mp4":
                case "avi":
                case "mkv":
                case "mov":
                case "wmv":
                case "3gp":
                    iconRes = R.drawable.ic_video;
                    break;
                case "mp3":
                case "wav":
                case "flac":
                case "aac":
                case "m4a":
                    iconRes = R.drawable.ic_audio;
                    break;
                case "zip":
                case "rar":
                case "7z":
                case "tar":
                    iconRes = R.drawable.ic_zip;
                    break;
                case "apk":
                    iconRes = R.drawable.ic_android;
                    break;
            }

            fileIcon.setImageResource(iconRes);
        }
    }

    public interface OnRecentFileClickListener {
        void onRecentFileClick(RecentFileItem fileItem);
        void onRecentFileLongClick(RecentFileItem fileItem);
    }

    public void setOnRecentFileClickListener(OnRecentFileClickListener listener) {
        this.clickListener = listener;
    }
}