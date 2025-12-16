package com.rakesh.files.services;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.util.Log;

import androidx.annotation.Nullable;

import com.rakesh.files.cache.CacheManager;
import com.rakesh.files.models.FileItem;
import com.rakesh.files.models.RecentFileItem;
import com.rakesh.files.utils.FileUtils;
import com.rakesh.files.utils.StorageAnalyzer;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class BackgroundUpdateService extends Service {
    private static final String TAG = "BackgroundUpdateService";

    private Looper serviceLooper;
    private ServiceHandler serviceHandler;
    private ExecutorService executorService;
    private CacheManager cacheManager;

    // Update intervals
    private static final long UPDATE_INTERVAL_STORAGE = 60000; // 1 minute
    private static final long UPDATE_INTERVAL_RECENT = 30000; // 30 seconds
    private static final long UPDATE_INTERVAL_CATEGORY_COUNTS = 120000; // 2 minutes
    private static final long UPDATE_INTERVAL_STORAGE_BREAKDOWN = 180000; // 3 minutes

    // Last update times
    private long lastStorageUpdate = 0;
    private long lastRecentUpdate = 0;
    private long lastCategoryCountsUpdate = 0;
    private long lastStorageBreakdownUpdate = 0;

    private final class ServiceHandler extends Handler {
        ServiceHandler(Looper looper) {
            super(looper);
        }

        @Override
        public void handleMessage(Message msg) {
            performBackgroundUpdates();
        }
    }

    @Override
    public void onCreate() {
        super.onCreate();

        // Start the handler thread
        HandlerThread thread = new HandlerThread("BackgroundUpdateServiceThread");
        thread.start();

        serviceLooper = thread.getLooper();
        serviceHandler = new ServiceHandler(serviceLooper);
        executorService = Executors.newFixedThreadPool(4);
        cacheManager = CacheManager.getInstance(this);

        Log.d(TAG, "Background update service started");
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        // Check if permissions are granted before doing anything
        SharedPreferences prefs = getSharedPreferences("app_prefs", MODE_PRIVATE);
        boolean permissionsGranted = prefs.getBoolean("permissions_granted", false);

        if (!permissionsGranted) {
            Log.w(TAG, "Permissions not granted, stopping service");
            stopSelf();
            return START_NOT_STICKY;
        }

        Message msg = serviceHandler.obtainMessage();
        msg.arg1 = startId;
        serviceHandler.sendMessage(msg);

        // Schedule periodic updates
        scheduleUpdates();

        return START_STICKY;
    }

    private void scheduleUpdates() {
        Handler mainHandler = new Handler(Looper.getMainLooper());

        // Schedule storage updates
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateStorageInfo();
                mainHandler.postDelayed(this, UPDATE_INTERVAL_STORAGE);
            }
        }, UPDATE_INTERVAL_STORAGE);

        // Schedule recent files updates
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateRecentFiles();
                mainHandler.postDelayed(this, UPDATE_INTERVAL_RECENT);
            }
        }, UPDATE_INTERVAL_RECENT);

        // Schedule category counts updates
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateCategoryCounts();
                mainHandler.postDelayed(this, UPDATE_INTERVAL_CATEGORY_COUNTS);
            }
        }, UPDATE_INTERVAL_CATEGORY_COUNTS);

        // Schedule storage breakdown updates
        mainHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                updateStorageBreakdown();
                mainHandler.postDelayed(this, UPDATE_INTERVAL_STORAGE_BREAKDOWN);
            }
        }, UPDATE_INTERVAL_STORAGE_BREAKDOWN);
    }

    private void performBackgroundUpdates() {
        executorService.execute(() -> {
            try {
                // Update storage info if needed
                if (System.currentTimeMillis() - lastStorageUpdate > UPDATE_INTERVAL_STORAGE) {
                    updateStorageInfo();
                }

                // Update recent files if needed
                if (System.currentTimeMillis() - lastRecentUpdate > UPDATE_INTERVAL_RECENT) {
                    updateRecentFiles();
                }

                // Update category counts if needed
                if (System.currentTimeMillis() - lastCategoryCountsUpdate > UPDATE_INTERVAL_CATEGORY_COUNTS) {
                    updateCategoryCounts();
                }

                // Update storage breakdown if needed
                if (System.currentTimeMillis() - lastStorageBreakdownUpdate > UPDATE_INTERVAL_STORAGE_BREAKDOWN) {
                    updateStorageBreakdown();
                }

            } catch (Exception e) {
                Log.e(TAG, "Error in background updates", e);
            }
        });
    }

    private void updateStorageInfo() {
        try {
            StorageAnalyzer analyzer = new StorageAnalyzer(this);
            StorageAnalyzer.StorageResult result = analyzer.getBasicStorageInfo();

            // Only cache if we got valid data
            if (result.total > 0) {
                cacheManager.cacheStorageInfo(result.total, result.used, result.free);
                lastStorageUpdate = System.currentTimeMillis();
                Log.d(TAG, "Storage info updated in background");
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Cannot update storage info - permissions issue: " + e.getMessage());
        } catch (Exception e) {
            Log.e(TAG, "Error updating storage info", e);
        }
    }

    private void updateRecentFiles() {
        try {
            List<RecentFileItem> recentFiles = FileUtils.getQuickRecentFiles(10);
            if (recentFiles != null && !recentFiles.isEmpty()) {
                cacheManager.cacheRecentFiles(recentFiles);
                lastRecentUpdate = System.currentTimeMillis();
                Log.d(TAG, "Recent files updated in background: " + recentFiles.size());
            }
        } catch (SecurityException e) {
            Log.w(TAG, "Cannot update recent files - permissions issue: " + e.getMessage());
        } catch (Exception e) {
            Log.e(TAG, "Error updating recent files", e);
        }
    }

    private void updateCategoryCounts() {
        try {
            Map<String, Integer> categoryCounts = FileUtils.getCategoryFileCounts(this);
            cacheManager.cacheCategoryCounts(categoryCounts);
            lastCategoryCountsUpdate = System.currentTimeMillis();

            Log.d(TAG, "Category counts updated in background");
        } catch (Exception e) {
            Log.e(TAG, "Error updating category counts", e);
        }
    }

    private void updateStorageBreakdown() {
        try {
            StorageAnalyzer analyzer = new StorageAnalyzer(this);
            StorageAnalyzer.StorageResult result = analyzer.analyze();

            // Convert to breakdown map
            Map<String, Long> breakdown = new java.util.HashMap<>();
            breakdown.put("Apps", result.apps);
            breakdown.put("Images", result.images);
            breakdown.put("Videos", result.videos);
            breakdown.put("Audio", result.audio);
            breakdown.put("Documents", result.documents);
            breakdown.put("APKs", result.apks);
            breakdown.put("Archives", result.archives);
            breakdown.put("Trash", result.trash);
            breakdown.put("Other Files", result.otherFiles);
            breakdown.put("System", result.system);
            breakdown.put("System Other", result.systemOther);

            cacheManager.cacheStorageBreakdown(breakdown);
            lastStorageBreakdownUpdate = System.currentTimeMillis();

            Log.d(TAG, "Storage breakdown updated in background");
        } catch (Exception e) {
            Log.e(TAG, "Error updating storage breakdown", e);
        }
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (executorService != null) {
            executorService.shutdownNow();
        }
        Log.d(TAG, "Background update service stopped");
    }

    // Static method to start the service
    public static void startService(Context context) {
        Intent intent = new Intent(context, BackgroundUpdateService.class);
        context.startService(intent);
    }

    public static void stopService(Context context) {
        Intent intent = new Intent(context, BackgroundUpdateService.class);
        context.stopService(intent);
    }
}