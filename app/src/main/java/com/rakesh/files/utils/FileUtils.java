package com.rakesh.files.utils;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.MediaStore;
import android.text.InputType;
import android.util.Log;
import android.webkit.MimeTypeMap;
import android.widget.EditText;
import android.widget.Toast;

import com.rakesh.files.cache.CacheManager;
import com.rakesh.files.models.FileItem;
import com.rakesh.files.models.RecentFileItem;

import java.io.File;
import java.io.FileFilter;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

public class FileUtils {

    private static final DecimalFormat SIZE_FORMAT = new DecimalFormat("#.#");
    private static final SimpleDateFormat DATE_FORMAT = new SimpleDateFormat("MMM dd, yyyy", Locale.getDefault());
    private static final int MAX_SEARCH_DEPTH = 50;
    private static final int MAX_FILES_PER_CATEGORY = 10000;
    private static final long TIMEOUT_SECONDS = 180;
    private static final int THREAD_POOL_SIZE = 8;
    private static final Map<String, List<FileItem>> categoryFilesCache = new HashMap<>();
    private static final Map<String, Long> categoryFilesCacheTime = new HashMap<>();
    private static final long CATEGORY_FILES_CACHE_DURATION = 10 * 60 * 1000;
    private static final Map<String, Integer> categoryCountsCache = new HashMap<>();
    private static long lastCountCacheTime = 0;
    private static final long CACHE_VALIDITY_MS = 300000; // 5 minutes
    private static final Set<String> recentFileCache = Collections.synchronizedSet(new LinkedHashSet<>());
    private static long lastRecentCacheClear = 0;
    private static final long RECENT_CACHE_CLEAR_INTERVAL = 60000; // 1 minute

    // Add context reference for MediaStore queries
    private static Context appContext;

    public static void initialize(Context context) {
        appContext = context.getApplicationContext();
    }

    // Get ALL storage roots including internal and external
    public static List<File> getAllStorageRoots(Context context) {
        List<File> storageRoots = new ArrayList<>();
        Set<String> canonicalPaths = new HashSet<>();

        try {
            // 1. Primary storage
            File primaryStorage = Environment.getExternalStorageDirectory();
            if (primaryStorage != null && primaryStorage.exists()) {
                String canonicalPath = getCanonicalPath(primaryStorage);
                if (!canonicalPaths.contains(canonicalPath)) {
                    canonicalPaths.add(canonicalPath);
                    storageRoots.add(primaryStorage);
                }
            }

            // 2. Get additional storage volumes
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
                File[] externalDirs = context.getExternalFilesDirs(null);
                if (externalDirs != null) {
                    for (File dir : externalDirs) {
                        if (dir != null) {
                            File root = getActualStorageRoot(dir);
                            if (root != null && root.exists() && root.canRead()) {
                                String canonicalPath = getCanonicalPath(root);
                                if (!canonicalPaths.contains(canonicalPath)) {
                                    canonicalPaths.add(canonicalPath);
                                    storageRoots.add(root);
                                }
                            }
                        }
                    }
                }
            }

            // 3. If we still have no storage, add the default
            if (storageRoots.isEmpty()) {
                File defaultStorage = Environment.getExternalStorageDirectory();
                if (defaultStorage != null) {
                    storageRoots.add(defaultStorage);
                }
            }

        } catch (Exception e) {
            e.printStackTrace();
            File defaultStorage = Environment.getExternalStorageDirectory();
            if (defaultStorage != null) {
                storageRoots.add(defaultStorage);
            }
        }

