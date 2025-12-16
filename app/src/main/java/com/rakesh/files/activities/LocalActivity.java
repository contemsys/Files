package com.rakesh.files.activities;

import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.rakesh.files.R;
import com.rakesh.files.adapters.FileAdapter;
import com.rakesh.files.cache.CacheManager;
import com.rakesh.files.models.FileItem;
import com.rakesh.files.utils.BottomSpaceDecoration;
import com.rakesh.files.utils.FileUtils;
import com.rakesh.files.utils.RecyclerViewAnimator;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LocalActivity extends AppCompatActivity implements FileAdapter.FileClickListener {

    private ImageButton btnHome, btnLocal, btnCloud, btnNetwork, btnSearch;
    private FloatingActionButton fabAddFolder;
    private RecyclerView filesRecyclerView;
    private FileAdapter fileAdapter;
    private List<FileItem> fileList = new ArrayList<>();
    private TextView loadingText;
    private TextView emptyStateText;
    private TextView titleText;
    private ProgressBar loadingProgress;

    private File currentDirectory;
    private String currentCategory;
    private String storageType; // "internal", "external", or null
    private ExecutorService executorService;
    private Handler mainHandler;
    private Handler categoryHandler;
    private static final long CATEGORY_CACHE_DURATION = 5 * 60 * 1000; // 5 minutes
    private Map<String, List<FileItem>> categoryCache = new HashMap<>();
    private Map<String, Long> categoryCacheTime = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_local);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        executorService = Executors.newSingleThreadExecutor();
        mainHandler = new Handler(Looper.getMainLooper());

        initViews();
        categoryHandler = new Handler();
        setupBottomNavigation();
        setupClickListeners();

        // Get intent extras
        storageType = getIntent().getStringExtra("storage_type");
        String storagePath = getIntent().getStringExtra("storage_path");
        currentCategory = getIntent().getStringExtra("category");

        if (currentCategory != null) {
            loadCategoryFiles(currentCategory);
        } else if (storageType != null && storagePath != null) {
            // Load specific storage
            loadStorage(storageType, storagePath);
        } else {
            // Default to internal storage
            loadInternalStorage();
        }
    }

    private void initViews() {
        btnHome = findViewById(R.id.btn_home);
        btnLocal = findViewById(R.id.btn_local);
        btnCloud = findViewById(R.id.btn_cloud);
        btnNetwork = findViewById(R.id.btn_network);
        btnSearch = findViewById(R.id.cloud_search);
        fabAddFolder = findViewById(R.id.add_folder);
        loadingText = findViewById(R.id.loading_text);
        emptyStateText = findViewById(R.id.empty_state_text);
        titleText = findViewById(R.id.local_page_text);
        loadingProgress = findViewById(R.id.loading_progress);

        // Setup RecyclerView
        filesRecyclerView = findViewById(R.id.files_recycler_view);
        filesRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        filesRecyclerView.addItemDecoration(new BottomSpaceDecoration(200));
        fileAdapter = new FileAdapter(fileList, this);
        filesRecyclerView.setAdapter(fileAdapter);

        filesRecyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);

                if (fileAdapter != null) {
                    boolean isScrolling = newState != RecyclerView.SCROLL_STATE_IDLE;
                    fileAdapter.setScrolling(isScrolling);

                    if (isScrolling) {
                        RecyclerViewAnimator.clearAllAnimations(recyclerView);
                    }
                }

                // Show scrollbar when scrolling
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    recyclerView.setVerticalScrollBarEnabled(true);
                }
            }

            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                super.onScrolled(recyclerView, dx, dy);
                // Hide scrollbar after 1.5 seconds of no scrolling
                recyclerView.removeCallbacks(hideScrollbarRunnable);
                recyclerView.postDelayed(hideScrollbarRunnable, 1500);
            }
        });

        // Initially hide RecyclerView until data loads
        filesRecyclerView.setVisibility(View.GONE);
        emptyStateText.setVisibility(View.GONE);
    }

    private final Runnable hideScrollbarRunnable = new Runnable() {
        @Override
        public void run() {
            if (filesRecyclerView != null) {
                filesRecyclerView.setVerticalScrollBarEnabled(false);
            }
        }
    };

    private void setupBottomNavigation() {
        btnHome.setOnClickListener(v -> {
            startActivity(new Intent(this, FileActivity.class));
            finish();
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        });

        btnNetwork.setOnClickListener(v -> {
            startActivity(new Intent(this, NetworkActivity.class));
            finish();
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
        });
    }

    private void setupClickListeners() {
        btnSearch.setOnClickListener(v -> {
            showSearchDialog();
        });

        fabAddFolder.setOnClickListener(v -> createNewFolder());
    }

    private void loadInternalStorage() {
        storageType = "internal";
        File internalStorage = Environment.getExternalStorageDirectory();
        loadFiles(internalStorage);
        updateTitle("Internal Storage");
    }

    private void loadStorage(String type, String path) {
        storageType = type;
        File storageDir = new File(path);

        if (storageDir.exists() && storageDir.canRead()) {
            loadFiles(storageDir);
            String title = type.equals("internal") ? "Internal Storage" : "External Storage";
            updateTitle(title);
        } else {
            Toast.makeText(this, "Storage not accessible", Toast.LENGTH_SHORT).show();
            loadInternalStorage(); // Fallback to internal storage
        }
    }

    private void loadFiles(File directory) {
        currentDirectory = directory;

        // Show FAB when browsing normal directories (not in category view)
        if (fabAddFolder != null && currentCategory == null) {
            fabAddFolder.setVisibility(View.VISIBLE);
        } else {
            fabAddFolder.setVisibility(View.GONE);
        }

        showLoading("Loading files...");

        executorService.execute(() -> {
            List<FileItem> files = FileUtils.getFilesInDirectory(directory);

            mainHandler.post(() -> {
                fileList.clear();
                fileList.addAll(files);
                fileAdapter.notifyDataSetChanged();
                hideLoading();

                if (fileList.isEmpty()) {
                    showEmptyState("No files in this directory");
                } else {
                    hideEmptyState();
                    filesRecyclerView.setVisibility(View.VISIBLE);
                }
            });
        });
    }

    private void loadCategoryFiles(String category) {
        String categoryName = getCategoryDisplayName(category);
        updateTitle(categoryName);

        // Hide FAB when searching categories
        if (fabAddFolder != null) {
            fabAddFolder.setVisibility(View.GONE);
        }

        // FIRST: Try cache manager
        CacheManager cacheManager = CacheManager.getInstance(this);
        List<FileItem> cachedFiles = cacheManager.getCategoryFilesCache(category);

        if (cachedFiles != null && !cachedFiles.isEmpty()) {
            // Show cached data instantly
            displayCategoryFiles(cachedFiles, category, 0, true);

            // Update cache in background
            new Thread(() -> {
                List<FileItem> freshFiles = FileUtils.getFilesByCategory(LocalActivity.this, category);
                cacheManager.cacheCategoryFiles(category, freshFiles);

                // If data changed significantly, update UI
                if (freshFiles.size() != cachedFiles.size()) {
                    runOnUiThread(() -> {
                        displayCategoryFiles(freshFiles, category, 0, false);
                    });
                }
            }).start();
            return;
        }

        // SECOND: Try FileUtils cache
        if (FileUtils.isCategoryFilesCached(category)) {
            List<FileItem> cachedFiles2 = FileUtils.getFilesByCategory(LocalActivity.this, category);
            displayCategoryFiles(cachedFiles2, category, 0, true);
            return;
        }

        // THIRD: Load with loading message
        showLoading("Loading " + categoryName.toLowerCase() + " files...");

        executorService.execute(() -> {
            try {
                long startTime = System.currentTimeMillis();
                List<FileItem> files = FileUtils.getFilesByCategory(LocalActivity.this, category);
                long searchTime = System.currentTimeMillis() - startTime;

                // Cache the results
                cacheManager.cacheCategoryFiles(category, files);

                mainHandler.post(() -> {
                    displayCategoryFiles(files, category, searchTime, false);
                });

            } catch (Exception e) {
                e.printStackTrace();
                mainHandler.post(() -> {
                    hideLoading();
                    Toast.makeText(LocalActivity.this,
                            "Error loading " + categoryName.toLowerCase() + " files",
                            Toast.LENGTH_SHORT).show();
                    showEmptyState("Error loading files");
                });
            }
        });
    }

    private boolean isCategoryCached(String category) {
        if (!categoryCache.containsKey(category) || !categoryCacheTime.containsKey(category)) {
            return false;
        }

        long cacheTime = categoryCacheTime.get(category);
        long currentTime = System.currentTimeMillis();

        return (currentTime - cacheTime) < CATEGORY_CACHE_DURATION;
    }

    private void showCachedCategoryData(String category) {
        List<FileItem> cachedFiles = categoryCache.get(category);
        if (cachedFiles != null && !cachedFiles.isEmpty()) {
            fileList.clear();
            fileList.addAll(cachedFiles);
            fileAdapter.notifyDataSetChanged();

            hideLoading();
            hideEmptyState();
            filesRecyclerView.setVisibility(View.VISIBLE);

            // Add animation to items
            animateRecyclerViewItems();

            String categoryName = getCategoryDisplayName(category);
            Toast.makeText(this,
                    "Showing " + cachedFiles.size() + " cached " + categoryName.toLowerCase() + " files",
                    Toast.LENGTH_SHORT).show();
        } else {
            // If cache is empty, load fresh data
            loadCategoryFiles(category);
        }
    }

    private void cacheCategoryData(String category, List<FileItem> files) {
        categoryCache.put(category, new ArrayList<>(files));
        categoryCacheTime.put(category, System.currentTimeMillis());
    }

    private void displayCategoryFiles(List<FileItem> files, String category, long searchTime, boolean fromCache) {
        fileList.clear();
        fileList.addAll(files);
        fileAdapter.notifyDataSetChanged();
        hideLoading();

        if (fileList.isEmpty()) {
            showEmptyState("No " + getCategoryDisplayName(category).toLowerCase() + " files found");
            Toast.makeText(LocalActivity.this,
                    "No " + getCategoryDisplayName(category).toLowerCase() + " files found in storage",
                    Toast.LENGTH_SHORT).show();
        } else {
            hideEmptyState();
            filesRecyclerView.setVisibility(View.VISIBLE);

            // Show appropriate message
            String message;
            if (fromCache) {
                message = "Showing " + fileList.size() + " cached " +
                        getCategoryDisplayName(category).toLowerCase() + " files";
            } else {
                String timeMessage = searchTime > 1000 ?
                        String.format(" (%.1f seconds)", searchTime / 1000.0) : "";
                message = "Found " + fileList.size() + " " +
                        getCategoryDisplayName(category).toLowerCase() + " files" + timeMessage;
            }

            Toast.makeText(LocalActivity.this, message, Toast.LENGTH_LONG).show();

            // Apply animation only to new items (not cached ones)
            if (!fromCache) {
                animateRecyclerViewItems();
            } else {
                // Just show items without animation for cached data
                filesRecyclerView.setAlpha(0f);
                filesRecyclerView.animate()
                        .alpha(1f)
                        .setDuration(300)
                        .start();
            }
        }
    }

    private void animateRecyclerViewItems() {
        if (filesRecyclerView != null && filesRecyclerView.getAdapter() != null) {
            RecyclerViewAnimator.animateInitialLoad(filesRecyclerView);
        }
    }

    private String getCategoryDisplayName(String category) {
        switch (category) {
            case "docs": return "Documents";
            case "images": return "Images";
            case "videos": return "Videos";
            case "music": return "Music";
            default: return "Files";
        }
    }

    private void showLoading(String message) {
        if (loadingText != null) {
            loadingText.setText(message);
            loadingText.setVisibility(View.VISIBLE);
        }
        if (loadingProgress != null) {
            loadingProgress.setVisibility(View.VISIBLE);
        }
        if (filesRecyclerView != null) {
            filesRecyclerView.setVisibility(View.GONE);
        }
        if (emptyStateText != null) {
            emptyStateText.setVisibility(View.GONE);
        }
    }

    private void hideLoading() {
        if (loadingText != null) {
            loadingText.setVisibility(View.GONE);
        }
        if (loadingProgress != null) {
            loadingProgress.setVisibility(View.GONE);
        }
    }

    private void showEmptyState(String message) {
        if (emptyStateText != null) {
            emptyStateText.setText(message);
            emptyStateText.setVisibility(View.VISIBLE);
        }
        if (filesRecyclerView != null) {
            filesRecyclerView.setVisibility(View.GONE);
        }
    }

    private void hideEmptyState() {
        if (emptyStateText != null) {
            emptyStateText.setVisibility(View.GONE);
        }
    }

    private void updateTitle(String title) {
        if (titleText != null) {
            titleText.setText(title);
        }
    }

    private void showSearchDialog() {
        Toast.makeText(this, "Search functionality coming soon", Toast.LENGTH_SHORT).show();
    }

    private void createNewFolder() {
        if (currentDirectory == null) {
            currentDirectory = Environment.getExternalStorageDirectory();
        }

        FileUtils.createNewFolderDialog(this, currentDirectory, new FileUtils.OnFolderCreatedListener() {
            @Override
            public void onFolderCreated() {
                loadFiles(currentDirectory);
            }
        });
    }

    @Override
    public void onFileClick(FileItem fileItem) {
        if (fileItem.isDirectory()) {
            loadFiles(fileItem.getFile());
        } else {
            FileUtils.openFile(this, fileItem.getFile());
        }
    }

    @Override
    public void onFileLongClick(FileItem fileItem) {
        FileUtils.showFileOptionsDialog(this, fileItem, new FileUtils.OnFileOperationListener() {
            @Override
            public void onOperationCompleted() {
                if (currentCategory != null) {
                    loadCategoryFiles(currentCategory);
                } else {
                    loadFiles(currentDirectory);
                }
            }
        });
    }

    @Override
    public void onBackPressed() {
        if (currentCategory != null) {
            // Go back to home when in category view
            startActivity(new Intent(this, FileActivity.class));
            finish();
        } else if (currentDirectory != null &&
                !currentDirectory.equals(Environment.getExternalStorageDirectory()) &&
                !isRootStorageDirectory(currentDirectory)) {
            // Go to parent directory
            loadFiles(currentDirectory.getParentFile());
        } else {
            // Go back to home
            startActivity(new Intent(this, FileActivity.class));
            finish();
        }
    }

    private boolean isRootStorageDirectory(File directory) {
        if (directory == null) return false;

        String path = directory.getAbsolutePath();
        File internalStorage = Environment.getExternalStorageDirectory();

        // Check if it's internal storage root
        if (path.equals(internalStorage.getAbsolutePath())) {
            return true;
        }

        // Check if it's a common storage root
        String dirName = directory.getName().toLowerCase();
        return dirName.equals("storage") ||
                dirName.equals("mnt") ||
                dirName.equals("sdcard") ||
                dirName.equals("external_sd");
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (executorService != null) {
            executorService.shutdownNow();
        }
    }
}