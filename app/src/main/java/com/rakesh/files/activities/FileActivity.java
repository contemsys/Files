package com.rakesh.files.activities;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.graphics.drawable.AnimationDrawable;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationUtils;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.rakesh.files.FilesApplication;
import com.rakesh.files.R;
import com.rakesh.files.adapters.RecentFileAdapter;
import com.rakesh.files.cache.CacheManager;
import com.rakesh.files.models.RecentFileItem;
import com.rakesh.files.utils.BottomSpaceDecoration;
import com.rakesh.files.utils.FileUtils;
import com.rakesh.files.utils.RecyclerViewAnimator;
import com.rakesh.files.utils.StorageAnalyzer;
import com.rakesh.files.views.CircularStorageView;

import java.io.File;
import java.text.DecimalFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

public class FileActivity extends AppCompatActivity implements
        RecentFileAdapter.OnRecentFileClickListener,
        SwipeRefreshLayout.OnRefreshListener {

    private static final String TAG = "FileActivity";

    private ImageButton btnHome, btnLocal, btnCloud, btnNetwork, btnSearch;
    private TextView freeStorageText, usedStorageText;
    private LinearLayout categoryDocs, categoryImages, categoryVideos, categoryMusic;
    private LinearLayout cleanupButton;
    private CircularStorageView circularStorageView;
    private ProgressBar categoryLoadingProgress, internalStorageProgress;
    private CardView cardInternal, cardOther;

    // Recent Files components
    private RecyclerView recentRecyclerView;
    private RecentFileAdapter recentFileAdapter;
    private SwipeRefreshLayout swipeRefreshLayout;
    private TextView recentTitle;
    private List<RecentFileItem> recentFileList = new ArrayList<>();

    // Animation objects
    private Animation touchScaleDown, touchScaleUp;
    private Animation buttonPress, buttonRelease;
    private Animation cardPress, cardRelease;

    // Toggle state for cleanup button
    private boolean isCleanupButtonVisible = false;
    private Handler cleanupAutoHideHandler = new Handler();
    private Runnable autoHideRunnable;

    // Storage calculation
    private static final DecimalFormat SIZE_FORMAT = new DecimalFormat("#.#");
    private StorageAnalyzer storageAnalyzer;
    private boolean isStorageAnalysisRunning = false;
    private boolean useSimpleRecentMode = false;

    // Use AtomicInteger for thread-safe counter
    private final AtomicInteger recentFileLoadAttempts = new AtomicInteger(0);

    // Performance optimization variables
    private boolean isHomeVisible = false;
    private boolean isRecentFilesLoading = false;
    private Handler delayedHandler = new Handler(Looper.getMainLooper());
    private long lastDeepAnalysisTime = 0;
    private static final long DEEP_ANALYSIS_INTERVAL = 60000; // 1 minute
    private static final long CACHE_VALIDITY_FOR_HOME = 120000; // 2 minutes

    // Cache tracking
    private long lastStorageCacheTime = 0;
    private long lastRecentFilesCacheTime = 0;

    // Category count display
    private TextView docsLabel, imagesLabel, videosLabel, musicLabel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        try {
            EdgeToEdge.enable(this);
            setContentView(R.layout.activity_file);

            ViewCompat.setOnApplyWindowInsetsListener(
                    findViewById(android.R.id.content),
                    (v, insets) -> {
                        Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
                        v.setPadding(
                                systemBars.left,
                                systemBars.top,
                                systemBars.right,
                                systemBars.bottom
                        );
                        return insets;
                    }
            );

            /* ---------------- Back Press Handling (NEW) ---------------- */
            getOnBackPressedDispatcher().addCallback(this,
                    new OnBackPressedCallback(true) {
                        @Override
                        public void handleOnBackPressed() {
                            // Move app to background instead of closing
                            moveTaskToBack(true);
                        }
                    });
            /* ------------------------------------------------------------ */

            initViews();
            loadAnimations();
            setupBottomNavigation();
            setupCategoryClicks();
            setupCleanupButton();
            setupCardAnimations();
            setupRecentFiles();

            animateStorageView();

            // Check if permissions are granted
            boolean permissionsGranted = getSharedPreferences("app_prefs", MODE_PRIVATE)
                    .getBoolean("permissions_granted", false);

            if (permissionsGranted) {
                // Ensure background services are running
                FilesApplication.getInstance().startServicesIfPermitted();

                // 1. Show INSTANT cached data
                showInstantCachedData();

                // 2. Update storage card with cached data
                updateStorageCardDetails();

                // 3. Animate UI immediately
                animateInitialLoad();

                // 4. Update with fresh data in background
                updateAllDataInBackground();
            } else {
                // Show message that permissions are needed
                showPermissionsRequiredMessage();
            }

            // 5. Schedule background updates (will check permissions internally)
            scheduleBackgroundUpdates();

        } catch (Exception e) {
            Log.e(TAG, "Error loading app interface", e);
            Toast.makeText(this, "Error loading app interface", Toast.LENGTH_SHORT).show();
        }
    }


    private void showPermissionsRequiredMessage() {
        runOnUiThread(() -> {
            // Show placeholder data
            if (freeStorageText != null) freeStorageText.setText("--");
            if (usedStorageText != null) usedStorageText.setText("--");

            // Show message
            Toast.makeText(this,
                    "Grant storage permissions to view files",
                    Toast.LENGTH_LONG).show();

            // Disable interactive elements that require permissions
            if (cleanupButton != null) {
                cleanupButton.setEnabled(false);
                cleanupButton.setAlpha(0.5f);
            }

            // Disable category clicks
            if (categoryDocs != null) categoryDocs.setEnabled(false);
            if (categoryImages != null) categoryImages.setEnabled(false);
            if (categoryVideos != null) categoryVideos.setEnabled(false);
            if (categoryMusic != null) categoryMusic.setEnabled(false);

            // Clear recent files list
            if (recentFileAdapter != null) {
                recentFileList.clear();
                recentFileAdapter.notifyDataSetChanged();
            }
        });
    }

    private void showInstantCachedData() {
        CacheManager cacheManager = CacheManager.getInstance(this);

        // 1. Show cached storage info instantly
        CacheManager.StorageCache storageCache = cacheManager.getStorageCache();
        if (storageCache != null) {
            StorageAnalyzer.StorageResult storageResult = new StorageAnalyzer.StorageResult();
            storageResult.total = storageCache.total;
            storageResult.used = storageCache.used;
            storageResult.free = storageCache.free;
            updateUIWithBasicStorageInfo(storageResult);
        }

        // 2. Show cached recent files instantly
        List<RecentFileItem> cachedRecentFiles = cacheManager.getRecentFilesCache();
        if (cachedRecentFiles != null && !cachedRecentFiles.isEmpty()) {
            recentFileList.clear();
            recentFileList.addAll(cachedRecentFiles);
            recentFileAdapter.notifyDataSetChanged();
            Log.d(TAG, "Showing " + cachedRecentFiles.size() + " cached recent files");
        }

        // 3. Show cached category counts instantly (FIXED)
        Map<String, Integer> cachedCounts = cacheManager.getCategoryCountsCache();
        if (cachedCounts != null && !cachedCounts.isEmpty()) {
            updateCategoryCountsFromCache(cachedCounts);
        } else {
            // If no cache, show placeholders and load in background
            showPlaceholderCategoryCounts();
            updateCategoryCounts(); // Load in background
        }

        // 4. Show cached storage breakdown for circular view
        Map<String, Long> cachedBreakdown = cacheManager.getStorageBreakdownCache();
        if (cachedBreakdown != null && circularStorageView != null) {
            circularStorageView.setStorageByCategory(cachedBreakdown);
        }
    }

    private void showPlaceholderCategoryCounts() {
        runOnUiThread(() -> {
            if (docsLabel != null) {
                docsLabel.setText("Docs\n...");
            }
            if (imagesLabel != null) {
                imagesLabel.setText("Images\n...");
            }
            if (videosLabel != null) {
                videosLabel.setText("Videos\n...");
            }
            if (musicLabel != null) {
                musicLabel.setText("Music\n...");
            }
        });
    }

    private void updateAllDataInBackground() {
        // Check permissions first
        boolean permissionsGranted = getSharedPreferences("app_prefs", MODE_PRIVATE)
                .getBoolean("permissions_granted", false);

        if (!permissionsGranted) {
            Log.w(TAG, "Cannot update data - permissions not granted");
            showPermissionsRequiredMessage();
            return;
        }

        new Thread(() -> {
            try {
                CacheManager cacheManager = CacheManager.getInstance(this);

                // Update storage info (basic - should work with permissions)
                StorageAnalyzer analyzer = new StorageAnalyzer(FileActivity.this);
                StorageAnalyzer.StorageResult storageResult = analyzer.getBasicStorageInfo();

                // Only cache if we got valid data
                if (storageResult.total > 0) {
                    cacheManager.cacheStorageInfo(storageResult.total, storageResult.used, storageResult.free);

                    runOnUiThread(() -> {
                        if (!isFinishing()) {
                            updateUIWithBasicStorageInfo(storageResult);
                        }
                    });
                }

                // Try to update recent files (might fail if no permissions)
                try {
                    List<RecentFileItem> recentFiles = FileUtils.getQuickRecentFiles(15);
                    if (recentFiles != null && !recentFiles.isEmpty()) {
                        cacheManager.cacheRecentFiles(recentFiles);

                        runOnUiThread(() -> {
                            if (!isFinishing()) {
                                recentFileList.clear();
                                recentFileList.addAll(recentFiles);
                                recentFileAdapter.notifyDataSetChanged();
                                Log.d(TAG, "Updated recent files: " + recentFiles.size());
                            }
                        });
                    }
                } catch (SecurityException e) {
                    Log.w(TAG, "Cannot access recent files: " + e.getMessage());
                } catch (Exception e) {
                    Log.e(TAG, "Error updating recent files", e);
                }

                // Try to update category counts
                try {
                    Map<String, Integer> categoryCounts = FileUtils.getCategoryFileCounts(FileActivity.this);
                    if (categoryCounts != null && !categoryCounts.isEmpty()) {
                        cacheManager.cacheCategoryCounts(categoryCounts);

                        runOnUiThread(() -> {
                            if (!isFinishing()) {
                                updateCategoryCountsFromCache(categoryCounts);
                                animateCategoryLabels();
                            }
                        });
                    }
                } catch (SecurityException e) {
                    Log.w(TAG, "Cannot access category counts: " + e.getMessage());
                } catch (Exception e) {
                    Log.e(TAG, "Error updating category counts", e);
                }

                // Try to update storage breakdown (might be heavy)
                try {
                    StorageAnalyzer.StorageResult fullResult = analyzer.analyze();
                    Map<String, Long> breakdown = new LinkedHashMap<>();
                    breakdown.put("Apps", fullResult.apps);
                    breakdown.put("Images", fullResult.images);
                    breakdown.put("Videos", fullResult.videos);
                    breakdown.put("Audio", fullResult.audio);
                    breakdown.put("Documents", fullResult.documents);
                    breakdown.put("APKs", fullResult.apks);
                    breakdown.put("Archives", fullResult.archives);
                    breakdown.put("Trash", fullResult.trash);
                    breakdown.put("Other Files", fullResult.otherFiles);
                    breakdown.put("System", fullResult.system);
                    breakdown.put("System Other", fullResult.systemOther);

                    cacheManager.cacheStorageBreakdown(breakdown);

                    runOnUiThread(() -> {
                        if (!isFinishing() && circularStorageView != null) {
                            circularStorageView.setStorageByCategory(breakdown);
                        }
                    });
                } catch (SecurityException e) {
                    Log.w(TAG, "Cannot access storage breakdown: " + e.getMessage());
                } catch (Exception e) {
                    Log.e(TAG, "Error updating storage breakdown", e);
                }

            } catch (SecurityException e) {
                Log.w(TAG, "Security exception - permissions issue: " + e.getMessage());
                runOnUiThread(() -> {
                    showPermissionsRequiredMessage();
                });
            } catch (Exception e) {
                Log.e(TAG, "Error updating data in background", e);
            }
        }).start();
    }

    private void updateCategoryCountsFromCache(Map<String, Integer> counts) {
        runOnUiThread(() -> {
            if (counts.containsKey("docs") && docsLabel != null) {
                int count = counts.get("docs");
                docsLabel.setText("Docs\n" + count);
            }

            if (counts.containsKey("images") && imagesLabel != null) {
                int count = counts.get("images");
                imagesLabel.setText("Images\n" + count);
            }

            if (counts.containsKey("videos") && videosLabel != null) {
                int count = counts.get("videos");
                videosLabel.setText("Videos\n" + count);
            }

            if (counts.containsKey("music") && musicLabel != null) {
                int count = counts.get("music");
                musicLabel.setText("Music\n" + count);
            }

            // Hide loading progress
            if (categoryLoadingProgress != null) {
                categoryLoadingProgress.setVisibility(View.GONE);
            }
        });
    }

    private void updateStorageCardDetails() {
        // FIRST: Try to show cached data immediately
        CacheManager cacheManager = CacheManager.getInstance(this);
        CacheManager.StorageCache cachedStorage = cacheManager.getStorageCache();

        if (cachedStorage != null && cachedStorage.total > 0) {
            // Show cached data instantly
            updateStorageCardWithData(cachedStorage.total, cachedStorage.free);

            // Still update in background but don't show loading
            updateStorageCardDetailsInBackground();
            return;
        }

        // SECOND: No cache available, show loading
        runOnUiThread(() -> {
            if (internalStorageProgress != null) {
                internalStorageProgress.setVisibility(View.VISIBLE);
            }
            TextView internalDetails = findViewById(R.id.internal_details);
            if (internalDetails != null) {
                internalDetails.setText("Calculating...");
            }
        });

        // Load data in background
        updateStorageCardDetailsInBackground();
    }

    private void updateStorageCardWithData(long totalSize, long freeSize) {
        runOnUiThread(() -> {
            // Hide progress bar
            if (internalStorageProgress != null) {
                internalStorageProgress.setVisibility(View.GONE);
            }

            // Update Internal Storage details
            TextView internalDetails = findViewById(R.id.internal_details);
            if (internalDetails != null) {
                // Format sizes
                String freeSizeFormatted = formatSize(freeSize);
                String totalSizeFormatted = formatSize(totalSize);

                // Calculate used percentage
                double usedPercentage = totalSize > 0 ?
                        ((double) (totalSize - freeSize) / totalSize) * 100 : 0;

                // Show free space
                internalDetails.setText(String.format("%s free", freeSizeFormatted));

                // Add fade-in animation
                internalDetails.setAlpha(0f);
                internalDetails.animate()
                        .alpha(1f)
                        .setDuration(500)
                        .start();
            }

            // Update Other Storage details
            TextView othersDetails = findViewById(R.id.others_details);
            if (othersDetails != null) {
                // Set concise description
                othersDetails.setText("Browse external and cloud storage.");

                // Enable marquee programmatically
                othersDetails.setSelected(true);

                // Start selection after a delay
                othersDetails.postDelayed(() -> {
                    othersDetails.setSelected(true);
                }, 500);

                // Add fade-in animation
                othersDetails.setAlpha(0f);
                othersDetails.animate()
                        .alpha(1f)
                        .setDuration(500)
                        .setStartDelay(200)
                        .start();
            }

            // Update internal name with storage percentage (optional)
            TextView internalName = findViewById(R.id.internal_name);
            if (internalName != null) {
                double usedPercentage = totalSize > 0 ?
                        ((double) (totalSize - freeSize) / totalSize) * 100 : 0;

                // Color code based on usage
                if (usedPercentage > 90) {
                    internalName.setTextColor(getResources().getColor(R.color.red));
                } else if (usedPercentage > 75) {
                    internalName.setTextColor(getResources().getColor(R.color.orange));
                } else {
                    internalName.setTextColor(getResources().getColor(R.color.black));
                }
            }
        });
    }

    private void updateStorageCardDetailsInBackground() {
        new Thread(() -> {
            try {
                StorageAnalyzer analyzer = new StorageAnalyzer(FileActivity.this);
                StorageAnalyzer.StorageResult storageInfo = analyzer.analyze();

                // Cache the result
                CacheManager cacheManager = CacheManager.getInstance(this);
                cacheManager.cacheStorageInfo(storageInfo.total, storageInfo.used, storageInfo.free);

                // Update UI with fresh data
                updateStorageCardWithData(storageInfo.total, storageInfo.free);

            } catch (Exception e) {
                Log.e(TAG, "Error updating storage details", e);
                runOnUiThread(() -> {
                    // Hide progress bar on error
                    if (internalStorageProgress != null) {
                        internalStorageProgress.setVisibility(View.GONE);
                    }

                    TextView internalDetails = findViewById(R.id.internal_details);
                    if (internalDetails != null) {
                        internalDetails.setText("Storage info unavailable");
                        internalDetails.setTextColor(getResources().getColor(R.color.text_secondary));
                    }

                    TextView othersDetails = findViewById(R.id.others_details);
                    if (othersDetails != null) {
                        othersDetails.setText("External & Cloud Storage");
                        othersDetails.setSelected(true);
                    }
                });
            }
        }).start();
    }

    private void loadAnimations() {
        touchScaleDown = AnimationUtils.loadAnimation(this, R.anim.touch_scale_down);
        touchScaleUp = AnimationUtils.loadAnimation(this, R.anim.touch_scale_up);
        buttonPress = AnimationUtils.loadAnimation(this, R.anim.button_press);
        buttonRelease = AnimationUtils.loadAnimation(this, R.anim.button_release);
        cardPress = AnimationUtils.loadAnimation(this, R.anim.card_press);
        cardRelease = AnimationUtils.loadAnimation(this, R.anim.card_release);
    }

    private void initViews() {
        try {
            btnHome = findViewById(R.id.btn_home);
            btnLocal = findViewById(R.id.btn_local);
            btnCloud = findViewById(R.id.btn_cloud);
            btnNetwork = findViewById(R.id.btn_network);
            btnSearch = findViewById(R.id.cloud_search);
            categoryLoadingProgress = findViewById(R.id.category_loading_progress);
            internalStorageProgress = findViewById(R.id.internal_details_progress);
            cleanupButton = findViewById(R.id.cleanup_button);
            circularStorageView = findViewById(R.id.circular_storage_view);
            cardInternal = findViewById(R.id.card_internal);
            cardOther = findViewById(R.id.card_other);

            // Get storage text views
            LinearLayout freeStorageContainer = findViewById(R.id.free_storage_container);
            freeStorageText = (TextView) freeStorageContainer.getChildAt(0);

            LinearLayout usedStorageContainer = findViewById(R.id.used_storage_container);
            usedStorageText = (TextView) usedStorageContainer.getChildAt(0);

            categoryDocs = findViewById(R.id.category_docs);
            categoryImages = findViewById(R.id.category_images);
            categoryVideos = findViewById(R.id.category_videos);
            categoryMusic = findViewById(R.id.category_music);

            // Get category labels
            docsLabel = findViewById(R.id.docs_label);
            imagesLabel = findViewById(R.id.images_label);
            videosLabel = findViewById(R.id.videos_label);
            musicLabel = findViewById(R.id.music_label);

            // Recent files views
            recentRecyclerView = findViewById(R.id.recent_recycler_view);
            swipeRefreshLayout = findViewById(R.id.swipe_refresh_layout);
            recentTitle = findViewById(R.id.recent);

            // Setup touch animations for views
            setupTouchAnimations();

            recentRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override
                public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                    super.onScrollStateChanged(recyclerView, newState);
                    if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                        recyclerView.setVerticalScrollBarEnabled(true);
                    }
                }

                @Override
                public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                    super.onScrolled(recyclerView, dx, dy);
                    recyclerView.removeCallbacks(hideScrollbarRunnable);
                    recyclerView.postDelayed(hideScrollbarRunnable, 1500);
                }
            });

        } catch (Exception e) {
            Log.e(TAG, "Error initializing views", e);
            Toast.makeText(this, "Error initializing views", Toast.LENGTH_SHORT).show();
        }
    }

    private void setupTouchAnimations() {
        setupButtonTouchAnimation(btnHome);
        setupButtonTouchAnimation(btnLocal);
        setupButtonTouchAnimation(btnCloud);
        setupButtonTouchAnimation(btnNetwork);
        setupButtonTouchAnimation(btnSearch);

        setupCategoryTouchAnimation(categoryDocs);
        setupCategoryTouchAnimation(categoryImages);
        setupCategoryTouchAnimation(categoryVideos);
        setupCategoryTouchAnimation(categoryMusic);

        setupCleanupButtonAnimation();
    }

    private void setupButtonTouchAnimation(View view) {
        if (view == null) return;

        view.setOnTouchListener(new View.OnTouchListener() {
            private boolean isTouchStarted = false;
            private float startX, startY;
            private final float TOUCH_SLOP = 20;

            private boolean isTouchWithinBounds(View view, MotionEvent event) {
                float x = event.getRawX();
                float y = event.getRawY();

                int[] location = new int[2];
                view.getLocationOnScreen(location);

                int viewX = location[0];
                int viewY = location[1];
                int viewWidth = view.getWidth();
                int viewHeight = view.getHeight();

                int buffer = 10;
                return (x >= viewX - buffer && x <= (viewX + viewWidth + buffer) &&
                        y >= viewY - buffer && y <= (viewY + viewHeight + buffer));
            }

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        isTouchStarted = true;
                        startX = event.getRawX();
                        startY = event.getRawY();
                        v.startAnimation(buttonPress);
                        v.setElevation(v.getElevation() - 2);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (isTouchStarted) {
                            float currentX = event.getRawX();
                            float currentY = event.getRawY();
                            float distanceX = Math.abs(currentX - startX);
                            float distanceY = Math.abs(currentY - startY);

                            if (distanceX > TOUCH_SLOP || distanceY > TOUCH_SLOP) {
                                isTouchStarted = false;
                                v.startAnimation(buttonRelease);
                                v.setElevation(v.getElevation() + 2);
                            }
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        v.startAnimation(buttonRelease);
                        v.setElevation(v.getElevation() + 2);

                        if (isTouchStarted && isTouchWithinBounds(v, event)) {
                            v.performClick();
                        }
                        isTouchStarted = false;
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        v.startAnimation(buttonRelease);
                        v.setElevation(v.getElevation() + 2);
                        isTouchStarted = false;
                        return true;
                }
                return false;
            }
        });
    }

    private void setupCategoryTouchAnimation(View view) {
        if (view == null) return;

        view.setOnTouchListener(new View.OnTouchListener() {
            private boolean isTouchStarted = false;
            private float startX, startY;
            private final float TOUCH_SLOP = 20;

            private boolean isTouchWithinBounds(View view, MotionEvent event) {
                float x = event.getRawX();
                float y = event.getRawY();

                int[] location = new int[2];
                view.getLocationOnScreen(location);

                int viewX = location[0];
                int viewY = location[1];
                int viewWidth = view.getWidth();
                int viewHeight = view.getHeight();

                int buffer = 15;
                return (x >= viewX - buffer && x <= (viewX + viewWidth + buffer) &&
                        y >= viewY - buffer && y <= (viewY + viewHeight + buffer));
            }

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        isTouchStarted = true;
                        startX = event.getRawX();
                        startY = event.getRawY();
                        v.startAnimation(touchScaleDown);
                        v.setElevation(8f);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (isTouchStarted) {
                            float currentX = event.getRawX();
                            float currentY = event.getRawY();
                            float distanceX = Math.abs(currentX - startX);
                            float distanceY = Math.abs(currentY - startY);

                            if (distanceX > TOUCH_SLOP || distanceY > TOUCH_SLOP) {
                                isTouchStarted = false;
                                v.startAnimation(touchScaleUp);
                                v.setElevation(4f);
                            }
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        v.startAnimation(touchScaleUp);
                        v.setElevation(4f);

                        if (isTouchStarted && isTouchWithinBounds(v, event)) {
                            v.performClick();
                        }
                        isTouchStarted = false;
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        v.startAnimation(touchScaleUp);
                        v.setElevation(4f);
                        isTouchStarted = false;
                        return true;
                }
                return false;
            }
        });
    }

    private void setupCleanupButtonAnimation() {
        if (cleanupButton == null) return;

        cleanupButton.setOnTouchListener(new View.OnTouchListener() {
            private boolean isTouchStarted = false;
            private float startX, startY;
            private final float TOUCH_SLOP = 25;

            private boolean isTouchWithinBounds(View view, MotionEvent event) {
                float x = event.getRawX();
                float y = event.getRawY();

                int[] location = new int[2];
                view.getLocationOnScreen(location);

                int viewX = location[0];
                int viewY = location[1];
                int viewWidth = view.getWidth();
                int viewHeight = view.getHeight();

                return (x >= viewX && x <= (viewX + viewWidth) &&
                        y >= viewY && y <= (viewY + viewHeight));
            }

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        isTouchStarted = true;
                        startX = event.getRawX();
                        startY = event.getRawY();
                        v.startAnimation(touchScaleDown);
                        v.setAlpha(0.9f);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (isTouchStarted) {
                            float currentX = event.getRawX();
                            float currentY = event.getRawY();
                            float distanceX = Math.abs(currentX - startX);
                            float distanceY = Math.abs(currentY - startY);

                            if (distanceX > TOUCH_SLOP || distanceY > TOUCH_SLOP) {
                                isTouchStarted = false;
                                v.startAnimation(touchScaleUp);
                                v.setAlpha(1f);
                            }
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        v.startAnimation(touchScaleUp);
                        v.setAlpha(1f);

                        if (isTouchStarted && isTouchWithinBounds(v, event)) {
                            v.performClick();
                        }
                        isTouchStarted = false;
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        v.startAnimation(touchScaleUp);
                        v.setAlpha(1f);
                        isTouchStarted = false;
                        return true;
                }
                return false;
            }
        });
    }

    private void setupCardAnimations() {
        setupCardTouchAnimation(cardInternal);
        setupCardTouchAnimation(cardOther);
    }

    private void setupCardTouchAnimation(CardView card) {
        if (card == null) return;

        card.setOnTouchListener(new View.OnTouchListener() {
            private boolean isTouchStarted = false;
            private float startX, startY;
            private final float TOUCH_SLOP = 15;

            private boolean isTouchWithinBounds(View view, MotionEvent event) {
                float x = event.getRawX();
                float y = event.getRawY();

                int[] location = new int[2];
                view.getLocationOnScreen(location);

                int viewX = location[0];
                int viewY = location[1];
                int viewWidth = view.getWidth();
                int viewHeight = view.getHeight();

                return (x >= viewX && x <= (viewX + viewWidth) &&
                        y >= viewY && y <= (viewY + viewHeight));
            }

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        isTouchStarted = true;
                        startX = event.getRawX();
                        startY = event.getRawY();
                        card.startAnimation(cardPress);
                        v.setAlpha(0.95f);
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        if (isTouchStarted) {
                            float currentX = event.getRawX();
                            float currentY = event.getRawY();
                            float distanceX = Math.abs(currentX - startX);
                            float distanceY = Math.abs(currentY - startY);

                            if (distanceX > TOUCH_SLOP || distanceY > TOUCH_SLOP) {
                                isTouchStarted = false;
                                card.startAnimation(cardRelease);
                                v.setAlpha(1f);
                            }
                        }
                        return true;

                    case MotionEvent.ACTION_UP:
                        card.startAnimation(cardRelease);
                        v.setAlpha(1f);

                        if (isTouchStarted && isTouchWithinBounds(v, event)) {
                            v.performClick();
                        }
                        isTouchStarted = false;
                        return true;

                    case MotionEvent.ACTION_CANCEL:
                        card.startAnimation(cardRelease);
                        v.setAlpha(1f);
                        isTouchStarted = false;
                        return true;
                }
                return false;
            }
        });

        // Add click listeners for cards
        cardInternal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Open Internal Storage
                Intent intent = new Intent(FileActivity.this, LocalActivity.class);
                intent.putExtra("storage_type", "internal");
                intent.putExtra("storage_path", Environment.getExternalStorageDirectory().getAbsolutePath());
                startActivity(intent);
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
            }
        });

        cardOther.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Open Others Activity
                startActivity(new Intent(FileActivity.this, OthersActivity.class));
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
            }
        });
    }

    private void animateStorageView() {
        if (circularStorageView != null) {
            ObjectAnimator pulseX = ObjectAnimator.ofFloat(circularStorageView, "scaleX", 1f, 1.02f, 1f);
            pulseX.setDuration(2000);
            pulseX.setRepeatCount(ObjectAnimator.INFINITE);
            pulseX.setRepeatMode(ObjectAnimator.REVERSE);

            ObjectAnimator pulseY = ObjectAnimator.ofFloat(circularStorageView, "scaleY", 1f, 1.02f, 1f);
            pulseY.setDuration(2000);
            pulseY.setRepeatCount(ObjectAnimator.INFINITE);
            pulseY.setRepeatMode(ObjectAnimator.REVERSE);

            pulseX.start();
            pulseY.start();

            circularStorageView.setOnClickListener(v -> {
                ValueAnimator clickAnim = ValueAnimator.ofFloat(1f, 0.95f, 1f);
                clickAnim.setDuration(300);
                clickAnim.addUpdateListener(animation -> {
                    float value = (float) animation.getAnimatedValue();
                    v.setScaleX(value);
                    v.setScaleY(value);
                });
                clickAnim.start();

                if (isCleanupButtonVisible) {
                    cleanupAutoHideHandler.removeCallbacks(autoHideRunnable);
                    cleanupButton.startAnimation(AnimationUtils.loadAnimation(FileActivity.this, android.R.anim.fade_out));
                    new Handler().postDelayed(() -> cleanupButton.setVisibility(View.GONE), 150);
                } else {
                    cleanupButton.setVisibility(View.VISIBLE);
                    cleanupButton.startAnimation(AnimationUtils.loadAnimation(FileActivity.this, android.R.anim.fade_in));

                    if (autoHideRunnable == null) {
                        autoHideRunnable = () -> {
                            if (cleanupButton.getVisibility() == View.VISIBLE) {
                                cleanupButton.startAnimation(AnimationUtils.loadAnimation(
                                        FileActivity.this, android.R.anim.fade_out
                                ));
                                new Handler().postDelayed(() -> cleanupButton.setVisibility(View.GONE), 150);
                                isCleanupButtonVisible = false;
                            }
                        };
                    }

                    cleanupAutoHideHandler.removeCallbacks(autoHideRunnable);
                    cleanupAutoHideHandler.postDelayed(autoHideRunnable, 5000);
                }

                isCleanupButtonVisible = !isCleanupButtonVisible;
            });
        }
    }

    private final Runnable hideScrollbarRunnable = new Runnable() {
        @Override
        public void run() {
            if (recentRecyclerView != null) {
                recentRecyclerView.setVerticalScrollBarEnabled(false);
            }
        }
    };

    private void setupRecentFiles() {
        recentRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        recentRecyclerView.setHasFixedSize(false);
        recentRecyclerView.addItemDecoration(new BottomSpaceDecoration(200));

        recentFileAdapter = new RecentFileAdapter(recentFileList);
        recentFileAdapter.setOnRecentFileClickListener(this);
        recentRecyclerView.setAdapter(recentFileAdapter);

        recentRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);

                if (recentFileAdapter != null) {
                    boolean isScrolling = newState != RecyclerView.SCROLL_STATE_IDLE;
                    recentFileAdapter.setScrolling(isScrolling);

                    if (isScrolling) {
                        RecyclerViewAnimator.clearAllAnimations(recyclerView);
                    }
                }
            }
        });

        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setOnRefreshListener(this);
            swipeRefreshLayout.setColorSchemeResources(
                    R.color.purple_500,
                    R.color.teal_200,
                    R.color.purple_700
            );

            swipeRefreshLayout.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
                @Override
                public void onRefresh() {
                    if (recentTitle != null) {
                        recentTitle.startAnimation(AnimationUtils.loadAnimation(
                                FileActivity.this, R.anim.touch_scale_up));
                    }
                    loadRecentFiles();
                }
            });
        }
    }

    private void showCachedDataImmediately() {
        FilesApplication app = (FilesApplication) getApplication();

        if (app.isCacheValid()) {
            StorageAnalyzer.StorageResult cached = app.getStorageCache();
            if (cached != null) {
                updateUIWithBasicStorageInfo(cached);
            }
        }

        if (!recentFileList.isEmpty()) {
            recentFileAdapter.notifyDataSetChanged();
        }

        animateInitialLoad();
    }

    private void animateInitialLoad() {
        if (cardInternal != null && cardOther != null) {
            cardInternal.setTranslationX(-100);
            cardOther.setTranslationX(100);
            cardInternal.animate().translationX(0).setDuration(500).start();
            cardOther.animate().translationX(0).setDuration(500).start();
        }

        if (categoryDocs != null) {
            categoryDocs.setAlpha(0);
            categoryDocs.animate().alpha(1).setDuration(300).setStartDelay(100).start();
        }
        if (categoryImages != null) {
            categoryImages.setAlpha(0);
            categoryImages.animate().alpha(1).setDuration(300).setStartDelay(200).start();
        }
        if (categoryVideos != null) {
            categoryVideos.setAlpha(0);
            categoryVideos.animate().alpha(1).setDuration(300).setStartDelay(300).start();
        }
        if (categoryMusic != null) {
            categoryMusic.setAlpha(0);
            categoryMusic.animate().alpha(1).setDuration(300).setStartDelay(400).start();
        }

        if (recentTitle != null) {
            recentTitle.setAlpha(0);
            recentTitle.animate().alpha(1).setDuration(300).setStartDelay(500).start();
        }
    }

    private void updateUIWithBasicStorageInfo(StorageAnalyzer.StorageResult info) {
        if (info == null) return;

        animateTextChange(freeStorageText, formatSize(info.free));
        animateTextChange(usedStorageText, formatSize(info.used));

        if (circularStorageView != null) {
            circularStorageView.setStorageData(info.total, info.used);
            circularStorageView.animate().scaleX(1.05f).scaleY(1.05f)
                    .setDuration(200)
                    .withEndAction(new Runnable() {
                        @Override
                        public void run() {
                            circularStorageView.animate().scaleX(1f).scaleY(1f)
                                    .setDuration(200).start();
                        }
                    }).start();
        }
    }

    private void animateTextChange(final TextView textView, final String newText) {
        textView.animate().alpha(0).setDuration(150).withEndAction(new Runnable() {
            @Override
            public void run() {
                textView.setText(newText);
                textView.animate().alpha(1).setDuration(150).start();
            }
        }).start();
    }

    private void scheduleBackgroundUpdates() {
        delayedHandler.removeCallbacksAndMessages(null);

        delayedHandler.postDelayed(() -> {
            if (isHomeVisible && !isFinishing() && !isDestroyed()) {
                // Check permissions before updating
                boolean permissionsGranted = getSharedPreferences("app_prefs", MODE_PRIVATE)
                        .getBoolean("permissions_granted", false);

                if (permissionsGranted) {
                    updateStorageInfoDeferred();
                    loadRecentFilesDeferred();
                }
            }
        }, 800);
    }

    private void updateStorageInfoDeferred() {
        if (isStorageAnalysisRunning) return;

        isStorageAnalysisRunning = true;

        FilesApplication app = (FilesApplication) getApplication();
        if (app.isCacheValid() && (System.currentTimeMillis() - lastStorageCacheTime) < CACHE_VALIDITY_FOR_HOME) {
            StorageAnalyzer.StorageResult cached = app.getStorageCache();
            if (cached != null) {
                updateUIWithBasicStorageInfo(cached);

                if (System.currentTimeMillis() - lastDeepAnalysisTime > DEEP_ANALYSIS_INTERVAL) {
                    analyzeStorageUsage(cached);
                    lastDeepAnalysisTime = System.currentTimeMillis();
                }

                isStorageAnalysisRunning = false;
                return;
            }
        }

        new Thread(() -> {
            try {
                StorageAnalyzer analyzer = new StorageAnalyzer(FileActivity.this);
                StorageAnalyzer.StorageResult info = analyzer.analyze();

                app.setStorageCache(info);
                lastStorageCacheTime = System.currentTimeMillis();

                runOnUiThread(() -> {
                    if (isHomeVisible && !isFinishing()) {
                        animateTextChange(freeStorageText, formatSize(info.free));
                        animateTextChange(usedStorageText, formatSize(info.used));

                        if (circularStorageView != null) {
                            circularStorageView.setStorageData(info.total, info.used);
                            circularStorageView.animate().scaleX(1.1f).scaleY(1.1f)
                                    .setDuration(200)
                                    .withEndAction(new Runnable() {
                                        @Override
                                        public void run() {
                                            circularStorageView.animate()
                                                    .scaleX(1f).scaleY(1f).setDuration(200).start();
                                        }
                                    })
                                    .start();
                        }

                        if (System.currentTimeMillis() - lastDeepAnalysisTime > DEEP_ANALYSIS_INTERVAL) {
                            analyzeStorageUsage(info);
                            lastDeepAnalysisTime = System.currentTimeMillis();
                        }
                    }
                });

            } catch (Exception e) {
                Log.e(TAG, "Error updating storage info", e);
            } finally {
                isStorageAnalysisRunning = false;
            }
        }).start();
    }

    private void loadRecentFilesDeferred() {
        if (isRecentFilesLoading) return;

        isRecentFilesLoading = true;
        useSimpleRecentMode = true;

        new Thread(() -> {
            try {
                List<RecentFileItem> recentFiles = FileUtils.getQuickRecentFiles(15);

                // Filter backup files
                List<RecentFileItem> filteredFiles = new ArrayList<>();
                for (RecentFileItem file : recentFiles) {
                    if (!isBackupFile(file.getFile())) {
                        filteredFiles.add(file);
                    }
                }

                runOnUiThread(() -> {
                    if (isHomeVisible && !isFinishing()) {
                        recentFileList.clear();
                        recentFileList.addAll(filteredFiles);
                        recentFileAdapter.notifyDataSetChanged();
                        lastRecentFilesCacheTime = System.currentTimeMillis();

                        if (recentTitle != null && filteredFiles.size() > 0) {
                            recentTitle.animate().scaleX(1.05f).scaleY(1.05f)
                                    .setDuration(200)
                                    .withEndAction(() -> recentTitle.animate()
                                            .scaleX(1f).scaleY(1f)
                                            .setDuration(200).start())
                                    .start();
                        }

                        if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                            swipeRefreshLayout.setRefreshing(false);
                        }
                    }
                    isRecentFilesLoading = false;
                });

            } catch (Exception e) {
                Log.e(TAG, "Error loading recent files", e);
                runOnUiThread(() -> {
                    isRecentFilesLoading = false;
                    if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                        swipeRefreshLayout.setRefreshing(false);
                    }
                    useSimpleRecentMode = true;
                });
            }
        }).start();
    }

    private void loadRecentFiles() {
        if (isRecentFilesLoading) return;

        isRecentFilesLoading = true;
        useSimpleRecentMode = true;

        Log.d(TAG, "Starting to load recent files...");

        new Thread(() -> {
            try {
                // Get recent files
                List<RecentFileItem> recentFiles = FileUtils.getQuickRecentFiles(15);

                Log.d(TAG, "Found " + recentFiles.size() + " recent files");

                // Log first few files for debugging
                for (int i = 0; i < Math.min(5, recentFiles.size()); i++) {
                    RecentFileItem item = recentFiles.get(i);
                    Log.d(TAG, "File " + (i+1) + ": " +
                            item.getFileName() + " | " + item.getFormattedTime() +
                            " | " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                            .format(new Date(item.getLastModified())));
                }

                // Filter out backup files (WhatsApp .crypt files, etc.)
                List<RecentFileItem> filteredFiles = new ArrayList<>();
                for (RecentFileItem file : recentFiles) {
                    if (!isBackupFile(file.getFile())) {
                        filteredFiles.add(file);
                    }
                }

                Log.d(TAG, "After filtering: " + filteredFiles.size() + " files");

                runOnUiThread(() -> {
                    if (!isFinishing()) {
                        recentFileList.clear();
                        recentFileList.addAll(filteredFiles);
                        recentFileAdapter.notifyDataSetChanged();
                        lastRecentFilesCacheTime = System.currentTimeMillis();

                        if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                            swipeRefreshLayout.setRefreshing(false);
                        }

                        if (filteredFiles.isEmpty()) {
                            Toast.makeText(FileActivity.this, "No recent files found", Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(FileActivity.this,
                                    "Found " + filteredFiles.size() + " recent files",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                    isRecentFilesLoading = false;
                });

            } catch (Exception e) {
                Log.e(TAG, "Error loading recent files", e);
                runOnUiThread(() -> {
                    isRecentFilesLoading = false;
                    if (swipeRefreshLayout != null && swipeRefreshLayout.isRefreshing()) {
                        swipeRefreshLayout.setRefreshing(false);
                    }
                    useSimpleRecentMode = true;
                    Toast.makeText(FileActivity.this, "Error loading recent files", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    private void debugRecentFiles() {
        new Thread(() -> {
            try {
                List<RecentFileItem> recentFiles = FileUtils.getQuickRecentFiles(20);
                Log.d(TAG, "DEBUG - Total found: " + recentFiles.size());
                for (int i = 0; i < recentFiles.size(); i++) {
                    RecentFileItem item = recentFiles.get(i);
                    Log.d(TAG, "DEBUG " + i + ": " + item.getFileName() +
                            " | Path: " + item.getFilePath() +
                            " | Modified: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
                            .format(new Date(item.getLastModified())) +
                            " | Size: " + item.getFormattedSize());
                }

                runOnUiThread(() -> {
                    Toast.makeText(FileActivity.this,
                            "Debug: Found " + recentFiles.size() + " files (check Logcat)",
                            Toast.LENGTH_LONG).show();
                });
            } catch (Exception e) {
                Log.e(TAG, "Debug error", e);
            }
        }).start();
    }

    @Override
    public void onRefresh() {
        Log.d(TAG, "Refreshing recent files...");

        // Clear all caches before refreshing
        CacheManager cacheManager = CacheManager.getInstance(this);
        cacheManager.clearCache(CacheManager.KEY_RECENT_FILES);
        cacheManager.clearCache(CacheManager.KEY_LAST_RECENT_UPDATE);

        // Also clear FileUtils cache
        FileUtils.clearRecentCache();

        // Reset timestamps
        lastRecentFilesCacheTime = 0;
        recentFileLoadAttempts.set(0);

        // Clear the current list
        runOnUiThread(() -> {
            recentFileList.clear();
            recentFileAdapter.notifyDataSetChanged();
        });

        // Force fresh load
        loadRecentFiles();

        Toast.makeText(this, "Reloading recent files...", Toast.LENGTH_SHORT).show();
    }

    private boolean isBackupFile(File file) {
        if (file == null || !file.exists()) return false;

        String fileName = file.getName().toLowerCase();
        String filePath = file.getAbsolutePath().toLowerCase();

        // Skip WhatsApp backup files
        if (fileName.contains("wa.db.crypt") ||
                fileName.contains("msgstore.db.crypt") ||
                fileName.contains("crypt12") ||
                fileName.contains("crypt13") ||
                fileName.contains("crypt14") ||
                fileName.contains("crypt15")) {
            return true;
        }

        // Skip other backup files
        if (fileName.contains("backup") ||
                fileName.endsWith(".bak") ||
                fileName.endsWith(".backup")) {
            return true;
        }

        // Skip if in backup directories
        if (filePath.contains("/whatsapp/databases/") ||
                filePath.contains("/backup/") ||
                filePath.contains("/backups/")) {
            return true;
        }

        return false;
    }

    private void updateCategoryCounts() {
        // Show loading progress
        if (categoryLoadingProgress != null) {
            categoryLoadingProgress.setVisibility(View.VISIBLE);
        }

        // Show placeholders immediately
        showPlaceholderCategoryCounts();

        new Thread(() -> {
            try {
                Map<String, Integer> categoryCounts = FileUtils.getCategoryFileCounts(FileActivity.this);

                runOnUiThread(() -> {
                    if (categoryCounts != null && !categoryCounts.isEmpty()) {
                        // Update cache
                        CacheManager cacheManager = CacheManager.getInstance(FileActivity.this);
                        cacheManager.cacheCategoryCounts(categoryCounts);

                        // Update UI with actual counts
                        updateCategoryCountsFromCache(categoryCounts);
                    } else {
                        // If failed to get counts, show zeros
                        Map<String, Integer> defaultCounts = new HashMap<>();
                        defaultCounts.put("docs", 0);
                        defaultCounts.put("images", 0);
                        defaultCounts.put("videos", 0);
                        defaultCounts.put("music", 0);
                        updateCategoryCountsFromCache(defaultCounts);
                    }

                    // Hide loading progress
                    if (categoryLoadingProgress != null) {
                        categoryLoadingProgress.setVisibility(View.GONE);
                    }

                    // Animate category labels after loading
                    animateCategoryLabels();
                });
            } catch (Exception e) {
                Log.e(TAG, "Error updating category counts", e);
                runOnUiThread(() -> {
                    if (categoryLoadingProgress != null) {
                        categoryLoadingProgress.setVisibility(View.GONE);
                    }
                    // Show error or default values
                    Map<String, Integer> defaultCounts = new HashMap<>();
                    defaultCounts.put("docs", 0);
                    defaultCounts.put("images", 0);
                    defaultCounts.put("videos", 0);
                    defaultCounts.put("music", 0);
                    updateCategoryCountsFromCache(defaultCounts);
                });
            }
        }).start();
    }

    private void animateCategoryLabels() {
        if (docsLabel != null) {
            docsLabel.animate().scaleX(1.1f).scaleY(1.1f)
                    .setDuration(200)
                    .withEndAction(() -> docsLabel.animate()
                            .scaleX(1f).scaleY(1f)
                            .setDuration(200).start())
                    .start();
        }
        if (imagesLabel != null) {
            imagesLabel.animate().scaleX(1.1f).scaleY(1.1f)
                    .setDuration(200).setStartDelay(50)
                    .withEndAction(() -> imagesLabel.animate()
                            .scaleX(1f).scaleY(1f)
                            .setDuration(200).start())
                    .start();
        }
        if (videosLabel != null) {
            videosLabel.animate().scaleX(1.1f).scaleY(1.1f)
                    .setDuration(200).setStartDelay(100)
                    .withEndAction(() -> videosLabel.animate()
                            .scaleX(1f).scaleY(1f)
                            .setDuration(200).start())
                    .start();
        }
        if (musicLabel != null) {
            musicLabel.animate().scaleX(1.1f).scaleY(1.1f)
                    .setDuration(200).setStartDelay(150)
                    .withEndAction(() -> musicLabel.animate()
                            .scaleX(1f).scaleY(1f)
                            .setDuration(200).start())
                    .start();
        }
    }

    @Override
    public void onRecentFileClick(RecentFileItem fileItem) {
        FileUtils.openFile(this, fileItem.getFile());
    }

    @Override
    public void onRecentFileLongClick(RecentFileItem fileItem) {
        FileUtils.showFileOptionsDialog(this,
                new com.rakesh.files.models.FileItem(fileItem.getFile()),
                new FileUtils.OnFileOperationListener() {
                    @Override
                    public void onOperationCompleted() {
                        loadRecentFilesDeferred();
                    }
                });
    }

    private void setupBottomNavigation() {
        btnHome.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
            }
        });

        btnLocal.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Removed - Internal storage is now accessed through Internal card
            }
        });

        btnCloud.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(FileActivity.this, OthersActivity.class));
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
            }
        });

        btnNetwork.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(FileActivity.this, NetworkActivity.class));
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
            }
        });
    }

    private void setupCategoryClicks() {
        categoryDocs.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openCategory("docs");
            }
        });

        categoryImages.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openCategory("images");
            }
        });

        categoryVideos.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openCategory("videos");
            }
        });

        categoryMusic.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openCategory("music");
            }
        });
    }

    private void setupCleanupButton() {
        cleanupButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                cleanupButton.startAnimation(AnimationUtils.loadAnimation(FileActivity.this, R.anim.button_press));
                new Handler().postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        Intent intent = new Intent(FileActivity.this, CleanupActivity.class);
                        startActivity(intent);
                        overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
                    }
                }, 150);
            }
        });
    }

    private void openCategory(final String category) {
        View categoryView = null;
        switch (category) {
            case "docs":
                categoryView = categoryDocs;
                break;
            case "images":
                categoryView = categoryImages;
                break;
            case "videos":
                categoryView = categoryVideos;
                break;
            case "music":
                categoryView = categoryMusic;
                break;
        }

        if (categoryView != null) {
            categoryView.startAnimation(AnimationUtils.loadAnimation(this, R.anim.touch_scale_up));
        }

        new Handler().postDelayed(new Runnable() {
            @Override
            public void run() {
                Intent intent = new Intent(FileActivity.this, LocalActivity.class);
                intent.putExtra("category", category);
                startActivity(intent);
                overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
            }
        }, 200);
    }

    private void analyzeStorageUsage(final StorageAnalyzer.StorageResult info) {
        if (isStorageAnalysisRunning) return;

        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    FilesApplication app = (FilesApplication) getApplication();
                    app.setStorageCache(info);

                    Map<String, Integer> fileCounts = new HashMap<>();
                    Map<String, Long> fileSizes = new HashMap<>();

                    fileCounts.put("Apps", info.appsCount);
                    fileCounts.put("Images", info.imagesCount);
                    fileCounts.put("Videos", info.videosCount);
                    fileCounts.put("Audio", info.audioCount);
                    fileCounts.put("Documents", info.documentsCount);
                    fileCounts.put("APKs", info.apksCount);
                    fileCounts.put("Archives", info.archivesCount);
                    fileCounts.put("Trash", info.trashCount);
                    fileCounts.put("Other Files", 0);
                    fileCounts.put("System", 0);
                    fileCounts.put("System Other", 0);

                    fileSizes.put("Apps", info.apps);
                    fileSizes.put("Images", info.images);
                    fileSizes.put("Videos", info.videos);
                    fileSizes.put("Audio", info.audio);
                    fileSizes.put("Documents", info.documents);
                    fileSizes.put("APKs", info.apks);
                    fileSizes.put("Archives", info.archives);
                    fileSizes.put("Trash", info.trash);
                    fileSizes.put("Other Files", info.otherFiles);
                    fileSizes.put("System", info.system);
                    fileSizes.put("System Other", info.systemOther);

                    app.setFileCountsCache(fileCounts, fileSizes);

                    Map<String, Long> breakdown = new LinkedHashMap<>();

                    breakdown.put("Apps", info.apps);
                    breakdown.put("Images", info.images);
                    breakdown.put("Videos", info.videos);
                    breakdown.put("Audio", info.audio);
                    breakdown.put("Documents", info.documents);
                    breakdown.put("APKs", info.apks);
                    breakdown.put("Archives", info.archives);
                    breakdown.put("Trash", info.trash);
                    breakdown.put("Other Files", info.otherFiles);

                    breakdown.put("System", info.system);
                    breakdown.put("System Other", info.systemOther);

                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            if (circularStorageView != null && isHomeVisible) {
                                circularStorageView.setStorageByCategory(breakdown);
                            }
                        }
                    });

                } catch (Exception e) {
                    Log.e(TAG, "Error analyzing storage usage", e);
                }
            }
        }).start();
    }

    public String formatSize(long size) {
        if (size <= 0) return "0 B";

        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));

        double formattedSize = size / Math.pow(1024, digitGroups);

        if (digitGroups == 0) {
            return String.format("%d %s", (long) formattedSize, units[digitGroups]);
        } else if (formattedSize < 10) {
            return String.format("%.1f %s", formattedSize, units[digitGroups]);
        } else {
            return String.format("%d %s", (long) formattedSize, units[digitGroups]);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        isHomeVisible = true;

        if (cleanupButton != null) {
            cleanupButton.setVisibility(View.GONE);
        }
        isCleanupButtonVisible = false;

        showCachedDataImmediately();
        scheduleBackgroundUpdates();
        updateCategoryCounts();

        // Update storage details on resume
        updateStorageCardDetails();

        if (circularStorageView != null) {
            ObjectAnimator pulseX = ObjectAnimator.ofFloat(circularStorageView, "scaleX", 1f, 1.02f, 1f);
            pulseX.setDuration(2000);
            pulseX.setRepeatCount(ObjectAnimator.INFINITE);
            pulseX.setRepeatMode(ObjectAnimator.REVERSE);
            pulseX.start();
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        isHomeVisible = false;
        delayedHandler.removeCallbacksAndMessages(null);

        if (circularStorageView != null) {
            circularStorageView.clearAnimation();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        useSimpleRecentMode = false;
        recentFileLoadAttempts.set(0);
        isHomeVisible = false;

        delayedHandler.removeCallbacksAndMessages(null);

        if (circularStorageView != null) {
            circularStorageView.clearAnimation();
        }
        if (recentRecyclerView != null) {
            recentRecyclerView.clearAnimation();
        }
    }
}