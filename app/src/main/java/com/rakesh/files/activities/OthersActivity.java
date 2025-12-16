package com.rakesh.files.activities;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.cardview.widget.CardView;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.rakesh.files.R;
import com.rakesh.files.cache.CacheManager;
import com.rakesh.files.cloud.CloudManager;
import com.rakesh.files.cloud.CloudService;
import com.rakesh.files.utils.FileUtils;

import java.io.File;
import java.util.List;

public class OthersActivity extends AppCompatActivity {

    private ImageButton btnHome, btnLocal, btnCloud, btnNetwork, btnSearch;
    private CardView externalStorageCard, otgStorageCard;
    private CardView googleDriveCard, oneDriveCard, dropboxCard, megaCard;
    private TextView externalStorageStatus, otgStorageStatus;
    private TextView googleDriveStatus, oneDriveStatus, dropboxStatus, megaStatus;
    private TextView localStorageTitle;

    private CloudManager cloudManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_others);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        initViews();
        setupBottomNavigation();
        setupStorageCards();
        setupCloudCards();

        cloudManager = CloudManager.getInstance(this);

        // Initialize FileUtils with context
        try {
            FileUtils.initialize(this);
        } catch (Exception e) {
            Log.e("OthersActivity", "Error initializing FileUtils", e);
        }

        // Update all storage visibility
        updateAllStorageVisibility();
        updateCloudStatus();
    }

    private void initViews() {
        btnHome = findViewById(R.id.btn_home);
        btnLocal = findViewById(R.id.btn_local);
        btnCloud = findViewById(R.id.btn_cloud);
        btnNetwork = findViewById(R.id.btn_network);
        btnSearch = findViewById(R.id.cloud_search);

        externalStorageCard = findViewById(R.id.external_storage_card);
        otgStorageCard = findViewById(R.id.otg_storage_card);
        googleDriveCard = findViewById(R.id.google_drive_card);
        oneDriveCard = findViewById(R.id.onedrive_card);
        dropboxCard = findViewById(R.id.dropbox_card);
        megaCard = findViewById(R.id.mega_card);

        externalStorageStatus = findViewById(R.id.external_storage_status);
        otgStorageStatus = findViewById(R.id.otg_storage_status);
        googleDriveStatus = findViewById(R.id.google_drive_status);
        oneDriveStatus = findViewById(R.id.onedrive_status);
        dropboxStatus = findViewById(R.id.dropbox_status);
        megaStatus = findViewById(R.id.mega_status);

        localStorageTitle = findViewById(R.id.local_storage_title);
    }

    private void setupBottomNavigation() {
        btnHome.setOnClickListener(v -> {
            startActivity(new Intent(this, FileActivity.class));
            finish();
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        });

        btnLocal.setOnClickListener(v -> {
            startActivity(new Intent(this, LocalActivity.class));
            finish();
            overridePendingTransition(R.anim.slide_in_left, R.anim.slide_out_right);
        });

        btnCloud.setOnClickListener(v -> {
            // Already on cloud/others
        });

        btnNetwork.setOnClickListener(v -> {
            startActivity(new Intent(this, NetworkActivity.class));
            finish();
            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
        });
    }

    private void setupStorageCards() {
        // External Storage Card
        externalStorageCard.setOnClickListener(v -> {
            openExternalStorage();
        });

        // OTG Storage Card
        otgStorageCard.setOnClickListener(v -> {
            Toast.makeText(this, "OTG Storage - Connect USB device", Toast.LENGTH_SHORT).show();
        });
    }

    private void setupCloudCards() {
        googleDriveCard.setOnClickListener(v -> connectToService(CloudService.GOOGLE_DRIVE));
        oneDriveCard.setOnClickListener(v -> connectToService(CloudService.ONE_DRIVE));
        dropboxCard.setOnClickListener(v -> connectToService(CloudService.DROPBOX));
        megaCard.setOnClickListener(v -> connectToService(CloudService.MEGA));

        btnSearch.setOnClickListener(v -> {
            showCloudSearch();
        });
    }

    /**
     * Update all storage visibility (External Storage, OTG, and section title)
     * Runs on background thread to avoid UI blocking
     */
    private void updateAllStorageVisibility() {
        new Thread(() -> {
            try {
                // Check availability on background thread
                List<File> externalPaths = FileUtils.getExternalStoragePaths(OthersActivity.this);
                boolean externalAvailable = !externalPaths.isEmpty();
                File externalStorage = externalAvailable ? externalPaths.get(0) : null;

                boolean otgAvailable = FileUtils.isOTGAvailable();

                runOnUiThread(() -> {
                    // Update external storage card
                    if (externalAvailable && externalStorage != null) {
                        externalStorageCard.setVisibility(View.VISIBLE);
                        updateExternalStorageInfo(externalStorage);
                    } else {
                        externalStorageCard.setVisibility(View.GONE);
                    }

                    // Update OTG card
                    if (otgAvailable) {
                        otgStorageCard.setVisibility(View.VISIBLE);
                        updateOTGStatusUI();
                    } else {
                        otgStorageCard.setVisibility(View.GONE);
                    }

                    // Update section title
                    if (externalAvailable || otgAvailable) {
                        localStorageTitle.setVisibility(View.VISIBLE);
                    } else {
                        localStorageTitle.setVisibility(View.GONE);
                    }
                });

                // Cache external storage info if available
                if (externalAvailable && externalStorage != null) {
                    cacheExternalStorageInfo(externalStorage);
                }

            } catch (Exception e) {
                Log.e("OthersActivity", "Error updating storage visibility", e);
                runOnUiThread(() -> {
                    // Hide everything on error
                    externalStorageCard.setVisibility(View.GONE);
                    otgStorageCard.setVisibility(View.GONE);
                    localStorageTitle.setVisibility(View.GONE);
                });
            }
        }).start();
    }

    /**
     * Update external storage info on UI thread
     */
    private void updateExternalStorageInfo(File externalStorage) {
        try {
            if (externalStorage.exists() && externalStorage.canRead()) {
                StatFs stat = new StatFs(externalStorage.getPath());
                long blockSize = stat.getBlockSizeLong();
                long totalBlocks = stat.getBlockCountLong();
                long availableBlocks = stat.getAvailableBlocksLong();

                long totalSize = totalBlocks * blockSize;
                long freeSize = availableBlocks * blockSize;
                long usedSize = totalSize - freeSize;

                // Format and display
                String status = FileUtils.formatFileSize(usedSize) + " used / " +
                        FileUtils.formatFileSize(totalSize);
                externalStorageStatus.setText(status);

                TextView externalSizeText = findViewById(R.id.external_storage_size);
                externalSizeText.setText(FileUtils.formatFileSize(freeSize) + " free");

                TextView externalPathText = findViewById(R.id.external_storage_path);
                externalPathText.setText("Path: " + externalStorage.getAbsolutePath());

                externalStorageCard.setAlpha(1.0f);
                externalStorageCard.setEnabled(true);

            } else {
                showExternalStorageError();
            }
        } catch (Exception e) {
            Log.e("OthersActivity", "Error updating external storage info", e);
            showExternalStorageError();
        }
    }

    /**
     * Cache external storage information
     */
    private void cacheExternalStorageInfo(File externalStorage) {
        try {
            if (externalStorage.exists() && externalStorage.canRead()) {
                StatFs stat = new StatFs(externalStorage.getPath());
                long blockSize = stat.getBlockSizeLong();
                long totalBlocks = stat.getBlockCountLong();
                long availableBlocks = stat.getAvailableBlocksLong();

                long totalSize = totalBlocks * blockSize;
                long freeSize = availableBlocks * blockSize;

                CacheManager cacheManager = CacheManager.getInstance(this);
                cacheManager.cacheExternalStorageInfo(true, freeSize, totalSize);
            }
        } catch (Exception e) {
            Log.e("OthersActivity", "Error caching external storage info", e);
        }
    }

    /**
     * Show error state for external storage
     */
    private void showExternalStorageError() {
        externalStorageStatus.setText("Not Available");

        TextView externalSizeText = findViewById(R.id.external_storage_size);
        externalSizeText.setText("--");

        TextView externalPathText = findViewById(R.id.external_storage_path);
        externalPathText.setText("No external storage detected");

        externalStorageCard.setAlpha(0.5f);
        externalStorageCard.setEnabled(false);
    }

    /**
     * Update OTG status on UI thread
     */
    private void updateOTGStatusUI() {
        otgStorageStatus.setText("Connected");

        TextView otgSizeText = findViewById(R.id.otg_storage_size);
        otgSizeText.setText("Ready to use");

        TextView otgInfoText = findViewById(R.id.otg_storage_info);
        otgInfoText.setText("USB OTG device connected");

        otgStorageCard.setAlpha(1.0f);
        otgStorageCard.setEnabled(true);
    }

    /**
     * Open external storage when card is clicked
     */
    private void openExternalStorage() {
        new Thread(() -> {
            try {
                List<File> externalPaths = FileUtils.getExternalStoragePaths(OthersActivity.this);

                if (!externalPaths.isEmpty()) {
                    File externalDir = externalPaths.get(0);

                    if (externalDir != null && externalDir.exists() && externalDir.canRead()) {
                        runOnUiThread(() -> {
                            Intent intent = new Intent(OthersActivity.this, LocalActivity.class);
                            intent.putExtra("storage_type", "external");
                            intent.putExtra("storage_path", externalDir.getAbsolutePath());
                            startActivity(intent);
                            overridePendingTransition(R.anim.slide_in_right, R.anim.slide_out_left);
                        });
                    } else {
                        runOnUiThread(() -> {
                            Toast.makeText(OthersActivity.this, "External storage not accessible", Toast.LENGTH_SHORT).show();
                        });
                    }
                } else {
                    runOnUiThread(() -> {
                        Toast.makeText(OthersActivity.this, "No external storage found", Toast.LENGTH_SHORT).show();
                    });
                }
            } catch (Exception e) {
                Log.e("OthersActivity", "Error opening external storage", e);
                runOnUiThread(() -> {
                    Toast.makeText(OthersActivity.this, "Error accessing external storage", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    /**
     * Connect to cloud service
     */
    private void connectToService(CloudService service) {
        String serviceName = cloudManager.getServiceDisplayName(service);

        if (cloudManager.isConnected(service)) {
            Toast.makeText(this, "Already connected to " + serviceName, Toast.LENGTH_SHORT).show();
            return;
        }

        Toast.makeText(this, "Connecting to " + serviceName + "...", Toast.LENGTH_SHORT).show();

        cloudManager.connectToService(service, new CloudManager.CloudConnectListener() {
            @Override
            public void onSuccess(CloudService service) {
                updateCloudStatus();
                String serviceName = cloudManager.getServiceDisplayName(service);
                Toast.makeText(OthersActivity.this, "Connected to " + serviceName, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(CloudService service, String error) {
                String serviceName = cloudManager.getServiceDisplayName(service);
                Toast.makeText(OthersActivity.this, "Failed to connect to " + serviceName + ": " + error, Toast.LENGTH_SHORT).show();
            }
        });
    }

    /**
     * Update all cloud service statuses
     */
    private void updateCloudStatus() {
        updateServiceStatus(CloudService.GOOGLE_DRIVE);
        updateServiceStatus(CloudService.ONE_DRIVE);
        updateServiceStatus(CloudService.DROPBOX);
        updateServiceStatus(CloudService.MEGA);
    }

    /**
     * Update individual cloud service status
     */
    private void updateServiceStatus(CloudService service) {
        boolean isConnected = cloudManager.isConnected(service);
        int fileCount = cloudManager.getFileCount(service);

        String statusText = isConnected ? fileCount + " files" : "Not Connected";

        // Update card appearance based on connection status
        CardView cardView = getCardViewForService(service);
        if (cardView != null) {
            float alpha = isConnected ? 1.0f : 0.6f;
            cardView.setAlpha(alpha);
        }

        switch (service) {
            case GOOGLE_DRIVE:
                googleDriveStatus.setText(statusText);
                break;
            case ONE_DRIVE:
                oneDriveStatus.setText(statusText);
                break;
            case DROPBOX:
                dropboxStatus.setText(statusText);
                break;
            case MEGA:
                megaStatus.setText(statusText);
                break;
        }
    }

    /**
     * Get card view for specific cloud service
     */
    private CardView getCardViewForService(CloudService service) {
        switch (service) {
            case GOOGLE_DRIVE: return googleDriveCard;
            case ONE_DRIVE: return oneDriveCard;
            case DROPBOX: return dropboxCard;
            case MEGA: return megaCard;
            default: return null;
        }
    }

    /**
     * Show cloud search info
     */
    private void showCloudSearch() {
        StringBuilder connectedServices = new StringBuilder("Connected services: ");
        boolean hasConnected = false;

        for (CloudService service : CloudService.values()) {
            if (cloudManager.isConnected(service)) {
                if (hasConnected) {
                    connectedServices.append(", ");
                }
                connectedServices.append(cloudManager.getServiceDisplayName(service));
                hasConnected = true;
            }
        }

        if (!hasConnected) {
            connectedServices.append("None");
        }

        Toast.makeText(this, connectedServices.toString(), Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Update storage visibility when activity resumes
        updateAllStorageVisibility();
        updateCloudStatus();
    }
}