        return storageRoots;
    }

    public static List<File> getExternalStoragePaths(Context context) {
        List<File> externalPaths = new ArrayList<>();

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            File[] externalDirs = context.getExternalFilesDirs(null);

            if (externalDirs != null && externalDirs.length > 0) {
                for (File dir : externalDirs) {
                    if (dir != null) {
                        // Get the actual storage root from app-specific directory
                        File storageRoot = getStorageRootFromAppDir(dir);
                        if (storageRoot != null && storageRoot.exists()) {
                            // Skip if it's the primary internal storage
                            if (!isPrimaryInternalStorage(storageRoot, context)) {
                                String path = storageRoot.getAbsolutePath();
                                // Check if it's a removable/external storage
                                if (isExternalRemovableStorage(path)) {
                                    externalPaths.add(storageRoot);
                                }
                            }
                        }
                    }
                }
            }
        }

        // Manual fallback check for common external storage paths
        if (externalPaths.isEmpty()) {
            checkCommonExternalPaths(externalPaths);
        }

        return externalPaths;
    }

    private static boolean isExternalRemovableStorage(String path) {
        String lowerPath = path.toLowerCase();

        // Common external storage patterns
        String[] externalPatterns = {
                "/storage/emulated/1",          // Secondary emulated storage
                "/storage/sdcard1",             // External SD card
                "/storage/extsd",               // External SD
                "/storage/external_sd",         // External SD
                "/storage/usbotg",              // USB OTG
                "/mnt/sdcard",                  // Mount point
                "/mnt/external_sd",             // External SD
                "/mnt/media_rw/",               // Media RW (usually external)
                "/storage/",                    // Any other storage mount
        };

        String[] internalPatterns = {
                "/storage/emulated/0",          // Primary internal storage
                "/data",                        // Internal data
                "/system"                       // System
        };

        // Skip if it's internal storage
        for (String internal : internalPatterns) {
            if (lowerPath.startsWith(internal.toLowerCase())) {
                return false;
            }
        }

        // Check if it matches external patterns
        for (String external : externalPatterns) {
            if (lowerPath.startsWith(external.toLowerCase())) {
                return true;
            }
        }

        // For Android 4.4+, check if it's a removable storage
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            try {
                StorageManager storageManager = (StorageManager) appContext.getSystemService(Context.STORAGE_SERVICE);
                if (storageManager != null) {
                    for (StorageVolume volume : storageManager.getStorageVolumes()) {
                        if (volume.getDirectory() != null &&
                                volume.getDirectory().getAbsolutePath().equals(path)) {
                            return volume.isRemovable();
                        }
                    }
                }
            } catch (Exception e) {
                // Fallback to directory name check
            }
        }

        // Fallback: Check if path contains "sdcard" or "sd" but not "emulated/0"
        return (lowerPath.contains("sdcard") || lowerPath.contains("sd")) &&
                !lowerPath.contains("emulated/0");
    }

    private static File getStorageRootFromAppDir(File appDir) {
        if (appDir == null) return null;

        try {
            String path = appDir.getAbsolutePath();

            // Patterns to find storage root from app directory
            String[] patterns = {
                    "/Android/data/",
                    "/Android/obb/",
                    "/Android/media/"
            };

            for (String pattern : patterns) {
                int index = path.indexOf(pattern);
                if (index > 0) {
                    return new File(path.substring(0, index));
                }
            }

            // If no pattern found, return the directory itself
            return appDir;

        } catch (Exception e) {
            return appDir;
        }
    }

    private static boolean isPrimaryInternalStorage(File storageRoot, Context context) {
        if (storageRoot == null) return false;

        String storagePath = storageRoot.getAbsolutePath();
        File primaryStorage = Environment.getExternalStorageDirectory();

        // Compare with primary storage
        if (primaryStorage != null &&
                storagePath.equals(primaryStorage.getAbsolutePath())) {
            return true;
        }

        // For Android 4.4+, check using StorageManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            try {
                StorageManager storageManager = (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
                if (storageManager != null) {
                    for (StorageVolume volume : storageManager.getStorageVolumes()) {
                        if (volume.getDirectory() != null &&
                                volume.getDirectory().getAbsolutePath().equals(storagePath)) {
                            return !volume.isRemovable();
                        }
                    }
                }
            } catch (Exception e) {
                // Fallback
            }
        }

        // Check common internal storage paths
        String lowerPath = storagePath.toLowerCase();
        return lowerPath.contains("/storage/emulated/0") ||
                lowerPath.contains("/data/media/0") ||
                lowerPath.contains("/sdcard");
    }

    private static void checkCommonExternalPaths(List<File> externalPaths) {
        String[] commonPaths = {
                "/storage/sdcard1",
                "/storage/extsd",
                "/storage/external_sd",
                "/storage/usbotg",
                "/mnt/sdcard",
                "/mnt/external_sd",
                "/mnt/media_rw",
                "/storage/emulated/1"
        };

        for (String path : commonPaths) {
            File dir = new File(path);
            if (dir.exists() && dir.canRead() && dir.isDirectory()) {
                // Check if it has content (not empty)
                String[] list = dir.list();
                if (list != null && list.length > 0) {
                    externalPaths.add(dir);
                }
            }
        }
    }

    public static boolean isOTGAvailable() {
        try {
            String[] otgPaths = {
                    "/storage/usbotg",
                    "/mnt/media_rw",
                    "/mnt/usbotg",
                    "/usb-otg"
            };

            for (String path : otgPaths) {
                File otgDir = new File(path);
                if (otgDir.exists() && otgDir.canRead()) {
                    // Check if it has any mounted volumes
                    File[] files = otgDir.listFiles();
                    if (files != null && files.length > 0) {
                        return true;
                    }
                }
            }

            // Check using StorageManager for Android 5.0+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                try {
                    StorageManager storageManager = (StorageManager) appContext.getSystemService(Context.STORAGE_SERVICE);
                    if (storageManager != null) {
                        List<StorageVolume> volumes = storageManager.getStorageVolumes();
                        for (StorageVolume volume : volumes) {
                            if (volume.isRemovable() &&
                                    volume.getDescription(appContext).toLowerCase().contains("usb")) {
                                return true;
                            }
                        }
                    }
                } catch (Exception e) {
                    // Ignore
                }
            }
        } catch (Exception e) {
            Log.e("FileUtils", "Error checking OTG", e);
        }

        return false;
    }

    private static String getCanonicalPath(File file) {
        try {
            return file.getCanonicalPath();
        } catch (Exception e) {
            return file.getAbsolutePath();
        }
    }

    private static File getActualStorageRoot(File file) {
        if (file == null) return null;

        try {
            File canonicalFile = new File(getCanonicalPath(file));
            String path = canonicalFile.getAbsolutePath();

            String[] patterns = {"/Android/data/", "/Android/obb/", "/Android/media/"};
            for (String pattern : patterns) {
                int index = path.indexOf(pattern);
                if (index > 0) {
                    return new File(path.substring(0, index));
                }
            }

            return canonicalFile;

        } catch (Exception e) {
            return file;
        }
    }

    // MAIN METHOD: Search ALL files in ALL storage
    public static List<FileItem> getFilesByCategory(Context context, String category) {
        // Check cache first
        if (isCategoryFilesCached(category)) {
            return new ArrayList<>(categoryFilesCache.get(category));
        }

        final Set<FileItem> fileSet = Collections.synchronizedSet(new LinkedHashSet<>());
        final String[] extensions = getExtensionsForCategory(category);

        final List<File> storageRoots = getAllStorageRoots(context);

        if (storageRoots.isEmpty()) {
            return new ArrayList<>();
        }

        final ExecutorService executor = Executors.newFixedThreadPool(THREAD_POOL_SIZE);
        final List<Future<?>> futures = new ArrayList<>();

        for (final File storageRoot : storageRoots) {
            futures.add(executor.submit(() -> {
                try {
                    searchAllFiles(fileSet, storageRoot, extensions, 0);
                } catch (Exception e) {
                    e.printStackTrace();
                }
            }));
        }

        executor.shutdown();
        try {
            executor.awaitTermination(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        if (!executor.isTerminated()) {
            executor.shutdownNow();
        }

        List<FileItem> fileList = new ArrayList<>(fileSet);
        sortFilesByDateDescending(fileList);

        if (fileList.size() > MAX_FILES_PER_CATEGORY) {
            fileList = fileList.subList(0, MAX_FILES_PER_CATEGORY);
        }

        // Cache the results
        cacheCategoryFiles(category, fileList);

        return fileList;
    }

    public static boolean isCategoryFilesCached(String category) {
        if (!categoryFilesCache.containsKey(category) ||
                !categoryFilesCacheTime.containsKey(category)) {
            return false;
        }

        long cacheTime = categoryFilesCacheTime.get(category);
        long currentTime = System.currentTimeMillis();

        return (currentTime - cacheTime) < CATEGORY_FILES_CACHE_DURATION;
    }

    private static void cacheCategoryFiles(String category, List<FileItem> files) {
        categoryFilesCache.put(category, new ArrayList<>(files));
        categoryFilesCacheTime.put(category, System.currentTimeMillis());
    }

    public static void clearCategoryCache(String category) {
        categoryFilesCache.remove(category);
        categoryFilesCacheTime.remove(category);
        categoryCountsCache.remove(category);
    }

    // Get accurate file counts for all categories (cached)
    public static Map<String, Integer> getCategoryFileCounts(Context context) {
        // Check cache validity
        if (System.currentTimeMillis() - lastCountCacheTime < CACHE_VALIDITY_MS &&
                !categoryCountsCache.isEmpty()) {
            return new HashMap<>(categoryCountsCache);
        }

        Map<String, Integer> counts = new HashMap<>();

        String[] categories = {"docs", "images", "videos", "music"};
        for (String category : categories) {
            int count = getFileCountForCategory(context, category);
            counts.put(category, count);
        }

        // Update cache
        categoryCountsCache.clear();
        categoryCountsCache.putAll(counts);
        lastCountCacheTime = System.currentTimeMillis();

        return counts;
    }

    private static int getFileCountForCategory(Context context, String category) {
        final Set<String> fileSet = Collections.synchronizedSet(new HashSet<>());
        final String[] extensions = getExtensionsForCategory(category);

        final List<File> storageRoots = getAllStorageRoots(context);
        if (storageRoots.isEmpty()) {
            return 0;
        }

        final ExecutorService executor = Executors.newFixedThreadPool(4);
        final List<Future<?>> futures = new ArrayList<>();

        for (final File storageRoot : storageRoots) {
            futures.add(executor.submit(() -> {
                countFilesByExtensions(fileSet, storageRoot, extensions, 0);
            }));
        }

        executor.shutdown();
        try {
            executor.awaitTermination(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }

        return fileSet.size();
    }

    // Recursive search that checks EVERY directory
    private static void searchAllFiles(Set<FileItem> fileSet, File directory,
                                       String[] extensions, int depth) {
        if (depth > MAX_SEARCH_DEPTH || fileSet.size() >= MAX_FILES_PER_CATEGORY) {
            return;
        }

        if (!directory.exists() || !directory.isDirectory() || !directory.canRead()) {
            return;
        }

        if (isCriticalSystemDirectory(directory)) {
            return;
        }

        try {
            File[] files = directory.listFiles(new FileFilter() {
                @Override
                public boolean accept(File file) {
                    return true;
                }
            });

            if (files == null) return;

            for (File file : files) {
                if (fileSet.size() >= MAX_FILES_PER_CATEGORY) {
                    return;
                }

                if (file.isFile()) {
                    if (hasExtension(file, extensions) && isValidUserFile(file)) {
                        synchronized (fileSet) {
                            fileSet.add(new FileItem(file));
                        }
                    }
                }
            }

            for (File dir : files) {
                if (dir.isDirectory()) {
                    searchAllFiles(fileSet, dir, extensions, depth + 1);
                }
            }

        } catch (Exception e) {
        }
    }

    private static void countFilesByExtensions(Set<String> fileSet, File directory,
                                               String[] extensions, int depth) {
        if (depth > 10 || fileSet.size() >= 10000) {
            return;
        }

        if (!directory.exists() || !directory.isDirectory() || !directory.canRead()) {
            return;
        }

        if (isCriticalSystemDirectory(directory)) {
            return;
        }

        try {
            File[] files = directory.listFiles();
            if (files == null) return;

            for (File file : files) {
                if (fileSet.size() >= 10000) return;

                if (file.isFile()) {
                    if (hasExtension(file, extensions) && isValidUserFile(file)) {
                        synchronized (fileSet) {
                            fileSet.add(file.getAbsolutePath());
                        }
                    }
                } else if (file.isDirectory()) {
                    countFilesByExtensions(fileSet, file, extensions, depth + 1);
                }
            }
        } catch (Exception e) {
        }
    }

    private static boolean isCriticalSystemDirectory(File dir) {
        if (dir == null || !dir.isDirectory()) {
            return false;
        }

        String dirName = dir.getName().toLowerCase();
        String path = dir.getAbsolutePath().toLowerCase();

        if (dirName.startsWith(".")) {
            return true;
        }

        String[] criticalDirs = {
                "proc", "sys", "dev", "acct", "firmware", "persist",
                "vendor", "lost+found", "recovery", "boot", "system_root"
        };

        for (String criticalDir : criticalDirs) {
            if (dirName.equals(criticalDir)) {
                return true;
            }
        }

        if (!dir.canRead()) {
            return true;
        }

        String[] systemPathPatterns = {
                "/proc/", "/sys/", "/dev/", "/acct/", "/firmware/",
                "/d/", "/vendor/", "/persist/", "/fstab", "/init"
        };

        for (String pattern : systemPathPatterns) {
            if (path.contains(pattern)) {
                return true;
            }
        }

        return false;
    }

    private static boolean isValidUserFile(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            return false;
        }

        String name = file.getName().toLowerCase();

        if (name.startsWith(".") ||
                name.endsWith(".tmp") ||
                name.endsWith(".temp") ||
                name.contains("~$") ||
                name.endsWith(".crdownload") ||
                name.endsWith(".partial")) {
            return false;
        }

        if (file.length() < 10) {
            return false;
        }

        if (!name.contains(".") || name.lastIndexOf('.') == name.length() - 1) {
            if (file.length() > 10000) {
                return true;
            }
            return false;
        }

        String extension = name.substring(name.lastIndexOf('.') + 1);
        String[] skipExtensions = {
                "db", "db-wal", "db-shm", "log", "ini", "cfg", "conf",
                "xml", "dex", "odex", "oat", "vdex", "art", "prop",
                "rc", "sh", "so", "jar", "class", "bin"
        };

        for (String skipExt : skipExtensions) {
            if (extension.equals(skipExt)) {
                return false;
            }
        }

        return true;
    }

    private static String[] getExtensionsForCategory(String category) {
        switch (category) {
            case "docs":
                return new String[]{
                        "pdf", "doc", "docx", "txt", "rtf",
                        "xls", "xlsx", "csv",
                        "ppt", "pptx", "pptm",
                        "odt", "ods", "odp",
                        "md", "epub", "mobi", "chm",
                        "xml", "html", "htm",
                        "log", "ini", "cfg"
                };

            case "images":
                return new String[]{
                        "jpg", "jpeg", "png", "gif", "bmp", "webp",
                        "heic", "heif",
                        "tiff", "tif",
                        "ico", "svg",
                        "raw", "arw", "cr2", "nef", "orf",
                        "psd", "ai", "eps"
                };

            case "videos":
                return new String[]{
                        "mp4", "avi", "mkv", "mov", "wmv",
                        "flv", "3gp", "webm", "m4v",
                        "mpg", "mpeg", "vob",
                        "ts", "mts", "m2ts",
                        "rm", "rmvb"
                };

            case "music":
                return new String[]{
                        "mp3", "wav", "flac", "aac", "m4a",
                        "ogg", "wma", "aiff", "aif",
                        "mid", "midi", "amr",
                        "mka", "ac3", "dts"
                };

            default:
                return new String[0];
        }
    }

    private static boolean hasExtension(File file, String[] extensions) {
        if (file == null || extensions == null || extensions.length == 0) {
            return false;
        }

        String fileName = file.getName().toLowerCase();
        int lastDot = fileName.lastIndexOf('.');

        if (lastDot > 0 && lastDot < fileName.length() - 1) {
            String fileExtension = fileName.substring(lastDot + 1);

            for (String ext : extensions) {
                if (fileExtension.equals(ext.toLowerCase())) {
                    return true;
                }
            }
        }

        return false;
    }

    private static void sortFilesByDateDescending(List<FileItem> fileList) {
        Collections.sort(fileList, (f1, f2) ->
                Long.compare(f2.getLastModified(), f1.getLastModified()));
    }

    public static List<FileItem> getFilesInDirectory(File directory) {
        List<FileItem> fileList = new ArrayList<>();

        if (directory == null || !directory.exists() || !directory.isDirectory()) {
            return fileList;
        }

        File[] files = directory.listFiles();
        if (files == null) return fileList;

        Arrays.sort(files, (f1, f2) -> {
            if (f1.isDirectory() && !f2.isDirectory()) {
                return -1;
            } else if (!f1.isDirectory() && f2.isDirectory()) {
                return 1;
            } else {
                return f1.getName().toLowerCase().compareTo(f2.getName().toLowerCase());
            }
        });

        for (File file : files) {
            if (!file.isHidden()) {
                fileList.add(new FileItem(file));
            }
        }

        return fileList;
    }

    public static List<FileItem> getCachedFilesByCategory(Context context, String category) {
        CacheManager cacheManager = CacheManager.getInstance(context);
        List<FileItem> cachedFiles = cacheManager.getCategoryFilesCache(category);

        if (cachedFiles != null && !cachedFiles.isEmpty()) {
            return cachedFiles;
        }

        // If no cache, load fresh but don't block UI
        new Thread(() -> {
            List<FileItem> freshFiles = getFilesByCategory(context, category);
            cacheManager.cacheCategoryFiles(category, freshFiles);
        }).start();

        return new ArrayList<>(); // Return empty list for immediate UI
    }

    public static void warmUpCache(Context context) {
        new Thread(() -> {
            try {
                CacheManager cacheManager = CacheManager.getInstance(context);

                // Warm up storage info
                StorageAnalyzer analyzer = new StorageAnalyzer(context);
                StorageAnalyzer.StorageResult storageResult = analyzer.getBasicStorageInfo();
                cacheManager.cacheStorageInfo(storageResult.total, storageResult.used, storageResult.free);

                // Warm up recent files
                List<RecentFileItem> recentFiles = getRecentFilesFromMediaStore(context, 10);
                cacheManager.cacheRecentFiles(recentFiles);

                // Warm up category counts
                Map<String, Integer> categoryCounts = getCategoryFileCounts(context);
                cacheManager.cacheCategoryCounts(categoryCounts);

                Log.d("FileUtils", "Cache warmed up successfully");
            } catch (Exception e) {
                Log.e("FileUtils", "Error warming up cache", e);
            }
        }).start();
    }

    public static String getFileExtension(File file) {
        String name = file.getName();
        int lastDot = name.lastIndexOf('.');
        return lastDot > 0 ? name.substring(lastDot + 1) : "";
    }

    public static String formatFileSize(long size) {
        if (size <= 0) return "0 B";

        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));

        return SIZE_FORMAT.format(size / Math.pow(1024, digitGroups)) + " " + units[digitGroups];
    }

    public static String formatFileDate(long timestamp) {
        return DATE_FORMAT.format(new Date(timestamp));
    }

    public static void openFile(Context context, File file) {
        try {
            String mimeType = getMimeType(file);
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.fromFile(file), mimeType);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

            if (intent.resolveActivity(context.getPackageManager()) != null) {
                context.startActivity(intent);
            } else {
                Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show();
            }
        } catch (Exception e) {
            Toast.makeText(context, "Cannot open file", Toast.LENGTH_SHORT).show();
        }
    }

    private static String getMimeType(File file) {
        String extension = getFileExtension(file);
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension.toLowerCase());
    }

    // NEW: Improved recent files using MediaStore
    public static List<RecentFileItem> getRecentFilesFromMediaStore(Context context, int limit) {
        List<RecentFileItem> recentFiles = new ArrayList<>();

        if (context == null) {
            return getQuickRecentFilesFallback(limit);
        }

        // Define the file types we're interested in
        String[] projection = new String[] {
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATA,
                MediaStore.Files.FileColumns.SIZE,
                MediaStore.Files.FileColumns.DATE_MODIFIED,
                MediaStore.Files.FileColumns.MIME_TYPE
        };

        // Sort by date modified, most recent first
        String sortOrder = MediaStore.Files.FileColumns.DATE_MODIFIED + " DESC";

        String selection = null;
        String[] selectionArgs = null;

        // For Android 10+, we need to filter properly
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            selection = MediaStore.Files.FileColumns.IS_PENDING + " = 0 AND " +
                    MediaStore.Files.FileColumns.DATA + " IS NOT NULL AND " +
                    MediaStore.Files.FileColumns.SIZE + " > 0";
        } else {
            selection = MediaStore.Files.FileColumns.DATA + " IS NOT NULL AND " +
                    MediaStore.Files.FileColumns.SIZE + " > 0";
        }

        Cursor cursor = null;
        try {
            // Use MediaStore to get files
            cursor = context.getContentResolver().query(
                    MediaStore.Files.getContentUri("external"),
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder);

            if (cursor != null && cursor.moveToFirst()) {
                int dataIndex = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA);
                int nameIndex = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME);
                int sizeIndex = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
                int dateIndex = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED);

                int count = 0;
                do {
                    if (count >= limit) break;

                    String filePath = cursor.getString(dataIndex);
                    if (filePath != null && !filePath.isEmpty()) {
                        try {
                            File file = new File(filePath);

                            // Skip if file doesn't exist
                            if (!file.exists()) continue;

                            // Check if file should be skipped
                            if (shouldSkipFileForRecentList(file, filePath)) {
                                continue;
                            }

                            RecentFileItem item = new RecentFileItem(file);
                            recentFiles.add(item);
                            count++;
                        } catch (Exception e) {
                            Log.e("FileUtils", "Error creating RecentFileItem", e);
                            continue;
                        }
                    }
                } while (cursor.moveToNext());
            }
        } catch (Exception e) {
            Log.e("FileUtils", "Error querying MediaStore for recent files", e);
            // Fallback to the old method
            return getQuickRecentFilesFallback(limit);
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }

        return recentFiles;
    }

    // Enhanced method to check if a file should be skipped in recent list
    private static boolean shouldSkipFileForRecentList(File file, String filePath) {
        // Skip hidden files and system files
        if (file.isHidden() ||
                filePath.contains("/Android/data/") ||
                filePath.contains("/Android/obb/") ||
                filePath.contains("/.cache/") ||
                filePath.contains("/.thumbnails/") ||
                filePath.contains("/.trash") ||
                file.getName().startsWith(".")) {
            return true;
        }

        // Skip very small files (likely cache)
        long fileSize = file.length();
        if (fileSize < 1024) return true;

        String fileName = file.getName().toLowerCase();
        String filePathLower = filePath.toLowerCase();

        // Skip temporary files
        if (fileName.endsWith(".tmp") ||
                fileName.endsWith(".temp") ||
                fileName.endsWith(".crdownload") ||
                fileName.endsWith(".partial") ||
                fileName.contains("~$")) {
            return true;
        }

        // Skip backup files (WhatsApp, Signal, Telegram, etc.)
        if (fileName.contains("backup") ||
                fileName.contains(".bak") ||
                fileName.endsWith(".backup") ||
                fileName.contains("wa.db.crypt") || // WhatsApp encrypted backups
                fileName.contains("msgstore.db.crypt") || // WhatsApp encrypted backups
                fileName.contains("signal.backup") || // Signal backups
                fileName.contains("telegram_backup")) { // Telegram backups
            return true;
        }

        // Skip database and system files
        String extension = getFileExtension(file).toLowerCase();
        String[] skipExtensions = {
                "db", "db-wal", "db-shm", "log", "ini", "cfg", "conf",
                "dex", "odex", "vdex", "art", "prop", "rc", "so", "jar",
                "class", "bin", "crypt12", "crypt13", "crypt14", "crypt15"
        };

        for (String skipExt : skipExtensions) {
            if (extension.equals(skipExt)) {
                return true;
            }
        }

        // Skip cache files from specific apps
        String[] cachePatterns = {
                "/cache/", "/.cache/", "/temp/", "/tmp/",
                "thumb", "cache", ".nomedia"
        };

        for (String pattern : cachePatterns) {
            if (filePathLower.contains(pattern)) {
                return true;
            }
        }

        // Skip WhatsApp media that might not be user-relevant
        if (filePathLower.contains("/whatsapp/media/") &&
                !filePathLower.contains("/whatsapp/media/whatsapp images/") &&
                !filePathLower.contains("/whatsapp/media/whatsapp video/") &&
                !filePathLower.contains("/whatsapp/media/whatsapp documents/")) {
            return true;
        }

        return false;
    }

    // Enhanced version with multiple data sources
    public static List<RecentFileItem> getComprehensiveRecentFiles(Context context, int limit) {
        Set<String> seenPaths = new HashSet<>();
        List<RecentFileItem> recentFiles = new ArrayList<>();

        // Source 1: MediaStore (fastest, most comprehensive)
        List<RecentFileItem> mediaStoreFiles = getRecentFilesFromMediaStore(context, limit * 2);
        for (RecentFileItem item : mediaStoreFiles) {
            String path = item.getFilePath();
            if (!seenPaths.contains(path) && isValidRecentFile(item.getFile())) {
                seenPaths.add(path);
                recentFiles.add(item);
            }
        }

        // Source 2: Specific important directories (but skip WhatsApp backup folders)
        if (recentFiles.size() < limit) {
            File downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            File dcimDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM);
            File documentsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
            File picturesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES);

            // Scan these directories for newer files
            scanDirectoryForRecentFiles(recentFiles, seenPaths, downloadDir, 2, 5);
            scanDirectoryForRecentFiles(recentFiles, seenPaths, dcimDir, 2, 5);
            scanDirectoryForRecentFiles(recentFiles, seenPaths, documentsDir, 2, 3);
            scanDirectoryForRecentFiles(recentFiles, seenPaths, picturesDir, 2, 3);
        }

        // Convert to list and sort
        recentFiles.sort((f1, f2) -> Long.compare(f2.getLastModified(), f1.getLastModified()));

        // Apply limit
        if (recentFiles.size() > limit) {
            return recentFiles.subList(0, limit);
        }

        return recentFiles;
    }

    private static void scanDirectoryForRecentFiles(List<RecentFileItem> recentFiles,
                                                    Set<String> seenPaths,
                                                    File directory,
                                                    int maxDepth,
                                                    int filesPerDir) {
        if (maxDepth <= 0 || !directory.exists() || !directory.isDirectory()) return;

        File[] files = directory.listFiles();
        if (files == null) return;

        // Sort by last modified (newest first)
        Arrays.sort(files, (f1, f2) -> Long.compare(f2.lastModified(), f1.lastModified()));

        // Take newest files from this directory
        int count = 0;
        for (File file : files) {
            if (count >= filesPerDir) break;

            if (file.isFile() && isValidRecentFile(file)) {
                String path = file.getAbsolutePath();
                if (!seenPaths.contains(path)) {
                    seenPaths.add(path);
                    recentFiles.add(new RecentFileItem(file));
                    count++;
                }
            } else if (file.isDirectory() && !shouldSkipDirectory(file)) {
                scanDirectoryForRecentFiles(recentFiles, seenPaths, file, maxDepth - 1, filesPerDir);
            }
        }
    }

    private static boolean shouldSkipDirectory(File dir) {
        if (dir == null) return true;

        String dirName = dir.getName().toLowerCase();
        String dirPath = dir.getAbsolutePath().toLowerCase();

        // Skip backup directories
        if (dirName.contains("backup") ||
                dirName.contains("backups") ||
                dirPath.contains("/whatsapp/databases/") || // WhatsApp backup folder
                dirPath.contains("/signal/backups/") || // Signal backup folder
                dirPath.contains("/telegram/backups/")) { // Telegram backup folder
            return true;
        }

        String[] skipDirs = {
                "android", "data", "system", "cache", "temp", "tmp", "recycle",
                "lost+found", ".thumbnails", ".trash", ".tmp", "LOST.DIR",
                ".android", ".config", ".local", "thumbnails",
                "alarms", "notifications", "ringtones", "obb",
                "databases", "backups"
        };

        for (String skipDir : skipDirs) {
            if (dirName.equals(skipDir) || dirName.contains(skipDir)) {
                return true;
            }
        }

        return dirName.startsWith(".");
    }

    // Main method for getting recent files (entry point)
    public static List<RecentFileItem> getQuickRecentFiles(int limit) {
        // Clear cache if it's been more than 1 minute since last clear
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastRecentCacheClear > RECENT_CACHE_CLEAR_INTERVAL) {
            clearRecentCache();
            lastRecentCacheClear = currentTime;
        }

        // Default implementation uses comprehensive method
        if (appContext != null) {
            return getComprehensiveRecentFiles(appContext, limit);
        }
        return getQuickRecentFilesFallback(limit);
    }

    public static void clearRecentCache() {
        recentFileCache.clear();
    }

    // Fallback method for when MediaStore fails
    private static List<RecentFileItem> getQuickRecentFilesFallback(int limit) {
        Set<String> seenPaths = new HashSet<>();
        List<RecentFileItem> recentFiles = new ArrayList<>();

        // Get all storage roots
        List<File> storageRoots = getAllStorageRoots(appContext != null ? appContext : null);

        for (File root : storageRoots) {
            if (recentFiles.size() >= limit) break;

            // Check multiple common directories
            String[] directories = {
                    "Download",
                    "DCIM/Camera",
                    "DCIM/Screenshots",
                    "Pictures",
                    "Documents",
                    "Movies",
                    "Music",
                    "Recordings"
            };

            for (String dirName : directories) {
                if (recentFiles.size() >= limit) break;

                File dir = new File(root, dirName);
                if (dir.exists() && dir.isDirectory()) {
                    collectRecentFilesFromDirectory(recentFiles, seenPaths, dir, limit, new HashSet<>(), 0);
                }
            }
        }

        // Sort by date (newest first)
        recentFiles.sort((f1, f2) -> Long.compare(f2.getLastModified(), f1.getLastModified()));

        // Limit the results
        if (recentFiles.size() > limit) {
            return recentFiles.subList(0, limit);
        }

        return recentFiles;
    }

    public static List<RecentFileItem> getRecentFilesEnhanced(Context context, int limit) {
        List<RecentFileItem> recentFiles = new ArrayList<>();
        File storageDir = Environment.getExternalStorageDirectory();

        if (storageDir == null || !storageDir.exists()) {
            return recentFiles;
        }

        List<File> directories = getPriorityDirectories(storageDir);

        for (File directory : directories) {
            if (recentFiles.size() >= limit * 2) break;
            collectRecentFilesFromDirectory(recentFiles, new HashSet<>(), directory, limit * 2, new HashSet<>(), 0);
        }

        recentFiles.sort((f1, f2) -> Long.compare(f2.getLastModified(), f1.getLastModified()));

        if (recentFiles.size() > limit) {
            return recentFiles.subList(0, limit);
        }

        return recentFiles;
    }

    private static List<File> getPriorityDirectories(File storageDir) {
        List<File> directories = new ArrayList<>();

        File downloadDir = new File(storageDir, "Download");
        if (downloadDir.exists() && downloadDir.canRead()) {
            directories.add(downloadDir);
        }

        String[] dirNames = {
                "DCIM/Camera", "Pictures", "Screenshots", "Documents",
                "Movies", "Music", "Recordings", "Audio", "Videos"
        };

        for (String dirName : dirNames) {
            File dir = new File(storageDir, dirName);
            if (dir.exists() && dir.canRead() && dir.isDirectory()) {
                directories.add(dir);
            }
        }

        directories.add(storageDir);
        return directories;
    }

    private static void collectRecentFilesFromDirectory(List<RecentFileItem> recentFiles,
                                                        Set<String> seenPaths,
                                                        File directory,
                                                        int maxFiles,
                                                        Set<String> visitedDirs,
                                                        int depth) {
        if (depth > 4 || visitedDirs.contains(directory.getAbsolutePath())) {
            return;
        }

        visitedDirs.add(directory.getAbsolutePath());

        if (!directory.exists() || !directory.canRead() || !directory.isDirectory()) {
            return;
        }

        File[] files = directory.listFiles();
        if (files == null) return;

        Arrays.sort(files, (f1, f2) -> Long.compare(f2.lastModified(), f1.lastModified()));

        for (File file : files) {
            if (recentFiles.size() >= maxFiles) return;

            if (file.isFile() && isValidRecentFile(file)) {
                String path = file.getAbsolutePath();
                if (!seenPaths.contains(path)) {
                    seenPaths.add(path);
                    recentFiles.add(new RecentFileItem(file));
                }
            }
        }

        for (File file : files) {
            if (recentFiles.size() >= maxFiles) return;

            if (file.isDirectory() && shouldIncludeDirectory(file)) {
                collectRecentFilesFromDirectory(recentFiles, seenPaths, file, maxFiles, visitedDirs, depth + 1);
            }
        }
    }

    public static boolean isValidRecentFile(File file) {
        if (file == null || !file.exists() || !file.isFile()) {
            return false;
        }

        String name = file.getName().toLowerCase();
        String filePath = file.getAbsolutePath().toLowerCase();

        // Skip backup files
        if (name.contains("wa.db.crypt") ||
                name.contains("msgstore.db.crypt") ||
                name.contains("crypt12") ||
                name.contains("crypt13") ||
                name.contains("crypt14") ||
                name.contains("crypt15") ||
                name.contains("backup") ||
                name.endsWith(".bak")) {
            return false;
        }

        if (name.startsWith(".") ||
                name.endsWith(".tmp") ||
                name.endsWith(".temp") ||
                name.contains("thumb") ||
                name.contains("cache") ||
                name.contains(".crdownload") ||
                name.contains(".partial") ||
                name.contains("~$") ||
                name.startsWith("._")) {
            return false;
        }

        if (file.length() < 100) {
            return false;
        }

        // Don't require extension for all files
        // Some valid files might not have extensions

        return true;
    }

    public static void createNewFolderDialog(Context context, File currentDirectory, OnFolderCreatedListener listener) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Create New Folder");

        final EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint("Folder name");
        builder.setView(input);

        builder.setPositiveButton("Create", (dialog, which) -> {
            String folderName = input.getText().toString().trim();
            if (!folderName.isEmpty()) {
                createFolder(context, currentDirectory, folderName, listener);
            }
        });
        builder.setNegativeButton("Cancel", null);
        builder.show();
    }

    private static void createFolder(Context context, File parent, String folderName, OnFolderCreatedListener listener) {
        File newFolder = new File(parent, folderName);
        if (newFolder.exists()) {
            Toast.makeText(context, "Folder already exists", Toast.LENGTH_SHORT).show();
            return;
        }

        if (newFolder.mkdirs()) {
            Toast.makeText(context, "Folder created", Toast.LENGTH_SHORT).show();
            if (listener != null) listener.onFolderCreated();
        } else {
            Toast.makeText(context, "Failed to create folder", Toast.LENGTH_SHORT).show();
        }
    }

    public static void showFileOptionsDialog(Context context, FileItem fileItem, OnFileOperationListener listener) {
        String[] options = {"Rename", "Delete", "Share", "Properties"};

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("File Options");
        builder.setItems(options, (dialog, which) -> {
            switch (which) {
                case 0:
                    renameFileDialog(context, fileItem, listener);
                    break;
                case 1:
                    deleteFileDialog(context, fileItem, listener);
                    break;
                case 2:
                    shareFile(context, fileItem);
                    break;
                case 3:
                    showFileProperties(context, fileItem);
                    break;
            }
        });
        builder.show();
    }

    private static void renameFileDialog(Context context, FileItem fileItem, OnFileOperationListener listener) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Rename");

        final EditText input = new EditText(context);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(fileItem.getName());
        builder.setView(input);

        builder.setPositiveButton("Rename", (dialog, which) -> {
            String newName = input.getText().toString().trim();
            if (!newName.isEmpty() && !newName.equals(fileItem.getName())) {
                renameFile(context, fileItem.getFile(), newName, listener);
            }
        });
        builder.setNegativeButton("Cancel", null);
        builder.show();
    }

    private static void renameFile(Context context, File file, String newName, OnFileOperationListener listener) {
        File newFile = new File(file.getParent(), newName);
        if (file.renameTo(newFile)) {
            Toast.makeText(context, "Renamed successfully", Toast.LENGTH_SHORT).show();
            if (listener != null) listener.onOperationCompleted();
        } else {
            Toast.makeText(context, "Failed to rename", Toast.LENGTH_SHORT).show();
        }
    }

    private static void deleteFileDialog(Context context, FileItem fileItem, OnFileOperationListener listener) {
        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Delete");
        builder.setMessage("Are you sure you want to delete \"" + fileItem.getName() + "\"?");

        builder.setPositiveButton("Delete", (dialog, which) -> {
            deleteFile(context, fileItem.getFile(), listener);
        });
        builder.setNegativeButton("Cancel", null);
        builder.show();
    }

    private static void deleteFile(Context context, File file, OnFileOperationListener listener) {
        if (deleteRecursive(file)) {
            Toast.makeText(context, "Deleted successfully", Toast.LENGTH_SHORT).show();
            if (listener != null) listener.onOperationCompleted();
        } else {
            Toast.makeText(context, "Failed to delete", Toast.LENGTH_SHORT).show();
        }
    }

    private static boolean deleteRecursive(File file) {
        if (file.isDirectory()) {
            File[] files = file.listFiles();
            if (files != null) {
                for (File child : files) {
                    deleteRecursive(child);
                }
            }
        }
        return file.delete();
    }

    private static void shareFile(Context context, FileItem fileItem) {
        Intent shareIntent = new Intent(Intent.ACTION_SEND);
        shareIntent.setType(getMimeType(fileItem.getFile()));
        shareIntent.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(fileItem.getFile()));
        context.startActivity(Intent.createChooser(shareIntent, "Share File"));
    }

    private static void showFileProperties(Context context, FileItem fileItem) {
        String properties = "Name: " + fileItem.getName() + "\n" +
                "Size: " + fileItem.getFormattedSize() + "\n" +
                "Modified: " + fileItem.getFormattedDate() + "\n" +
                "Path: " + fileItem.getFile().getAbsolutePath();

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Properties");
        builder.setMessage(properties);
        builder.setPositiveButton("OK", null);
        builder.show();
    }

    // Helper method to check if we should include a directory
    private static boolean shouldIncludeDirectory(File dir) {
        if (dir == null || !dir.isDirectory()) {
            return false;
        }

        String dirName = dir.getName().toLowerCase();
        if (dirName.startsWith(".")) {
            return false;
        }

        String[] skipDirs = {
                "android", "data", "system", "proc", "sys", "dev",
                "cache", "temp", "tmp", "recycle", "lost+found",
                ".thumbnails", ".trash", ".tmp", "LOST.DIR",
                ".android", ".config", ".local", "thumbnails",
                "cache", "alarms", "notifications", "ringtones",
                "databases", "backups"
        };

        for (String skipDir : skipDirs) {
            if (dirName.equals(skipDir)) {
                return false;
            }
        }

        return dir.canRead();
    }

    public interface OnFolderCreatedListener {
        void onFolderCreated();
    }

    public interface OnFileOperationListener {
        void onOperationCompleted();
    }
}