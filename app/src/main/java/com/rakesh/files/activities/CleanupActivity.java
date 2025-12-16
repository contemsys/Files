package com.rakesh.files.activities;

import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.provider.MediaStore;
import android.util.Log;
import android.view.View;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.rakesh.files.FilesApplication;
import com.rakesh.files.R;
import com.rakesh.files.adapters.CleanupAdapter;
import com.rakesh.files.cache.CacheManager;
import com.rakesh.files.utils.BottomSpaceDecoration;
import com.rakesh.files.utils.FileUtils;
import com.rakesh.files.utils.RecyclerViewAnimator;
import com.rakesh.files.utils.StorageAnalyzer;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CleanupActivity extends AppCompatActivity implements CleanupAdapter.OnCleanupItemClickListener {

    private static final String TAG = "CleanupActivity";

    private RecyclerView cleanupRecyclerView;
    private CleanupAdapter cleanupAdapter;
    private StorageAnalyzer storageAnalyzer;
    private TextView totalUsedStorage, totalFreeStorage;
    private TextView storagePercentageText;
    private ProgressBar storageProgressBar;
    private ProgressBar loadingProgress;
    private TextView loadingText;
    private View refreshButton;

    // File counts for display
    private Map<String, Integer> fileCounts = new HashMap<>();
    private Map<String, Long> fileSizes = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_cleanup);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        initViews();
        loadStorageData();
    }

    private void initViews() {
        cleanupRecyclerView = findViewById(R.id.cleanup_recycler_view);
        cleanupRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        cleanupRecyclerView.addItemDecoration(new BottomSpaceDecoration(200));
        totalUsedStorage = findViewById(R.id.total_used_storage);
        totalFreeStorage = findViewById(R.id.total_free_storage);
        storagePercentageText = findViewById(R.id.storage_percentage_text);
        storageProgressBar = findViewById(R.id.storage_progress_bar);
        loadingProgress = findViewById(R.id.loading_progress);
        loadingText = findViewById(R.id.loading_text);
        refreshButton = findViewById(R.id.refresh_button);

        cleanupRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);

                if (cleanupAdapter != null) {
                    boolean isScrolling = newState != RecyclerView.SCROLL_STATE_IDLE;
                    cleanupAdapter.setScrolling(isScrolling);

                    if (isScrolling) {
                        RecyclerViewAnimator.clearAllAnimations(recyclerView);
                    }
                }
            }
        });

        // Setup refresh button
        if (refreshButton != null) {
            refreshButton.setOnClickListener(v -> {
                // Clear cache on manual refresh
                FilesApplication app = (FilesApplication) getApplication();
                app.clearCache();
                loadStorageData();
                Toast.makeText(this, "Refreshing storage analysis...", Toast.LENGTH_SHORT).show();
            });
        }

        // Initially hide RecyclerView until data loads
        cleanupRecyclerView.setVisibility(View.GONE);
    }

    private void loadStorageData() {
        // FIRST: Try enhanced cache manager
        CacheManager cacheManager = CacheManager.getInstance(this);

        // Try to get storage info from cache
        CacheManager.StorageCache storageCache = cacheManager.getStorageCache();
        Map<String, Long> breakdownCache = cacheManager.getStorageBreakdownCache();
        Map<String, Integer> countsCache = cacheManager.getCategoryCountsCache();

        if (storageCache != null && breakdownCache != null && countsCache != null) {
            // Create StorageResult from cache
            StorageAnalyzer.StorageResult cachedResult = new StorageAnalyzer.StorageResult();
            cachedResult.total = storageCache.total;
            cachedResult.used = storageCache.used;
            cachedResult.free = storageCache.free;

            // Fill breakdown from cache
            cachedResult.apps = breakdownCache.getOrDefault("Apps", 0L);
            cachedResult.images = breakdownCache.getOrDefault("Images", 0L);
            cachedResult.videos = breakdownCache.getOrDefault("Videos", 0L);
            cachedResult.audio = breakdownCache.getOrDefault("Audio", 0L);
            cachedResult.documents = breakdownCache.getOrDefault("Documents", 0L);
            cachedResult.apks = breakdownCache.getOrDefault("APKs", 0L);
            cachedResult.archives = breakdownCache.getOrDefault("Archives", 0L);
            cachedResult.trash = breakdownCache.getOrDefault("Trash", 0L);
            cachedResult.otherFiles = breakdownCache.getOrDefault("Other Files", 0L);
            cachedResult.system = breakdownCache.getOrDefault("System", 0L);
            cachedResult.systemOther = breakdownCache.getOrDefault("System Other", 0L);

            // Fill counts from cache
            cachedResult.appsCount = countsCache.getOrDefault("Apps", 0);
            cachedResult.imagesCount = countsCache.getOrDefault("Images", 0);
            cachedResult.videosCount = countsCache.getOrDefault("Videos", 0);
            cachedResult.audioCount = countsCache.getOrDefault("Audio", 0);
            cachedResult.documentsCount = countsCache.getOrDefault("Documents", 0);
            cachedResult.apksCount = countsCache.getOrDefault("APKs", 0);
            cachedResult.archivesCount = countsCache.getOrDefault("Archives", 0);
            cachedResult.trashCount = countsCache.getOrDefault("Trash", 0);

            // Update UI with cached data instantly
            updateUIWithCachedData(cachedResult, countsCache, breakdownCache);

            // Update analysis in background
            new Thread(() -> {
                analyzeStorage();
            }).start();

            return;
        }

        // SECOND: Check application cache (existing code)
        FilesApplication app = (FilesApplication) getApplication();
        if (app.isCacheValid()) {
            StorageAnalyzer.StorageResult cached = app.getStorageCache();
            Map<String, Integer> cachedCounts = app.getFileCountsCache();
            Map<String, Long> cachedSizes = app.getFileSizesCache();

            if (cached != null && cachedCounts != null && cachedSizes != null) {
                updateUIWithCachedData(cached, cachedCounts, cachedSizes);
                return;
            }
        }

        // THIRD: No cache available, show loading and analyze
        showLoading("Analyzing storage...");
        analyzeStorage();
    }

    private void showLoading(String message) {
        runOnUiThread(() -> {
            if (loadingText != null) {
                loadingText.setText(message);
                loadingText.setVisibility(View.VISIBLE);
            }
            if (loadingProgress != null) {
                loadingProgress.setVisibility(View.VISIBLE);
            }
            if (cleanupRecyclerView != null) {
                cleanupRecyclerView.setVisibility(View.GONE);
            }
        });
    }

    private void hideLoading() {
        runOnUiThread(() -> {
            if (loadingText != null) {
                loadingText.setVisibility(View.GONE);
            }
            if (loadingProgress != null) {
                loadingProgress.setVisibility(View.GONE);
            }
            if (cleanupRecyclerView != null) {
                cleanupRecyclerView.setVisibility(View.VISIBLE);
            }
        });
    }

    private void analyzeStorage() {
        storageAnalyzer = new StorageAnalyzer(this);

        new Thread(() -> {
            try {
                // 1) Get device totals (accurate)
                long totalBytes = 0L;
                long usedBytes = 0L;
                long freeBytes = 0L;

                try {
                    StorageAnalyzer analyzer = new StorageAnalyzer(CleanupActivity.this);
                    StorageAnalyzer.StorageResult basicInfo = analyzer.analyze();
                    totalBytes = basicInfo.total;
                    usedBytes = basicInfo.used;
                    freeBytes = basicInfo.free;
                } catch (Exception e) {
                    // Fallback to StatFs
                    Log.w(TAG, "StorageInfo API failed, falling back to StatFs", e);
                    File data = Environment.getDataDirectory();
                    StatFs stat = new StatFs(data.getPath());
                    long blockSize = stat.getBlockSizeLong();
                    long totalBlocks = stat.getBlockCountLong();
                    long availBlocks = stat.getAvailableBlocksLong();
                    totalBytes = totalBlocks * blockSize;
                    freeBytes = availBlocks * blockSize;
                    usedBytes = totalBytes - freeBytes;
                }

                // 2) Get category file counts using FileUtils (accurate counts)
                Map<String, Integer> categoryCounts = FileUtils.getCategoryFileCounts(CleanupActivity.this);

                // 3) Fast category calculations using MediaStore
                MediaQueryResult imagesResult = queryMediaStoreForSizesAndCount(MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
                long imagesSize = imagesResult.totalSize;
                int imagesCount = categoryCounts.getOrDefault("images", imagesResult.count);

                MediaQueryResult videosResult = queryMediaStoreForSizesAndCount(MediaStore.Video.Media.EXTERNAL_CONTENT_URI);
                long videosSize = videosResult.totalSize;
                int videosCount = categoryCounts.getOrDefault("videos", videosResult.count);

                MediaQueryResult audioResult = queryMediaStoreForSizesAndCount(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI);
                long audioSize = audioResult.totalSize;
                int audioCount = categoryCounts.getOrDefault("music", audioResult.count);

                MediaQueryResult docsResult = queryDocumentsSizeAndCount();
                long docsSize = docsResult.totalSize;
                int docsCount = categoryCounts.getOrDefault("docs", docsResult.count);

                // 4) Apps size using StorageStatsManager (best-effort)
                AppSizeResult appsResult = getInstalledAppsSizeAndCount();
                long appsSize = appsResult.totalSize;
                int appsCount = appsResult.count;

                // 5) APKs and archives - quick scan of Downloads directory only
                File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                long apksSize = 0L;
                long archivesSize = 0L;
                int apksCount = 0;
                int archivesCount = 0;
                if (downloads != null && downloads.exists() && downloads.canRead()) {
                    File[] dlFiles = downloads.listFiles();
                    if (dlFiles != null) {
                        for (File f : dlFiles) {
                            if (f.isFile()) {
                                String name = f.getName().toLowerCase();
                                if (name.endsWith(".apk")) {
                                    apksSize += f.length();
                                    apksCount++;
                                }
                                else if (name.endsWith(".zip") || name.endsWith(".rar") ||
                                        name.endsWith(".7z") || name.endsWith(".tar") ||
                                        name.endsWith(".gz")) {
                                    archivesSize += f.length();
                                    archivesCount++;
                                }
                            }
                        }
                    }
                }

                // 6) Recently Deleted (Trash)
                TrashResult trashResult = getTrashEstimateAndCount();
                long trashSize = trashResult.totalSize;
                int trashCount = trashResult.count;

                // 7) Build result map
                Map<String, Long> storageData = new HashMap<>();
                storageData.put("Apps", appsSize);
                storageData.put("Images", imagesSize);
                storageData.put("Videos", videosSize);
                storageData.put("Audio", audioSize);
                storageData.put("Documents", docsSize);
                storageData.put("APKs", apksSize);
                storageData.put("Archives", archivesSize);
                storageData.put("Recently Deleted", trashSize);

                // 8) Compute 'Other Files' as remainder
                long sumCategories = 0L;
                for (Long v : storageData.values()) sumCategories += v;

                long otherFiles = usedBytes - sumCategories;
                if (otherFiles < 0) otherFiles = 0;
                storageData.put("Other Files", otherFiles);

                // 9) Add system split
                long userTotal = sumCategories + otherFiles;
                long systemTotal = usedBytes - userTotal;
                if (systemTotal < 0) systemTotal = 0;
                long systemOS = (long) (systemTotal * 0.75);
                long systemOthers = systemTotal - systemOS;
                storageData.put("System", systemOS);
                storageData.put("System Other", systemOthers);

                // 10) Prepare file counts map for adapter
                fileCounts.clear();
                fileCounts.put("Apps", appsCount);
                fileCounts.put("Images", imagesCount);
                fileCounts.put("Videos", videosCount);
                fileCounts.put("Audio", audioCount);
                fileCounts.put("Documents", docsCount);
                fileCounts.put("APKs", apksCount);
                fileCounts.put("Archives", archivesCount);
                fileCounts.put("Recently Deleted", trashCount);
                fileCounts.put("Other Files", 0);
                fileCounts.put("System", 0);
                fileCounts.put("System Other", 0);

                // Store file sizes
                fileSizes = new HashMap<>(storageData);

                // 11) Create StorageResult for caching
                StorageAnalyzer.StorageResult result = new StorageAnalyzer.StorageResult();
                result.total = totalBytes;
                result.used = usedBytes;
                result.free = freeBytes;
                result.apps = appsSize;
                result.images = imagesSize;
                result.videos = videosSize;
                result.audio = audioSize;
                result.documents = docsSize;
                result.apks = apksSize;
                result.archives = archivesSize;
                result.trash = trashSize;
                result.otherFiles = otherFiles;
                result.system = systemOS;
                result.systemOther = systemOthers;
                result.appsCount = appsCount;
                result.imagesCount = imagesCount;
                result.videosCount = videosCount;
                result.audioCount = audioCount;
                result.documentsCount = docsCount;
                result.apksCount = apksCount;
                result.archivesCount = archivesCount;
                result.trashCount = trashCount;

                // 12) Cache the results
                FilesApplication app = (FilesApplication) getApplication();
                app.setStorageCache(result);
                app.setFileCountsCache(fileCounts, fileSizes);

                // 13) Update UI on main thread
                updateUIWithFreshData(result, fileCounts, fileSizes);

            } catch (Exception e) {
                Log.e(TAG, "Error analyzing storage", e);
                runOnUiThread(() -> {
                    hideLoading();
                    Toast.makeText(CleanupActivity.this,
                            "Error analyzing storage. Using basic info.",
                            Toast.LENGTH_LONG).show();
                    performFallbackDisplay();
                });
            }
        }).start();
    }

    private void updateUIWithCachedData(StorageAnalyzer.StorageResult cached,
                                        Map<String, Integer> cachedCounts,
                                        Map<String, Long> cachedSizes) {
        runOnUiThread(() -> {
            // Update storage summary
            totalUsedStorage.setText(FileUtils.formatFileSize(cached.used));
            totalFreeStorage.setText(FileUtils.formatFileSize(cached.free));

            if (storageProgressBar != null && storagePercentageText != null) {
                float percent = cached.total > 0 ? (cached.used * 100f / cached.total) : 0f;
                storageProgressBar.setProgress(Math.min(100, Math.round(percent)));
                storagePercentageText.setText(String.format("%.0f%% Used", percent));
            }

            // Store file counts and sizes
            fileCounts = cachedCounts;
            fileSizes = cachedSizes;

            // Create adapter with cached data
            cleanupAdapter = new CleanupAdapter(fileSizes, fileCounts);
            cleanupAdapter.setOnCleanupItemClickListener(CleanupActivity.this);
            cleanupRecyclerView.setAdapter(cleanupAdapter);
            cleanupRecyclerView.setVisibility(View.VISIBLE);

            Toast.makeText(this, "Using cached analysis", Toast.LENGTH_SHORT).show();
        });
    }

    private void updateUIWithFreshData(StorageAnalyzer.StorageResult result,
                                       Map<String, Integer> counts,
                                       Map<String, Long> sizes) {
        runOnUiThread(() -> {
            hideLoading();

            // Update storage summary
            totalUsedStorage.setText(FileUtils.formatFileSize(result.used));
            totalFreeStorage.setText(FileUtils.formatFileSize(result.free));

            if (storageProgressBar != null && storagePercentageText != null) {
                float percent = result.total > 0 ? (result.used * 100f / result.total) : 0f;
                storageProgressBar.setProgress(Math.min(100, Math.round(percent)));
                storagePercentageText.setText(String.format("%.0f%% Used", percent));
            }

            // Update file counts and sizes
            fileCounts = counts;
            fileSizes = sizes;

            // Create adapter with fresh data
            cleanupAdapter = new CleanupAdapter(fileSizes, fileCounts);
            cleanupAdapter.setOnCleanupItemClickListener(CleanupActivity.this);
            cleanupRecyclerView.setAdapter(cleanupAdapter);
            cleanupRecyclerView.setVisibility(View.VISIBLE);

            Toast.makeText(this, "Storage analysis complete", Toast.LENGTH_SHORT).show();
        });
    }

    /**
     * Query MediaStore for size sum and count at given URI
     */
    private MediaQueryResult queryMediaStoreForSizesAndCount(Uri collectionUri) {
        long total = 0L;
        int count = 0;
        Cursor cursor = null;
        try {
            String[] projection = new String[]{MediaStore.MediaColumns.SIZE};
            cursor = getContentResolver().query(collectionUri, projection, null, null, null);
            if (cursor != null) {
                int idx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE);
                count = cursor.getCount();
                while (cursor.moveToNext()) {
                    long s = 0L;
                    try {
                        s = cursor.isNull(idx) ? 0L : cursor.getLong(idx);
                    } catch (Exception ignored) {}
                    total += s;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "MediaStore query failed for " + collectionUri, e);
        } finally {
            if (cursor != null) cursor.close();
        }
        return new MediaQueryResult(total, count);
    }

    private static class MediaQueryResult {
        long totalSize;
        int count;

        MediaQueryResult(long totalSize, int count) {
            this.totalSize = totalSize;
            this.count = count;
        }
    }

    /**
     * Query common document mimetypes via MediaStore.Files
     */
    private MediaQueryResult queryDocumentsSizeAndCount() {
        long total = 0L;
        int count = 0;
        Cursor cursor = null;
        try {
            Uri uri = MediaStore.Files.getContentUri("external");
            String selection = MediaStore.Files.FileColumns.MIME_TYPE + "=?"
                    + " OR " + MediaStore.Files.FileColumns.MIME_TYPE + "=?"
                    + " OR " + MediaStore.Files.FileColumns.MIME_TYPE + "=?"
                    + " OR " + MediaStore.Files.FileColumns.MIME_TYPE + "=?";
            String[] args = new String[]{"application/pdf", "application/msword",
                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                    "text/plain"};
            String[] projection = new String[]{MediaStore.Files.FileColumns.SIZE};

            cursor = getContentResolver().query(uri, projection, selection, args, null);
            if (cursor != null) {
                int idx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE);
                count = cursor.getCount();
                while (cursor.moveToNext()) {
                    long s = 0L;
                    try { s = cursor.isNull(idx) ? 0L : cursor.getLong(idx); } catch (Exception ignored) {}
                    total += s;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Documents query failed", e);
        } finally {
            if (cursor != null) cursor.close();
        }
        return new MediaQueryResult(total, count);
    }

    /**
     * Estimate installed apps size using StorageStatsManager (best-effort).
     */
    private AppSizeResult getInstalledAppsSizeAndCount() {
        long total = 0L;
        int count = 0;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            try {
                PackageManager pm = getPackageManager();
                List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
                count = apps.size();
                // Estimate size for older Android versions
                total = count * 30L * 1024 * 1024; // Estimate 30MB per app
            } catch (Exception e) {
                Log.w(TAG, "Failed to get app count", e);
            }
            return new AppSizeResult(total, count);
        }

        try {
            StorageStatsManager statsManager = (StorageStatsManager) getSystemService(Context.STORAGE_STATS_SERVICE);
            PackageManager pm = getPackageManager();
            List<ApplicationInfo> apps = pm.getInstalledApplications(PackageManager.GET_META_DATA);
            count = apps.size();

            for (ApplicationInfo ai : apps) {
                try {
                    java.util.UUID uuid = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && ai.storageUuid != null)
                            ? ai.storageUuid
                            : StorageManager.UUID_DEFAULT;

                    StorageStats st = statsManager.queryStatsForUid(uuid, ai.uid);
                    long appBytes = safeLong(st.getAppBytes());
                    long dataBytes = safeLong(st.getDataBytes());
                    long cacheBytes = safeLong(st.getCacheBytes());
                    total += (appBytes + dataBytes + cacheBytes);
                } catch (SecurityException se) {
                    Log.w(TAG, "No permission to query stats for uid " + ai.uid, se);
                } catch (Exception ex) {
                    Log.w(TAG, "Failed to query stats for uid " + ai.uid, ex);
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "getInstalledAppsSize failed", e);
        }
        return new AppSizeResult(total, count);
    }

    private static class AppSizeResult {
        long totalSize;
        int count;

        AppSizeResult(long totalSize, int count) {
            this.totalSize = totalSize;
            this.count = count;
        }
    }

    private long safeLong(Long v) {
        return (v == null) ? 0L : v;
    }

    /**
     * Quick estimate of Trash (Recently Deleted).
     */
    private TrashResult getTrashEstimateAndCount() {
        long total = 0L;
        int count = 0;
        try {
            // Try Android provider trash
            File t1 = new File("/storage/emulated/0/Android/data/com.android.providers.media/trash");
            if (t1.exists()) {
                FolderSizeResult result = folderSizeAndCountLimited(t1, 6);
                total += result.totalSize;
                count += result.count;
            }

            // Some OEMs keep .trash or .recycle in Downloads
            File downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (downloads != null) {
                File trash2 = new File(downloads, ".trash");
                if (trash2.exists()) {
                    FolderSizeResult result = folderSizeAndCountLimited(trash2, 6);
                    total += result.totalSize;
                    count += result.count;
                }
                File recycle = new File(downloads, ".recycle");
                if (recycle.exists()) {
                    FolderSizeResult result = folderSizeAndCountLimited(recycle, 6);
                    total += result.totalSize;
                    count += result.count;
                }
            }
        } catch (Exception e) {
            Log.w(TAG, "Trash estimate failed", e);
        }
        return new TrashResult(total, count);
    }

    private static class TrashResult {
        long totalSize;
        int count;

        TrashResult(long totalSize, int count) {
            this.totalSize = totalSize;
            this.count = count;
        }
    }

    private static class FolderSizeResult {
        long totalSize;
        int count;

        FolderSizeResult(long totalSize, int count) {
            this.totalSize = totalSize;
            this.count = count;
        }
    }

    /**
     * Limited-depth folder size and count
     */
    private FolderSizeResult folderSizeAndCountLimited(File folder, int maxDepth) {
        if (folder == null || !folder.exists()) return new FolderSizeResult(0L, 0);
        return folderSizeAndCountLimitedInternal(folder, maxDepth, 0);
    }

    private FolderSizeResult folderSizeAndCountLimitedInternal(File folder, int maxDepth, int curDepth) {
        long total = 0L;
        int count = 0;
        if (curDepth > maxDepth) return new FolderSizeResult(0L, 0);
        File[] files = folder.listFiles();
        if (files == null) return new FolderSizeResult(0L, 0);
        for (File f : files) {
            if (f.isFile()) {
                total += f.length();
                count++;
            }
            else {
                FolderSizeResult result = folderSizeAndCountLimitedInternal(f, maxDepth, curDepth + 1);
                total += result.totalSize;
                count += result.count;
            }
        }
        return new FolderSizeResult(total, count);
    }

    /**
     * When fast analysis fails, show simple fallback distribution
     */
    private void performFallbackDisplay() {
        try {
            StorageAnalyzer analyzer = new StorageAnalyzer(CleanupActivity.this);
            StorageAnalyzer.StorageResult basicInfo = analyzer.analyze();

            if (totalUsedStorage != null) {
                totalUsedStorage.setText(FileUtils.formatFileSize(basicInfo.used));
            }
            if (totalFreeStorage != null) {
                totalFreeStorage.setText(FileUtils.formatFileSize(basicInfo.free));
            }

            if (storageProgressBar != null && storagePercentageText != null) {
                float percentage = basicInfo.total > 0 ?
                        (basicInfo.used * 100f / basicInfo.total) : 0;
                storageProgressBar.setProgress((int) percentage);
                storagePercentageText.setText(String.format("%.0f%% Used", percentage));
            }

            // Create fallback data
            Map<String, Long> fallbackData = createFallbackData(basicInfo.used);
            Map<String, Integer> fallbackCounts = createFallbackCounts(fallbackData);

            if (cleanupRecyclerView != null) {
                cleanupAdapter = new CleanupAdapter(fallbackData, fallbackCounts);
                cleanupAdapter.setOnCleanupItemClickListener(CleanupActivity.this);
                cleanupRecyclerView.setAdapter(cleanupAdapter);
                cleanupRecyclerView.setVisibility(View.VISIBLE);
            }
        } catch (Exception ex) {
            Log.e(TAG, "Error in fallback", ex);
            Toast.makeText(CleanupActivity.this,
                    "Failed to load storage data. Please try again.",
                    Toast.LENGTH_LONG).show();
        }
    }

    private Map<String, Long> createFallbackData(long totalUsed) {
        Map<String, Long> fallbackData = new HashMap<>();
        fallbackData.put("Apps", (long) (totalUsed * 0.35));
        fallbackData.put("Images", (long) (totalUsed * 0.20));
        fallbackData.put("Videos", (long) (totalUsed * 0.20));
        fallbackData.put("Audio", (long) (totalUsed * 0.05));
        fallbackData.put("Documents", (long) (totalUsed * 0.05));
        fallbackData.put("APKs", (long) (totalUsed * 0.01));
        fallbackData.put("Archives", (long) (totalUsed * 0.01));
        fallbackData.put("Recently Deleted", (long) (totalUsed * 0.01));

        long allocated = 0;
        for (Long v : fallbackData.values()) allocated += v;
        fallbackData.put("Other Files", Math.max(0, totalUsed - allocated));

        fallbackData.put("System", 8L * 1024 * 1024 * 1024);
        fallbackData.put("System Other", 2L * 1024 * 1024 * 1024L);

        return fallbackData;
    }

    private Map<String, Integer> createFallbackCounts(Map<String, Long> fallbackData) {
        Map<String, Integer> counts = new HashMap<>();

        counts.put("Apps", estimateCount(fallbackData.get("Apps"), 30 * 1024 * 1024));
        counts.put("Images", estimateCount(fallbackData.get("Images"), 5 * 1024 * 1024));
        counts.put("Videos", estimateCount(fallbackData.get("Videos"), 100 * 1024 * 1024));
        counts.put("Audio", estimateCount(fallbackData.get("Audio"), 8 * 1024 * 1024));
        counts.put("Documents", estimateCount(fallbackData.get("Documents"), 2 * 1024 * 1024));
        counts.put("APKs", estimateCount(fallbackData.get("APKs"), 40 * 1024 * 1024));
        counts.put("Archives", estimateCount(fallbackData.get("Archives"), 15 * 1024 * 1024));
        counts.put("Recently Deleted", 10);
        counts.put("Other Files", 0);
        counts.put("System", 0);
        counts.put("System Other", 0);

        return counts;
    }

    private int estimateCount(long size, long avgFileSize) {
        if (size <= 0 || avgFileSize <= 0) return 0;
        int count = (int) (size / avgFileSize);
        return Math.max(1, count);
    }

    @Override
    public void onCleanupItemClick(String category, long size, int count) {
        if (size == 0) {
            Toast.makeText(this,
                    category + " has no data to clean up",
                    Toast.LENGTH_SHORT).show();
            return;
        }

        String message = "What would you like to do with " + category + "?\n";
        message += "Total size: " + FileUtils.formatFileSize(size);
        message += " | " + count + " item" + (count != 1 ? "s" : "");
        Toast.makeText(this, message, Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
    }
}