package com.rakesh.files.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.rakesh.files.R;
import com.rakesh.files.utils.FileUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class CleanupAdapter extends RecyclerView.Adapter<CleanupAdapter.ViewHolder> {

    public interface OnCleanupItemClickListener {
        void onCleanupItemClick(String category, long size, int count);
    }

    private List<CleanupItem> cleanupItems = new ArrayList<>();
    private OnCleanupItemClickListener listener;
    private boolean isScrolling = false;

    public CleanupAdapter(Map<String, Long> storageData, Map<String, Integer> fileCounts) {
        if (storageData != null) {
            for (Map.Entry<String, Long> entry : storageData.entrySet()) {
                String category = entry.getKey();
                long size = entry.getValue();
                int count = fileCounts != null ? fileCounts.getOrDefault(category, 0) : 0;

                // Only add items with size > 0
                if (size > 0) {
                    cleanupItems.add(new CleanupItem(category, size, count));
                }
            }
        }
    }

    public void setOnCleanupItemClickListener(OnCleanupItemClickListener listener) {
        this.listener = listener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_cleanup, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        CleanupItem item = cleanupItems.get(position);
        holder.categoryName.setText(item.category);
        holder.categorySize.setText(formatSizeWithCount(item.size, item.count));

        // Set icon based on category
        setCategoryIcon(holder.categoryIcon, item.category);

        // Simple fade animation for cleanup items
        if (!isScrolling) {
            holder.itemView.setAlpha(0f);
            holder.itemView.animate()
                    .alpha(1f)
                    .setDuration(200)
                    .setStartDelay(Math.min(position * 15L, 150L))
                    .start();
        } else {
            holder.itemView.setAlpha(1f);
        }

        holder.itemView.setOnClickListener(v -> {
            v.animate()
                    .scaleX(0.97f).scaleY(0.97f)
                    .setDuration(70)
                    .withEndAction(() -> v.animate()
                            .scaleX(1f).scaleY(1f)
                            .setDuration(70)
                            .withEndAction(() -> {
                                if (listener != null) {
                                    listener.onCleanupItemClick(item.category, item.size, item.count);
                                }
                            })
                            .start())
                    .start();
        });

        // Hide Clean button if size is 0
        if (item.size == 0) {
            holder.cleanupAction.setVisibility(View.GONE);
        } else {
            holder.cleanupAction.setVisibility(View.VISIBLE);
            // Simple fade for cleanup button
            holder.cleanupAction.setAlpha(0f);
            holder.cleanupAction.animate()
                    .alpha(1f)
                    .setDuration(200)
                    .setStartDelay(Math.min(position * 20L, 200L))
                    .start();
        }
    }

    public void setScrolling(boolean scrolling) {
        isScrolling = scrolling;
    }

    @Override
    public int getItemCount() {
        return cleanupItems.size();
    }

    private String formatSizeWithCount(long size, int count) {
        String sizeText = FileUtils.formatFileSize(size);
        if (count > 0) {
            return sizeText + " | " + count + " item" + (count != 1 ? "s" : "");
        } else if (size > 0) {
            return sizeText;
        }
        return "0 B";
    }

    private void setCategoryIcon(ImageView imageView, String category) {
        int iconResId = R.drawable.ic_folders; // default

        switch (category) {
            case "Apps":
                iconResId = R.drawable.ic_android;
                break;
            case "Images":
                iconResId = R.drawable.ic_image;
                break;
            case "Videos":
                iconResId = R.drawable.ic_video;
                break;
            case "Audio":
                iconResId = R.drawable.ic_audio;
                break;
            case "Documents":
                iconResId = R.drawable.ic_document;
                break;
            case "APKs":
                iconResId = R.drawable.ic_android;
                break;
            case "Archives":
                iconResId = R.drawable.ic_archive;
                break;
            case "Recently Deleted":
                iconResId = R.drawable.ic_cleanup;
                break;
            case "Other Files":
                iconResId = R.drawable.ic_file_default;
                break;
            case "System":
            case "System Other":
                iconResId = R.drawable.ic_system;
                break;
        }

        imageView.setImageResource(iconResId);
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {
        ImageView categoryIcon;
        TextView categoryName;
        TextView categorySize;
        TextView cleanupAction;

        public ViewHolder(@NonNull View itemView) {
            super(itemView);
            categoryIcon = itemView.findViewById(R.id.category_icon);
            categoryName = itemView.findViewById(R.id.category_name);
            categorySize = itemView.findViewById(R.id.category_size);
            cleanupAction = itemView.findViewById(R.id.cleanup_action);
        }
    }

    private static class CleanupItem {
        String category;
        long size;
        int count;

        CleanupItem(String category, long size, int count) {
            this.category = category;
            this.size = size;
            this.count = count;
        }
    }
}