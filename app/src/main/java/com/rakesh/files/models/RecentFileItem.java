package com.rakesh.files.models;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;

public class RecentFileItem {
    private File file;
    private String fileName;
    private String filePath;
    private long fileSize;
    private long lastModified;
    private String fileExtension;

    public RecentFileItem(File file) {
        this.file = file;
        this.fileName = file.getName();
        this.filePath = file.getAbsolutePath();
        this.fileSize = file.length();
        this.lastModified = file.lastModified();
        this.fileExtension = getFileExtension(fileName);
    }

    public File getFile() {
        return file;
    }

    public String getFileName() {
        return fileName;
    }

    public String getFilePath() {
        return filePath;
    }

    public long getFileSize() {
        return fileSize;
    }

    public long getLastModified() {
        return lastModified;
    }

    public String getFileExtension() {
        return fileExtension;
    }

    public String getFormattedSize() {
        return formatFileSize(fileSize);
    }

    public String getFormattedTime() {
        return formatTimeAgo(lastModified);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RecentFileItem that = (RecentFileItem) o;
        return filePath.equals(that.filePath) &&
                lastModified == that.lastModified;
    }

    @Override
    public int hashCode() {
        return Objects.hash(filePath, lastModified);
    }

    @Override
    public String toString() {
        return "RecentFileItem{" +
                "fileName='" + fileName + '\'' +
                ", filePath='" + filePath + '\'' +
                ", lastModified=" + lastModified +
                '}';
    }

    private String getFileExtension(String fileName) {
        if (fileName == null) return "";
        int lastDot = fileName.lastIndexOf('.');
        if (lastDot > 0 && lastDot < fileName.length() - 1) {
            return fileName.substring(lastDot + 1).toLowerCase();
        }
        return "";
    }

    private String formatFileSize(long size) {
        if (size <= 0) return "0 B";

        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return String.format("%.1f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }

    private String formatTimeAgo(long timestamp) {
        long now = System.currentTimeMillis();
        long diff = now - timestamp;

        if (diff < 60 * 1000) { // Less than 1 minute
            return "Just now";
        } else if (diff < 60 * 60 * 1000) { // Less than 1 hour
            long minutes = diff / (60 * 1000);
            return minutes + " min ago";
        } else if (diff < 24 * 60 * 60 * 1000) { // Less than 1 day
            long hours = diff / (60 * 60 * 1000);
            return hours + "h ago";
        } else if (diff < 7 * 24 * 60 * 60 * 1000) { // Less than 1 week
            long days = diff / (24 * 60 * 60 * 1000);
            return days + "d ago";
        } else {
            SimpleDateFormat dateFormat = new SimpleDateFormat("MMM dd", Locale.getDefault());
            return dateFormat.format(new Date(timestamp));
        }
    }
}