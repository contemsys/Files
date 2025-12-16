package com.rakesh.files.utils;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Environment;
import android.os.StatFs;
import android.util.Log;

import java.io.File;
import java.util.Map;

public class StorageAnalyzer {

    public static class StorageResult {
        public long total;
        public long used;
        public long free;

        /** USER DATA **/
        public long apps;
        public long images;
        public long videos;
        public long audio;
        public long documents;
        public long apks;
        public long archives;
        public long trash;
        public long otherFiles;

        /** FILE COUNTS **/
        public int appsCount;
        public int imagesCount;
        public int videosCount;
        public int audioCount;
        public int documentsCount;
        public int apksCount;
        public int archivesCount;
        public int trashCount;

        /** SYSTEM DATA **/
        public long system;
        public long systemOther;
    }

    private static class FolderResult {
        long totalSize;
        int fileCount;

        FolderResult(long totalSize, int fileCount) {
            this.totalSize = totalSize;
            this.fileCount = fileCount;
        }
    }

    private static class ExtCountResult {
        long totalSize;
        int fileCount;

        ExtCountResult(long totalSize, int fileCount) {
            this.totalSize = totalSize;
            this.fileCount = fileCount;
        }
    }

    private static final String TAG = "StorageAnalyzer";

    private final Context context;

    public StorageAnalyzer(Context context) {
        this.context = context;
    }

    // NEW: Fast method to get only basic storage info
    public StorageResult getBasicStorageInfo() {
        StorageResult result = new StorageResult();

        try {
            // Get only basic storage info (FAST - uses StatFs)
            StatFs statFs = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long blockSize = statFs.getBlockSizeLong();
            long totalBlocks = statFs.getBlockCountLong();
            long availableBlocks = statFs.getAvailableBlocksLong();

            result.total = totalBlocks * blockSize;
            result.free = availableBlocks * blockSize;
            result.used = result.total - result.free;

            // Initialize other fields to 0
            result.apps = 0;
            result.images = 0;
            result.videos = 0;
            result.audio = 0;
            result.documents = 0;
            result.apks = 0;
            result.archives = 0;
            result.trash = 0;
            result.otherFiles = 0;
            result.system = 0;
            result.systemOther = 0;

        } catch (Exception e) {
            Log.e(TAG, "Error getting basic storage info", e);
        }

        return result;
    }

    public StorageResult analyze() {
        StorageResult result = new StorageResult();

        try {
            // ------------------------------------------
            // 1. Get total, free, used storage
            // ------------------------------------------
            StatFs statFs = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long blockSize = statFs.getBlockSizeLong();
            long totalBlocks = statFs.getBlockCountLong();
            long availableBlocks = statFs.getAvailableBlocksLong();

            result.total = totalBlocks * blockSize;
            result.free = availableBlocks * blockSize;
            result.used = result.total - result.free;

            // ------------------------------------------
            // 2. Get accurate file counts using FileUtils
            // ------------------------------------------
            Map<String, Integer> categoryCounts = FileUtils.getCategoryFileCounts(context);

            // ------------------------------------------
            // 3. User Data Categories WITH ACCURATE COUNTS
            // ------------------------------------------

            // Images with accurate count
            FolderResult imagesResult = scanFoldersWithCount(new String[]{
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM).getAbsolutePath(),
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES).getAbsolutePath()
            });
            result.images = imagesResult.totalSize;
            result.imagesCount = categoryCounts.getOrDefault("images", imagesResult.fileCount);

