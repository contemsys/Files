package com.rakesh.files.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.rakesh.files.R;
import com.rakesh.files.models.FileItem;
import com.rakesh.files.utils.RecyclerViewAnimator;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class FileAdapter extends RecyclerView.Adapter<FileAdapter.FileViewHolder> {

    private List<FileItem> fileList;
    private FileClickListener clickListener;
    private boolean isScrolling = false;

    public FileAdapter(List<FileItem> fileList, FileClickListener clickListener) {
        this.fileList = fileList;
        this.clickListener = clickListener;
    }

    @NonNull
    @Override
    public FileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_folder, parent, false);
        return new FileViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull FileViewHolder holder, int position) {
        FileItem fileItem = fileList.get(position);
        holder.bind(fileItem);

        // Clear any previous animations for better scrolling
        holder.itemView.clearAnimation();

        // Only animate visible items (not during fast scroll)
        if (!isScrolling) {
            RecyclerViewAnimator.animateItemAppearanceOptimized(holder, position);
        } else {
            // During scroll, just make sure item is visible
            holder.itemView.setAlpha(1f);
            holder.itemView.setTranslationY(0f);
        }

        holder.itemView.setOnClickListener(v -> {
            RecyclerViewAnimator.animateItemClickFast(v);

            if (clickListener != null) {
                // Very short delay for animation
                v.postDelayed(() -> clickListener.onFileClick(fileItem), 80);
            }
        });

        holder.itemView.setOnLongClickListener(v -> {
            RecyclerViewAnimator.animateItemClickFast(v);

            if (clickListener != null) {
                v.postDelayed(() -> {
                    clickListener.onFileLongClick(fileItem);
                }, 80);
                return true;
            }
            return false;
        });
    }

    public void setScrolling(boolean scrolling) {
        isScrolling = scrolling;
    }

    @Override
    public int getItemCount() {
        return fileList.size();
    }

    public void updateData(List<FileItem> newList) {
        fileList = newList;
        notifyDataSetChanged();
    }

    static class FileViewHolder extends RecyclerView.ViewHolder {
        private ImageView fileIcon;
        private TextView fileName;
        private TextView fileDetails;

        public FileViewHolder(@NonNull View itemView) {
            super(itemView);
            fileIcon = itemView.findViewById(R.id.folder_icon);
            fileName = itemView.findViewById(R.id.folder_name);
            fileDetails = itemView.findViewById(R.id.folder_details);
        }

        public void bind(FileItem fileItem) {
            fileName.setText(fileItem.getName());

            if (fileItem.isDirectory()) {
                fileIcon.setImageResource(R.drawable.ic_folders);
                fileDetails.setText("Folder • " + fileItem.getFormattedDate());
            } else {
                setFileIcon(fileItem);
                String dateTime = formatDateTime(fileItem.getLastModified());
                fileDetails.setText(fileItem.getFormattedSize() + " • " + dateTime);
            }
        }

        private void setFileIcon(FileItem fileItem) {
            String fileType = fileItem.getType();
            int iconRes = R.drawable.ic_file_default;

            switch (fileType) {
                case "pdf":
                    iconRes = R.drawable.ic_pdf;
                    break;
                case "word":
                    iconRes = R.drawable.ic_word;
                    break;
                case "excel":
                    iconRes = R.drawable.ic_excel;
                    break;
                case "powerpoint":
                    iconRes = R.drawable.ic_powerpoint;
                    break;
                case "text":
                    iconRes = R.drawable.ic_text;
                    break;
                case "ebook":
                    iconRes = R.drawable.ic_ebook;
                    break;
                case "onenote":
                    iconRes = R.drawable.ic_onenote;
                    break;
                case "visio":
                    iconRes = R.drawable.ic_visio;
                    break;
                case "publisher":
                    iconRes = R.drawable.ic_publisher;
                    break;
                case "access":
                    iconRes = R.drawable.ic_access;
                    break;
                case "image":
                    iconRes = R.drawable.ic_image;
                    break;
                case "design":
                    iconRes = R.drawable.ic_design;
                    break;
                case "rawimage":
                    iconRes = R.drawable.ic_cat_images;
                    break;
                case "video":
                    iconRes = R.drawable.ic_video;
                    break;
                case "audio":
                    iconRes = R.drawable.ic_audio;
                    break;
                case "archive":
                    iconRes = R.drawable.ic_archive;
                    break;
                case "android":
                    iconRes = R.drawable.ic_android;
                    break;
                case "code":
                    iconRes = R.drawable.ic_code;
                    break;
                case "config":
                    iconRes = R.drawable.ic_config;
                    break;
                case "database":
                    iconRes = R.drawable.ic_database;
                    break;
                case "executable":
                    iconRes = R.drawable.ic_executable;
                    break;
                case "font":
                    iconRes = R.drawable.ic_font;
                    break;
                case "system":
                    iconRes = R.drawable.ic_system;
                    break;
                case "log":
                    iconRes = R.drawable.ic_log;
                    break;
                case "diskimage":
                    iconRes = R.drawable.ic_disk_image;
                    break;
                case "opendocument":
                    iconRes = R.drawable.ic_opendocument;
                    break;
                case "appleoffice":
                    iconRes = R.drawable.ic_apple_office;
                    break;
                case "folder":
                    iconRes = R.drawable.ic_folders;
                    break;
                default:
                    iconRes = R.drawable.ic_file_default;
                    break;
            }

            fileIcon.setImageResource(iconRes);
        }

        private String formatDateTime(long timestamp) {
            SimpleDateFormat sdf = new SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault());
            return sdf.format(new Date(timestamp));
        }
    }

    public interface FileClickListener {
        void onFileClick(FileItem fileItem);
        void onFileLongClick(FileItem fileItem);
    }
}