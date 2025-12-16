package com.rakesh.files.cache;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.rakesh.files.FilesApplication;
import com.rakesh.files.models.FileItem;
import com.rakesh.files.models.RecentFileItem;
import com.rakesh.files.utils.FileUtils;
import com.rakesh.files.utils.StorageAnalyzer;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CacheManager {
    private static final String TAG = "CacheManager";
    private static final String PREFS_NAME = "app_cache";
    private static final long CACHE_VALIDITY_MS = 300000; // 5 minutes
    private static final long FAST_CACHE_VALIDITY_MS = 30000; // 30 seconds for fast updates
    private static final long RECENT_CACHE_VALIDITY_MS = 30000; // 30 seconds for recent files

    private SharedPreferences prefs;
    private static CacheManager instance;

    // Cache keys
    private static final String KEY_STORAGE_TOTAL = "storage_total";
    private static final String KEY_STORAGE_USED = "storage_used";
    private static final String KEY_STORAGE_FREE = "storage_free";
    private static final String KEY_LAST_STORAGE_UPDATE = "last_storage_update";

    public static final String KEY_RECENT_FILES = "recent_files";
    public static final String KEY_LAST_RECENT_UPDATE = "last_recent_update";

    private static final String KEY_CATEGORY_COUNTS = "category_counts";
    private static final String KEY_LAST_CATEGORY_UPDATE = "last_category_update";

    private static final String KEY_STORAGE_BREAKDOWN = "storage_breakdown";
    private static final String KEY_LAST_BREAKDOWN_UPDATE = "last_breakdown_update";

    private static final String KEY_CATEGORY_FILES_PREFIX = "category_files_";
    private static final String KEY_CATEGORY_FILES_TIME_PREFIX = "category_files_time_";
    private static final String KEY_EXTERNAL_STORAGE_AVAILABLE = "external_storage_available";
    private static final String KEY_EXTERNAL_STORAGE_FREE = "external_storage_free";
    private static final String KEY_EXTERNAL_STORAGE_TOTAL = "external_storage_total";

    private CacheManager(Context context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static synchronized CacheManager getInstance(Context context) {
        if (instance == null) {
            instance = new CacheManager(context);
        }
        return instance;
    }

    // ============== STORAGE INFO CACHE ==============
    public void cacheStorageInfo(long total, long used, long free) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putLong(KEY_STORAGE_TOTAL, total);
        editor.putLong(KEY_STORAGE_USED, used);
        editor.putLong(KEY_STORAGE_FREE, free);
        editor.putLong(KEY_LAST_STORAGE_UPDATE, System.currentTimeMillis());
        editor.apply();

        // Also update application cache for immediate use
        FilesApplication app = (FilesApplication) FilesApplication.getInstance();
        if (app != null) {
            StorageAnalyzer.StorageResult result = new StorageAnalyzer.StorageResult();
            result.total = total;
            result.used = used;
            result.free = free;
            app.setStorageCache(result);
        }

        Log.d(TAG, "Storage info cached: total=" + total + ", used=" + used + ", free=" + free);
    }

    public StorageCache getStorageCache() {
        long lastUpdate = prefs.getLong(KEY_LAST_STORAGE_UPDATE, 0);
        long currentTime = System.currentTimeMillis();

        if (currentTime - lastUpdate < FAST_CACHE_VALIDITY_MS) {
            long total = prefs.getLong(KEY_STORAGE_TOTAL, 0);
            long used = prefs.getLong(KEY_STORAGE_USED, 0);
            long free = prefs.getLong(KEY_STORAGE_FREE, 0);

            if (total > 0) {
                Log.d(TAG, "Returning cached storage info (age: " + (currentTime - lastUpdate) + "ms)");
                return new StorageCache(total, used, free, lastUpdate);
            }
        }
        Log.d(TAG, "No valid storage cache found");
        return null;
    }

    public boolean isStorageCacheValid() {
        long lastUpdate = prefs.getLong(KEY_LAST_STORAGE_UPDATE, 0);
        boolean isValid = System.currentTimeMillis() - lastUpdate < CACHE_VALIDITY_MS;
        Log.d(TAG, "Storage cache valid: " + isValid + " (age: " + (System.currentTimeMillis() - lastUpdate) + "ms)");
        return isValid;
    }

    // ============== RECENT FILES CACHE ==============
    public void cacheRecentFiles(List<RecentFileItem> recentFiles) {
        try {
            JSONArray jsonArray = new JSONArray();
            for (RecentFileItem item : recentFiles) {
                JSONObject json = new JSONObject();
                json.put("name", item.getFileName());
                json.put("path", item.getFilePath());
                json.put("size", item.getFileSize());
                json.put("lastModified", item.getLastModified());
                json.put("extension", item.getFileExtension());
                jsonArray.put(json);
            }

            SharedPreferences.Editor editor = prefs.edit();
            editor.putString(KEY_RECENT_FILES, jsonArray.toString());
            editor.putLong(KEY_LAST_RECENT_UPDATE, System.currentTimeMillis());
            editor.apply();

            Log.d(TAG, "Cached " + recentFiles.size() + " recent files");
        } catch (JSONException e) {
            Log.e(TAG, "Error caching recent files", e);
        }
    }

    public List<RecentFileItem> getRecentFilesCache() {
        long lastUpdate = prefs.getLong(KEY_LAST_RECENT_UPDATE, 0);
        long currentTime = System.currentTimeMillis();

        // Only use cache if it's less than 30 seconds old
        if (currentTime - lastUpdate < RECENT_CACHE_VALIDITY_MS) {
            String jsonString = prefs.getString(KEY_RECENT_FILES, null);
            if (jsonString != null) {
                try {
                    List<RecentFileItem> recentFiles = new ArrayList<>();
                    JSONArray jsonArray = new JSONArray(jsonString);

                    for (int i = 0; i < jsonArray.length(); i++) {
                        JSONObject json = jsonArray.getJSONObject(i);
                        String filePath = json.getString("path");
                        File file = new File(filePath);

                        // Only add if file still exists
                        if (file.exists()) {
                            RecentFileItem item = new RecentFileItem(file);
                            recentFiles.add(item);
                        }
                    }

                    Log.d(TAG, "Returning " + recentFiles.size() + " cached recent files (age: " + (currentTime - lastUpdate) + "ms)");
                    return recentFiles;
                } catch (Exception e) {
                    Log.e(TAG, "Error parsing recent files cache", e);
                }
            }
        } else {
            Log.d(TAG, "Recent files cache expired (age: " + (currentTime - lastUpdate) + "ms)");
        }
        return null;
    }

    public boolean isRecentFilesCacheValid() {
        long lastUpdate = prefs.getLong(KEY_LAST_RECENT_UPDATE, 0);
        boolean isValid = System.currentTimeMillis() - lastUpdate < RECENT_CACHE_VALIDITY_MS;
        Log.d(TAG, "Recent files cache valid: " + isValid + " (age: " + (System.currentTimeMillis() - lastUpdate) + "ms)");
        return isValid;
    }

    // Clear recent files cache
    public void clearRecentFilesCache() {
        SharedPreferences.Editor editor = prefs.edit();
        editor.remove(KEY_RECENT_FILES);
        editor.remove(KEY_LAST_RECENT_UPDATE);
        editor.apply();
        Log.d(TAG, "Recent files cache cleared");
    }

    public void cacheExternalStorageInfo(boolean available, long free, long total) {
        SharedPreferences.Editor editor = prefs.edit();
        editor.putBoolean(KEY_EXTERNAL_STORAGE_AVAILABLE, available);
        editor.putLong(KEY_EXTERNAL_STORAGE_FREE, free);
        editor.putLong(KEY_EXTERNAL_STORAGE_TOTAL, total);
        editor.apply();

        Log.d(TAG, "External storage info cached: available=" + available + ", free=" + free + ", total=" + total);
    }

    public ExternalStorageCache getExternalStorageCache() {
        boolean available = prefs.getBoolean(KEY_EXTERNAL_STORAGE_AVAILABLE, false);
        long free = prefs.getLong(KEY_EXTERNAL_STORAGE_FREE, 0);
        long total = prefs.getLong(KEY_EXTERNAL_STORAGE_TOTAL, 0);

        if (available && total > 0) {
            return new ExternalStorageCache(available, free, total);
        }
        return null;
    }

    public static class ExternalStorageCache {
        public final boolean available;
        public final long free;
        public final long total;

        public ExternalStorageCache(boolean available, long free, long total) {
            this.available = available;
            this.free = free;
            this.total = total;
        }
    }

    // ============== CATEGORY COUNTS CACHE ==============
    public void cacheCategoryCounts(Map<String, Integer> counts) {
        try {
            JSONObject json = new JSONObject();
            for (Map.Entry<String, Integer> entry : counts.entrySet()) {
                json.put(entry.getKey(), entry.getValue());
            }

            SharedPreferences.Editor editor = prefs.edit();
            editor.putString(KEY_CATEGORY_COUNTS, json.toString());
            editor.putLong(KEY_LAST_CATEGORY_UPDATE, System.currentTimeMillis());
            editor.apply();

            Log.d(TAG, "Cached category counts: " + counts.size() + " categories");
        } catch (JSONException e) {
            Log.e(TAG, "Error caching category counts", e);
        }
    }

    public Map<String, Integer> getCategoryCountsCache() {
        long lastUpdate = prefs.getLong(KEY_LAST_CATEGORY_UPDATE, 0);
        if (System.currentTimeMillis() - lastUpdate < CACHE_VALIDITY_MS) {
            String jsonString = prefs.getString(KEY_CATEGORY_COUNTS, null);
            if (jsonString != null) {
                try {
                    Map<String, Integer> counts = new HashMap<>();
                    JSONObject json = new JSONObject(jsonString);

                    json.keys().forEachRemaining(key -> {
                        try {
                            counts.put(key, json.getInt(key));
                        } catch (JSONException e) {
                            Log.e(TAG, "Error parsing category count", e);
                        }
                    });

                    Log.d(TAG, "Returning cached category counts: " + counts.size() + " categories");
                    return counts;
                } catch (Exception e) {
                    Log.e(TAG, "Error parsing category counts cache", e);
                }
            }
        }
        return null;
    }

    // ============== STORAGE BREAKDOWN CACHE ==============
    public void cacheStorageBreakdown(Map<String, Long> breakdown) {
        try {
            JSONObject json = new JSONObject();
            for (Map.Entry<String, Long> entry : breakdown.entrySet()) {
                json.put(entry.getKey(), entry.getValue());
            }

            SharedPreferences.Editor editor = prefs.edit();
            editor.putString(KEY_STORAGE_BREAKDOWN, json.toString());
            editor.putLong(KEY_LAST_BREAKDOWN_UPDATE, System.currentTimeMillis());
            editor.apply();

            Log.d(TAG, "Cached storage breakdown: " + breakdown.size() + " categories");
        } catch (JSONException e) {
            Log.e(TAG, "Error caching storage breakdown", e);
        }
    }

    public Map<String, Long> getStorageBreakdownCache() {
        long lastUpdate = prefs.getLong(KEY_LAST_BREAKDOWN_UPDATE, 0);
        if (System.currentTimeMillis() - lastUpdate < CACHE_VALIDITY_MS) {
            String jsonString = prefs.getString(KEY_STORAGE_BREAKDOWN, null);
            if (jsonString != null) {
                try {
                    Map<String, Long> breakdown = new HashMap<>();
                    JSONObject json = new JSONObject(jsonString);

                    json.keys().forEachRemaining(key -> {
                        try {
                            breakdown.put(key, json.getLong(key));
                        } catch (JSONException e) {
                            Log.e(TAG, "Error parsing breakdown", e);
                        }
                    });

                    Log.d(TAG, "Returning cached storage breakdown: " + breakdown.size() + " categories");
                    return breakdown;
                } catch (Exception e) {
                    Log.e(TAG, "Error parsing storage breakdown cache", e);
                }
            }
        }
        return null;
    }

    // ============== CATEGORY FILES CACHE ==============
    public void cacheCategoryFiles(String category, List<FileItem> files) {
        try {
            JSONArray jsonArray = new JSONArray();
            for (FileItem item : files) {
                JSONObject json = new JSONObject();
                json.put("name", item.getName());
                json.put("path", item.getPath());
                json.put("size", item.getSize());
                json.put("lastModified", item.getLastModified());
                json.put("isDirectory", item.isDirectory());
                jsonArray.put(json);
            }

            SharedPreferences.Editor editor = prefs.edit();
            editor.putString(KEY_CATEGORY_FILES_PREFIX + category, jsonArray.toString());
            editor.putLong(KEY_CATEGORY_FILES_TIME_PREFIX + category, System.currentTimeMillis());
            editor.apply();

            Log.d(TAG, "Cached category files for " + category + ": " + files.size() + " files");
        } catch (JSONException e) {
            Log.e(TAG, "Error caching category files for " + category, e);
        }
    }

    public List<FileItem> getCategoryFilesCache(String category) {
        String key = KEY_CATEGORY_FILES_PREFIX + category;
        String timeKey = KEY_CATEGORY_FILES_TIME_PREFIX + category;

        long lastUpdate = prefs.getLong(timeKey, 0);
        if (System.currentTimeMillis() - lastUpdate < CACHE_VALIDITY_MS) {
            String jsonString = prefs.getString(key, null);
            if (jsonString != null) {
                try {
                    List<FileItem> files = new ArrayList<>();
                    JSONArray jsonArray = new JSONArray(jsonString);

                    for (int i = 0; i < jsonArray.length(); i++) {
                        JSONObject json = jsonArray.getJSONObject(i);
                        FileItem item = new FileItem(
                                new File(json.getString("path"))
                        );
                        files.add(item);
                    }

                    Log.d(TAG, "Returning cached category files for " + category + ": " + files.size() + " files");
                    return files;
                } catch (Exception e) {
                    Log.e(TAG, "Error parsing category files cache for " + category, e);
                }
            }
        }
        return null;
    }

    public boolean isCategoryFilesCacheValid(String category) {
        long lastUpdate = prefs.getLong(KEY_CATEGORY_FILES_TIME_PREFIX + category, 0);
        boolean isValid = System.currentTimeMillis() - lastUpdate < CACHE_VALIDITY_MS;
        Log.d(TAG, "Category files cache valid for " + category + ": " + isValid);
        return isValid;
    }

    // ============== CLEAR CACHE ==============
    public void clearAllCache() {
        prefs.edit().clear().apply();
        Log.d(TAG, "All cache cleared");
    }

    public void clearCache(String key) {
        prefs.edit().remove(key).apply();
        Log.d(TAG, "Cache cleared for key: " + key);
    }

    // ============== CACHE DATA CLASSES ==============
    public static class StorageCache {
        public final long total;
        public final long used;
        public final long free;
        public final long timestamp;

        public StorageCache(long total, long used, long free, long timestamp) {
            this.total = total;
            this.used = used;
            this.free = free;
            this.timestamp = timestamp;
        }
    }
}