            // Videos with accurate count
            FolderResult videosResult = scanFoldersWithCount(new String[]{
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).getAbsolutePath()
            });
            result.videos = videosResult.totalSize;
            result.videosCount = categoryCounts.getOrDefault("videos", videosResult.fileCount);

            // Audio with accurate count
            FolderResult audioResult = scanFoldersWithCount(new String[]{
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).getAbsolutePath(),
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_NOTIFICATIONS).getAbsolutePath(),
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_RINGTONES).getAbsolutePath()
            });
            result.audio = audioResult.totalSize;
            result.audioCount = categoryCounts.getOrDefault("music", audioResult.fileCount);

            // Documents with accurate count
            FolderResult docsResult = scanFoldersWithCount(new String[]{
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS).getAbsolutePath(),
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).getAbsolutePath()
            });
            result.documents = docsResult.totalSize;
            result.documentsCount = categoryCounts.getOrDefault("docs", docsResult.fileCount);

            // APKs with count
            ExtCountResult apksResult = scanByExtensionsWithCount(new String[]{"apk"});
            result.apks = apksResult.totalSize;
            result.apksCount = apksResult.fileCount;

            // Archives with count
            ExtCountResult archivesResult = scanByExtensionsWithCount(new String[]{"zip", "rar", "7z", "tar", "gz"});
            result.archives = archivesResult.totalSize;
            result.archivesCount = archivesResult.fileCount;

            // Recently Deleted (Trash) with count
            FolderResult trashResult = getTrashSizeWithCount();
            result.trash = trashResult.totalSize;
            result.trashCount = trashResult.fileCount;

            // Apps Data with count
            result.apps = getAppsSize();
            result.appsCount = getInstalledAppCount();

            // ------------------------------------------
            // 4. Other Files (User files not matching any category)
            // ------------------------------------------
            long sumUser =
                    result.apps + result.images + result.videos + result.audio +
                            result.documents + result.apks + result.archives +
                            result.trash;

            long internalUsed = result.used;

            if (internalUsed > sumUser) {
                result.otherFiles = internalUsed - sumUser;
            } else {
                result.otherFiles = 0;
            }

            // ------------------------------------------
            // 5. System + System Other
            // ------------------------------------------
            long userTotal = sumUser + result.otherFiles;

            if (result.used > userTotal) {
                long systemTotal = result.used - userTotal;

                // Splitting into System + Other
                result.system = (long) (systemTotal * 0.70);
                result.systemOther = systemTotal - result.system;
            }

        } catch (Exception e) {
            Log.e(TAG, "Error while analyzing storage", e);
        }

        return result;
    }

    // -----------------------------------------------
    // SCAN FOLDER SIZE WITH COUNT
    // -----------------------------------------------
    private FolderResult scanFoldersWithCount(String[] paths) {
        long total = 0;
        int count = 0;
        for (String path : paths) {
            File f = new File(path);
            if (f.exists()) {
                FolderResult result = folderSizeWithCount(f);
                total += result.totalSize;
                count += result.fileCount;
            }
        }
        return new FolderResult(total, count);
    }

    private FolderResult folderSizeWithCount(File folder) {
        long total = 0;
        int count = 0;
        try {
            File[] files = folder.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile()) {
                        total += f.length();
                        count++;
                    } else {
                        FolderResult result = folderSizeWithCount(f);
                        total += result.totalSize;
                        count += result.fileCount;
                    }
                }
            }
        } catch (Exception ignored) {}
        return new FolderResult(total, count);
    }

    // -----------------------------------------------
    // SCAN BY EXTENSIONS WITH COUNT (APKs / ZIP)
    // -----------------------------------------------
    private ExtCountResult scanByExtensionsWithCount(String[] exts) {
        long total = 0;
        int count = 0;
        File root = Environment.getExternalStorageDirectory();
        ExtCountResult result = scanExtRecursiveWithCount(root, exts);
        total += result.totalSize;
        count += result.fileCount;
        return new ExtCountResult(total, count);
    }

    private ExtCountResult scanExtRecursiveWithCount(File folder, String[] exts) {
        long total = 0;
        int count = 0;
        try {
            File[] files = folder.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile()) {
                        String name = f.getName().toLowerCase();
                        for (String ex : exts) {
                            if (name.endsWith("." + ex)) {
                                total += f.length();
                                count++;
                                break;
                            }
                        }
                    } else {
                        ExtCountResult result = scanExtRecursiveWithCount(f, exts);
                        total += result.totalSize;
                        count += result.fileCount;
                    }
                }
            }
        } catch (Exception ignored) {}
        return new ExtCountResult(total, count);
    }

    // -----------------------------------------------
    // TRASH (Recently Deleted) WITH COUNT
    // -----------------------------------------------
    private FolderResult getTrashSizeWithCount() {
        File trash = new File("/storage/emulated/0/Android/data/com.android.providers.media/trash");
        if (trash.exists()) return folderSizeWithCount(trash);

        return new FolderResult(0, 0);
    }

    // -----------------------------------------------
    // APPS SIZE AND COUNT
    // -----------------------------------------------
    private long getAppsSize() {
        long total = 0;

        try {
            File apps = new File("/data/app/");
            total += folderSize(apps);

            File appData = new File("/data/user/0/");
            total += folderSize(appData);

        } catch (Exception ignored) {}

        return total;
    }

    private int getInstalledAppCount() {
        try {
            PackageManager pm = context.getPackageManager();
            return pm.getInstalledApplications(PackageManager.GET_META_DATA).size();
        } catch (Exception e) {
            Log.e(TAG, "Error getting app count", e);
            return 0;
        }
    }

    // Original folderSize method
    private long folderSize(File folder) {
        long total = 0;
        try {
            File[] files = folder.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.isFile()) {
                        total += f.length();
                    } else {
                        total += folderSize(f);
                    }
                }
            }
        } catch (Exception ignored) {}
        return total;
    }
}