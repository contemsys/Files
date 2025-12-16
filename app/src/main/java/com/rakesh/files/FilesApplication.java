package com.rakesh.files;

import android.app.Application;
import android.content.SharedPreferences;
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;

import com.rakesh.files.cache.CacheManager;
import com.rakesh.files.services.BackgroundUpdateService;
import com.rakesh.files.utils.FileUtils;
import com.rakesh.files.utils.StorageAnalyzer;

import java.util.HashMap;
import java.util.Map;

public class FilesApplication extends Application {

    private static FilesApplication instance;
    private SharedPreferences prefs;

    // Storage cache
    private StorageAnalyzer.StorageResult cachedStorageResult;
    private long lastCacheTime = 0;
    private static final long CACHE_VALIDITY_MS = 60000; // 1 minute

    // File counts cache (for showing "X Files" in CleanupActivity)
    private Map<String, Integer> cachedFileCounts;
    private Map<String, Long> cachedFileSizes;

    @Override
    public void onCreate() {
        super.onCreate();
        instance = this;
        prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);

        // Initialize FileUtils with context
        try {
            FileUtils.initialize(this);
            Log.d("FilesApplication", "FileUtils initialized successfully");
        } catch (Exception e) {
            Log.e("FilesApplication", "Error initializing FileUtils", e);
        }

        // Set default night mode
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);

        // Pre-warm cache in background
        new Thread(() -> {
            try {
                CacheManager cacheManager = CacheManager.getInstance(this);
                Log.d("FilesApplication", "Starting cache pre-warm");

                // Pre-cache some default values if no cache exists
                if (!cacheManager.isStorageCacheValid()) {
                    Log.d("FilesApplication", "No valid storage cache found, setting defaults");
                    // Default storage values
                    cacheManager.cacheStorageInfo(128L * 1024 * 1024 * 1024, // 128GB total
                            64L * 1024 * 1024 * 1024,   // 64GB used
                            64L * 1024 * 1024 * 1024);  // 64GB free
                }

                // Default category counts
                Map<String, Integer> defaultCounts = new HashMap<>();
                defaultCounts.put("docs", 0);
                defaultCounts.put("images", 0);
                defaultCounts.put("videos", 0);
                defaultCounts.put("music", 0);
                cacheManager.cacheCategoryCounts(defaultCounts);

                Log.d("FilesApplication", "Cache pre-warm completed successfully");

            } catch (Exception e) {
                Log.e("FilesApplication", "Error pre-warming cache", e);
            }
        }).start();
    }

    public static FilesApplication getInstance() {
        return instance;
    }

    public SharedPreferences getPrefs() {
        return prefs;
    }

    // Storage cache methods
    public void setStorageCache(StorageAnalyzer.StorageResult result) {
        this.cachedStorageResult = result;
        this.lastCacheTime = System.currentTimeMillis();
        Log.d("FilesApplication", "Storage cache set (age reset)");
    }

    public StorageAnalyzer.StorageResult getStorageCache() {
        if (cachedStorageResult != null &&
                (System.currentTimeMillis() - lastCacheTime) < CACHE_VALIDITY_MS) {
            long age = System.currentTimeMillis() - lastCacheTime;
            Log.d("FilesApplication", "Returning valid storage cache (age: " + age + "ms)");
            return cachedStorageResult;
        }
        Log.d("FilesApplication", "No valid storage cache in memory");
        return null;
    }

    public boolean isCacheValid() {
        boolean isValid = cachedStorageResult != null &&
                (System.currentTimeMillis() - lastCacheTime) < CACHE_VALIDITY_MS;
        Log.d("FilesApplication", "Memory cache valid: " + isValid);
        return isValid;
    }

    public void clearCache() {
        cachedStorageResult = null;
        cachedFileCounts = null;
        cachedFileSizes = null;
        lastCacheTime = 0;
        Log.d("FilesApplication", "Memory cache cleared");
    }

    // File counts cache methods
    public void setFileCountsCache(Map<String, Integer> counts,
                                   Map<String, Long> sizes) {
        this.cachedFileCounts = new HashMap<>(counts);
        this.cachedFileSizes = new HashMap<>(sizes);
        Log.d("FilesApplication", "File counts cache set: " + counts.size() + " categories");
    }

    public Map<String, Integer> getFileCountsCache() {
        if (cachedFileCounts != null) {
            Log.d("FilesApplication", "Returning file counts cache: " + cachedFileCounts.size() + " categories");
            return new HashMap<>(cachedFileCounts);
        }
        Log.d("FilesApplication", "No file counts cache in memory");
        return null;
    }

    public Map<String, Long> getFileSizesCache() {
        if (cachedFileSizes != null) {
            Log.d("FilesApplication", "Returning file sizes cache: " + cachedFileSizes.size() + " categories");
            return new HashMap<>(cachedFileSizes);
        }
        Log.d("FilesApplication", "No file sizes cache in memory");
        return null;
    }

    // Add this method to start services safely
    public void startServicesIfPermitted() {
        boolean permissionsGranted = prefs.getBoolean("permissions_granted", false);

        if (permissionsGranted) {
            try {
                BackgroundUpdateService.startService(this);
                Log.d("FilesApplication", "Background services started");
            } catch (Exception e) {
                Log.e("FilesApplication", "Failed to start background service", e);
            }
        } else {
            Log.d("FilesApplication", "Skipping service start - permissions not granted");
        }
    }

    @Override
    public void onTerminate() {
        super.onTerminate();
        BackgroundUpdateService.stopService(this);
        Log.d("FilesApplication", "Application terminating, stopping services");
    }
}