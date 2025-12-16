package com.rakesh.files.activities;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.format.Formatter;
import android.util.Log;
import android.view.View;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.rakesh.files.R;
import com.rakesh.files.adapters.NetworkDevicesAdapter;
import com.rakesh.files.adapters.TransferAdapter;
import com.rakesh.files.models.TransferItem;
import com.rakesh.files.network.FTPServer;
import com.rakesh.files.network.NetworkScanner;
import com.rakesh.files.network.WiFiDirectManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class NetworkActivity extends AppCompatActivity implements
        NetworkScanner.DeviceScanListener,
        FTPServer.FTPServerListener,
        WiFiDirectManager.WiFiDirectListener {

    private static final String TAG = "NetworkActivity";
    private static final int PERMISSION_REQUEST_CODE = 100;
    private static final int REQUEST_PICK_FILES = 1001;

    private RecyclerView devicesRecyclerView;
    private RecyclerView ftpTransfersRecyclerView;
    private RecyclerView wifiDirectTransfersRecyclerView;
    private RecyclerView networkDevicesTransfersRecyclerView;

    private LinearLayout emptyState;
    private LinearLayout ftpNoTransfers;
    private LinearLayout wifiDirectNoTransfers;
    private LinearLayout networkDevicesNoTransfers;

    private TextView statusText, statusDetail;
    private TextView ftpStatusText, ftpConnectionInfo, ftpStatusBadge;
    private TextView wifiDirectStatusText, wifiDirectConnectionInfo, wifiDirectStatusBadge;
    private TextView devicesCountBadge;
    private View statusIndicator;
    private ProgressBar scanProgress;

    private TransferAdapter ftpTransferAdapter;
    private TransferAdapter wifiDirectTransferAdapter;
    private TransferAdapter networkDevicesTransferAdapter;
    private NetworkDevicesAdapter devicesAdapter;

    private NetworkScanner networkScanner;
    private FTPServer ftpServer;
    private WiFiDirectManager wifiDirectManager;

    private final List<NetworkScanner.NetworkDevice> networkDevices = new ArrayList<>();
    private final List<TransferItem> ftpTransferList = new ArrayList<>();
    private final List<TransferItem> wifiDirectTransferList = new ArrayList<>();
    private final List<TransferItem> networkDevicesTransferList = new ArrayList<>();

    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private ActivityResultLauncher<String[]> permissionLauncher;
    private ActivityResultLauncher<Intent> settingsLauncher;

    private ImageButton networkScanButton;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.activity_network1);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(android.R.id.content), (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom);
            return insets;
        });

        setupPermissionLaunchers();
        initViews();
        setupUIListeners();

        if (checkAndRequestPermissions()) {
            setupNetworkManagers();
            updateNetworkStatus();
        }
    }

    private void setupPermissionLaunchers() {
        permissionLauncher = registerForActivityResult(
                new ActivityResultContracts.RequestMultiplePermissions(),
                result -> {
                    boolean allGranted = true;
                    List<String> deniedPermissions = new ArrayList<>();

                    for (String permission : result.keySet()) {
                        Boolean granted = result.get(permission);
                        if (granted == null || !granted) {
                            allGranted = false;
                            deniedPermissions.add(permission);
                        }
                    }

                    if (allGranted) {
                        setupNetworkManagers();
                        updateNetworkStatus();
                        Toast.makeText(this, "Permissions granted", Toast.LENGTH_SHORT).show();
                    } else {
                        boolean shouldShowRationale = false;
                        for (String permission : deniedPermissions) {
                            if (ActivityCompat.shouldShowRequestPermissionRationale(this, permission)) {
                                shouldShowRationale = true;
                                break;
                            }
                        }

                        if (shouldShowRationale) {
                            showPermissionRationaleDialog(deniedPermissions);
                        } else {
                            showPermissionSettingsDialog();
                        }
                    }
                }
        );

        settingsLauncher = registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                result -> {
                    if (checkAndRequestPermissions()) {
                        setupNetworkManagers();
                        updateNetworkStatus();
                    }
                }
        );
    }

    private boolean checkAndRequestPermissions() {
        List<String> permissionsToRequest = new ArrayList<>();

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.ACCESS_FINE_LOCATION);
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            permissionsToRequest.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.NEARBY_WIFI_DEVICES)
                    != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.NEARBY_WIFI_DEVICES);
            }
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    != PackageManager.PERMISSION_GRANTED) {
                permissionsToRequest.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
            }
        }

        if (!permissionsToRequest.isEmpty()) {
            permissionLauncher.launch(permissionsToRequest.toArray(new String[0]));
            return false;
        }

        return true;
    }

    private void showPermissionRationaleDialog(List<String> deniedPermissions) {
        StringBuilder message = new StringBuilder("The app needs the following permissions to work properly:\n\n");

        for (String permission : deniedPermissions) {
            message.append(getPermissionDescription(permission)).append("\n");
        }

        message.append("\nPlease grant these permissions to use network features.");

        new AlertDialog.Builder(this)
                .setTitle("Permissions Required")
                .setMessage(message.toString())
                .setPositiveButton("Grant Permissions", (dialog, which) -> {
                    checkAndRequestPermissions();
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    Toast.makeText(this, "Network features will be limited", Toast.LENGTH_SHORT).show();
                    updateNetworkStatusBasic();
                })
                .show();
    }

    private void showPermissionSettingsDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Permissions Required")
                .setMessage("Some permissions are permanently denied. Please grant them from app settings.")
                .setPositiveButton("Open Settings", (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                    intent.setData(Uri.parse("package:" + getPackageName()));
                    settingsLauncher.launch(intent);
                })
                .setNegativeButton("Cancel", (dialog, which) -> {
                    Toast.makeText(this, "Network features will be limited", Toast.LENGTH_SHORT).show();
                    updateNetworkStatusBasic();
                })
                .show();
    }

    private String getPermissionDescription(String permission) {
        switch (permission) {
            case Manifest.permission.ACCESS_FINE_LOCATION:
                return "• Precise Location: For WiFi network scanning and device discovery";
            case Manifest.permission.ACCESS_COARSE_LOCATION:
                return "• Approximate Location: For network device scanning";
            case Manifest.permission.NEARBY_WIFI_DEVICES:
                return "• Nearby WiFi Devices: For WiFi Direct file sharing";
            case Manifest.permission.WRITE_EXTERNAL_STORAGE:
                return "• Storage Access: For reading/writing files to share";
            default:
                return "• " + permission;
        }
    }

    private void initViews() {
        networkScanButton = findViewById(R.id.network_scan);

        devicesRecyclerView = findViewById(R.id.devices_recycler_view);
        ftpTransfersRecyclerView = findViewById(R.id.ftp_transfers_recycler_view);
        wifiDirectTransfersRecyclerView = findViewById(R.id.wifi_direct_transfers_recycler_view);
        networkDevicesTransfersRecyclerView = findViewById(R.id.network_devices_transfers_recycler_view);

        emptyState = findViewById(R.id.devices_empty_state);
        ftpNoTransfers = findViewById(R.id.ftp_no_transfers);
        wifiDirectNoTransfers = findViewById(R.id.wifi_direct_no_transfers);
        networkDevicesNoTransfers = findViewById(R.id.network_devices_no_transfers);

        statusText = findViewById(R.id.status_text);
        statusDetail = findViewById(R.id.status_detail);
        statusIndicator = findViewById(R.id.status_indicator);

        ftpStatusText = findViewById(R.id.ftp_status_text);
        ftpConnectionInfo = findViewById(R.id.ftp_connection_info);
        ftpStatusBadge = findViewById(R.id.ftp_status_badge);

        wifiDirectStatusText = findViewById(R.id.wifi_direct_status_text);
        wifiDirectConnectionInfo = findViewById(R.id.wifi_direct_connection_info);
        wifiDirectStatusBadge = findViewById(R.id.wifi_direct_status_badge);

        devicesCountBadge = findViewById(R.id.devices_count_badge);
        scanProgress = findViewById(R.id.scan_progress);

        // Setup RecyclerViews
        devicesRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        devicesAdapter = new NetworkDevicesAdapter(networkDevices, this::onDeviceClicked);
        devicesRecyclerView.setAdapter(devicesAdapter);

        ftpTransfersRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        ftpTransferAdapter = new TransferAdapter(ftpTransferList);
        ftpTransfersRecyclerView.setAdapter(ftpTransferAdapter);

        wifiDirectTransfersRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        wifiDirectTransferAdapter = new TransferAdapter(wifiDirectTransferList);
        wifiDirectTransfersRecyclerView.setAdapter(wifiDirectTransferAdapter);

        networkDevicesTransfersRecyclerView.setLayoutManager(new LinearLayoutManager(this));
        networkDevicesTransferAdapter = new TransferAdapter(networkDevicesTransferList);
        networkDevicesTransfersRecyclerView.setAdapter(networkDevicesTransferAdapter);

        networkScanButton.setEnabled(false);
        networkScanButton.setAlpha(0.5f);
    }

    private void setupNetworkManagers() {
        try {
            networkScanner = new NetworkScanner(this);
            ftpServer = new FTPServer(this, this);
            wifiDirectManager = new WiFiDirectManager(this, this);

            networkScanButton.setEnabled(true);
            networkScanButton.setAlpha(1.0f);

        } catch (Exception e) {
            Toast.makeText(this, "Error initializing network features", Toast.LENGTH_SHORT).show();
            Log.e(TAG, "Error setting up network managers", e);
        }
    }

    private void setupUIListeners() {
        networkScanButton.setOnClickListener(v -> {
            if (!checkAndRequestPermissions()) {
                Toast.makeText(this, "Please grant permissions first", Toast.LENGTH_SHORT).show();
                return;
            }
            startNetworkScan();
        });

        TextView startFtpButton = findViewById(R.id.start_ftp_button);
        if (startFtpButton != null) {
            startFtpButton.setOnClickListener(v -> {
                if (ftpServer != null) {
                    toggleFTPServer();
                } else {
                    Toast.makeText(this, "FTP server not initialized", Toast.LENGTH_SHORT).show();
                }
            });
        }

        TextView stopFtpButton = findViewById(R.id.stop_ftp_button);
        if (stopFtpButton != null) {
            stopFtpButton.setOnClickListener(v -> {
                if (ftpServer != null && ftpServer.isRunning()) {
                    ftpServer.stopServer();
                }
            });
        }

        TextView startWifiDirectButton = findViewById(R.id.start_wifi_direct_button);
        if (startWifiDirectButton != null) {
            startWifiDirectButton.setOnClickListener(v -> {
                if (wifiDirectManager != null) {
                    toggleWiFiDirect();
                } else {
                    Toast.makeText(this, "WiFi Direct not initialized", Toast.LENGTH_SHORT).show();
                }
            });
        }

        TextView discoverWifiDirectButton = findViewById(R.id.discover_wifi_direct_button);
        if (discoverWifiDirectButton != null) {
            discoverWifiDirectButton.setOnClickListener(v -> {
                if (wifiDirectManager != null) {
                    wifiDirectManager.discoverDevices();
                } else {
                    Toast.makeText(this, "WiFi Direct not initialized", Toast.LENGTH_SHORT).show();
                }
            });
        }

        TextView sendFilesButton = findViewById(R.id.send_files_button);
        if (sendFilesButton != null) {
            sendFilesButton.setOnClickListener(v -> {
                if (hasStoragePermission()) {
                    showFilePicker();
                } else {
                    requestStoragePermission();
                }
            });
        }

        TextView receiveFilesButton = findViewById(R.id.receive_files_button);
        if (receiveFilesButton != null) {
            receiveFilesButton.setOnClickListener(v -> {
                Toast.makeText(this, "Ready to receive files", Toast.LENGTH_SHORT).show();
                // TODO: Implement receive files functionality
            });
        }
    }

    private boolean hasStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager();
        } else {
            return ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    == PackageManager.PERMISSION_GRANTED;
        }
    }

    private void requestStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
                intent.setData(Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e) {
                Intent intent = new Intent();
                intent.setAction(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                startActivity(intent);
            }
        } else {
            ActivityCompat.requestPermissions(this,
                    new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    PERMISSION_REQUEST_CODE);
        }
    }

    private void updateNetworkStatus() {
        try {
            if (networkScanner != null && networkScanner.isWifiConnected()) {
                statusIndicator.setBackgroundResource(R.drawable.bg_status_connected);
                statusText.setText("Connected to WiFi");

                WifiManager wifiManager =
                        (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wifiManager != null) {
                    String ipAddress = Formatter.formatIpAddress(
                            wifiManager.getConnectionInfo().getIpAddress());
                    statusDetail.setText("IP: " + ipAddress);
                } else {
                    statusDetail.setText("Ready for transfer");
                }
            } else {
                statusIndicator.setBackgroundResource(R.drawable.bg_status_disconnected);
                statusText.setText("Not Connected");
                statusDetail.setText("Connect to WiFi for file transfer");
            }

            updateFTPStatus();
            updateWiFiDirectStatus();

        } catch (SecurityException e) {
            Log.e(TAG, "Permission error in updateNetworkStatus", e);
            updateNetworkStatusBasic();
        }
    }

    private void updateNetworkStatusBasic() {
        statusIndicator.setBackgroundResource(R.drawable.bg_status_disconnected);
        statusText.setText("Permissions Required");
        statusDetail.setText("Grant permissions to enable network features");

        networkScanButton.setEnabled(false);
        networkScanButton.setAlpha(0.5f);
    }

    private void updateFTPStatus() {
        if (ftpServer != null && ftpServer.isRunning()) {
            ftpStatusBadge.setText("RUNNING");
            ftpStatusBadge.setBackgroundResource(R.drawable.bg_status_running);
            ftpStatusText.setText("FTP Server is running");

            String ipAddress = ftpServer.getServerIpAddress();
            int port = ftpServer.getPort();
            ftpConnectionInfo.setText("Address: ftp://" + ipAddress + ":" + port);
        } else {
            ftpStatusBadge.setText("STOPPED");
            ftpStatusBadge.setBackgroundResource(R.drawable.bg_status_stopped);
            ftpStatusText.setText("FTP Server is stopped");
            ftpConnectionInfo.setText("Address: Not available");
        }

        // Update transfers visibility
        updateTransfersVisibility(ftpTransferList, ftpTransfersRecyclerView, ftpNoTransfers);
    }

    private void updateWiFiDirectStatus() {
        if (wifiDirectManager != null && wifiDirectManager.isEnabled()) {
            wifiDirectStatusBadge.setText("ENABLED");
            wifiDirectStatusBadge.setBackgroundResource(R.drawable.bg_status_running);
            wifiDirectStatusText.setText("WiFi Direct is enabled");

            String deviceName = wifiDirectManager.getDeviceName();
            wifiDirectConnectionInfo.setText("Device name: " + deviceName);
        } else {
            wifiDirectStatusBadge.setText("DISABLED");
            wifiDirectStatusBadge.setBackgroundResource(R.drawable.bg_status_stopped);
            wifiDirectStatusText.setText("WiFi Direct is disabled");
            wifiDirectConnectionInfo.setText("Device name: Not set");
        }

        // Update transfers visibility
        updateTransfersVisibility(wifiDirectTransferList, wifiDirectTransfersRecyclerView, wifiDirectNoTransfers);
    }

    private void updateDevicesCount() {
        int count = networkDevices.size();
        devicesCountBadge.setText(count + " device" + (count != 1 ? "s" : ""));

        if (count > 0) {
            devicesRecyclerView.setVisibility(View.VISIBLE);
            emptyState.setVisibility(View.GONE);
        } else {
            devicesRecyclerView.setVisibility(View.GONE);
            emptyState.setVisibility(View.VISIBLE);
        }
    }

    private void updateTransfersVisibility(List<TransferItem> transferList, RecyclerView recyclerView, LinearLayout noTransfersView) {
        if (transferList.isEmpty()) {
            recyclerView.setVisibility(View.GONE);
            noTransfersView.setVisibility(View.VISIBLE);
        } else {
            recyclerView.setVisibility(View.VISIBLE);
            noTransfersView.setVisibility(View.GONE);
        }
    }

    private void startNetworkScan() {
        if (networkScanner == null) {
            Toast.makeText(this, "Network scanner not initialized", Toast.LENGTH_SHORT).show();
            return;
        }

        if (!networkScanner.isWifiConnected()) {
            Toast.makeText(this, "Please connect to WiFi first", Toast.LENGTH_SHORT).show();
            return;
        }

        networkDevices.clear();
        devicesAdapter.notifyDataSetChanged();
        updateDevicesCount();

        scanProgress.setVisibility(View.VISIBLE);
        devicesRecyclerView.setVisibility(View.GONE);
        emptyState.setVisibility(View.GONE);

        try {
            networkScanner.startDeviceScan(this);
            Toast.makeText(this, "Scanning network devices...", Toast.LENGTH_SHORT).show();
        } catch (SecurityException e) {
            Toast.makeText(this, "Permission denied for network scanning", Toast.LENGTH_SHORT).show();
            checkAndRequestPermissions();
        }
    }

    private void onDeviceClicked(NetworkScanner.NetworkDevice device) {
        showDeviceOptionsDialog(device);
    }

    private void showDeviceOptionsDialog(NetworkScanner.NetworkDevice device) {
        String[] options = {"Send Files", "Browse Device (SMB)", "Connect via FTP"};

        new AlertDialog.Builder(this)
                .setTitle("Device: " + device.getDeviceName())
                .setItems(options, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            showFilePickerForDevice(device);
                            break;
                        case 1:
                            browseDevice(device);
                            break;
                        case 2:
                            connectViaFTP(device);
                            break;
                    }
                })
                .show();
    }

    private void showFilePickerForDevice(NetworkScanner.NetworkDevice device) {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(Intent.createChooser(intent, "Select Files"), REQUEST_PICK_FILES);
    }

    private void browseDevice(NetworkScanner.NetworkDevice device) {
        Toast.makeText(this, "Browsing device (SMB): " + device.getDeviceName(), Toast.LENGTH_SHORT).show();
        // TODO: Implement SMB browsing using jcifs-ng
    }

    private void connectViaFTP(NetworkScanner.NetworkDevice device) {
        Toast.makeText(this, "Connecting to " + device.getIpAddress() + " via FTP", Toast.LENGTH_SHORT).show();
        // TODO: Implement FTP client using commons-net FTPClient
    }

    private void toggleFTPServer() {
        if (ftpServer == null) return;

        if (ftpServer.isRunning()) {
            ftpServer.stopServer();
            Toast.makeText(this, "FTP Server Stopped", Toast.LENGTH_SHORT).show();
        } else {
            if (ftpServer.startServer()) {
                Toast.makeText(this, "FTP Server Started", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Failed to start FTP Server", Toast.LENGTH_SHORT).show();
            }
        }
        updateFTPStatus();
    }

    private void toggleWiFiDirect() {
        if (wifiDirectManager == null) return;

        if (wifiDirectManager.isEnabled()) {
            wifiDirectManager.disable();
            Toast.makeText(this, "WiFi Direct Disabled", Toast.LENGTH_SHORT).show();
        } else {
            if (wifiDirectManager.enable()) {
                Toast.makeText(this, "WiFi Direct Enabled", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Failed to enable WiFi Direct", Toast.LENGTH_SHORT).show();
            }
        }
        updateWiFiDirectStatus();
    }

    private void showFilePicker() {
        Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        startActivityForResult(Intent.createChooser(intent, "Select Files to Send"), REQUEST_PICK_FILES);
    }

    // NetworkScanner.DeviceScanListener
    @Override
    public void onScanStarted() {
        mainHandler.post(() -> scanProgress.setVisibility(View.VISIBLE));
    }

    @Override
    public void onDeviceFound(NetworkScanner.NetworkDevice device) {
        mainHandler.post(() -> {
            for (NetworkScanner.NetworkDevice existingDevice : networkDevices) {
                if (existingDevice.getIpAddress().equals(device.getIpAddress())) {
                    return;
                }
            }

            networkDevices.add(device);
            devicesAdapter.notifyDataSetChanged();
            updateDevicesCount();
        });
    }

    @Override
    public void onScanCompleted() {
        mainHandler.post(() -> {
            scanProgress.setVisibility(View.GONE);
            updateDevicesCount();

            if (networkDevices.isEmpty()) {
                Toast.makeText(this, "No devices found on network", Toast.LENGTH_SHORT).show();
            } else {
                Toast.makeText(this, "Found " + networkDevices.size() + " devices", Toast.LENGTH_SHORT).show();
            }
        });
    }

    @Override
    public void onError(String error) {
        mainHandler.post(() -> {
            scanProgress.setVisibility(View.GONE);
            Toast.makeText(this, "Scan failed: " + error, Toast.LENGTH_SHORT).show();
            updateDevicesCount();
        });
    }

    // FTPServer.FTPServerListener
    @Override
    public void onFTPServerStarted(String ipAddress, int port) {
        mainHandler.post(() -> {
            ftpStatusText.setText("FTP Server is running");
            ftpConnectionInfo.setText("Address: ftp://" + ipAddress + ":" + port);
            Toast.makeText(this, "FTP Server started at ftp://" + ipAddress + ":" + port,
                    Toast.LENGTH_LONG).show();
            updateFTPStatus();
        });
    }

    @Override
    public void onFTPServerStopped() {
        mainHandler.post(() -> {
            ftpStatusText.setText("FTP Server is stopped");
            ftpConnectionInfo.setText("Address: Not available");
            Toast.makeText(this, "FTP Server stopped", Toast.LENGTH_SHORT).show();
            updateFTPStatus();
        });
    }

    @Override
    public void onFileUploaded(String fileName, String clientIp) {
        mainHandler.post(() -> {
            Toast.makeText(this, clientIp + " uploaded: " + fileName, Toast.LENGTH_SHORT).show();

            // Add to FTP transfers list
            TransferItem transfer = new TransferItem(
                    fileName,
                    formatFileSize(new File(fileName).length()),
                    "Completed",
                    100,
                    "FTP Upload",
                    clientIp
            );
            ftpTransferList.add(0, transfer);
            ftpTransferAdapter.notifyDataSetChanged();
            updateFTPStatus();
        });
    }

    @Override
    public void onFileDownloaded(String fileName, String clientIp) {
        mainHandler.post(() -> {
            Toast.makeText(this, clientIp + " downloaded: " + fileName, Toast.LENGTH_SHORT).show();

            // Add to FTP transfers list
            TransferItem transfer = new TransferItem(
                    fileName,
                    formatFileSize(new File(fileName).length()),
                    "Completed",
                    100,
                    "FTP Download",
                    clientIp
            );
            ftpTransferList.add(0, transfer);
            ftpTransferAdapter.notifyDataSetChanged();
            updateFTPStatus();
        });
    }

    // WiFiDirectManager.WiFiDirectListener
    @Override
    public void onWiFiDirectEnabled() {
        mainHandler.post(this::updateWiFiDirectStatus);
    }

    @Override
    public void onWiFiDirectDisabled() {
        mainHandler.post(this::updateWiFiDirectStatus);
    }

    @Override
    public void onDeviceConnected(String deviceName) {
        mainHandler.post(() -> {
            Toast.makeText(this, "Connected to: " + deviceName, Toast.LENGTH_SHORT).show();
            wifiDirectConnectionInfo.setText("Connected to: " + deviceName);
        });
    }

    @Override
    public void onDeviceDisconnected(String deviceName) {
        mainHandler.post(() -> {
            Toast.makeText(this, "Disconnected from: " + deviceName, Toast.LENGTH_SHORT).show();
            wifiDirectConnectionInfo.setText("Device name: " + wifiDirectManager.getDeviceName());
        });
    }

    @Override
    public void onFileTransferStarted(String fileName, long fileSize) {
        mainHandler.post(() -> {
            TransferItem transfer = new TransferItem(
                    fileName,
                    formatFileSize(fileSize),
                    "Transferring",
                    0,
                    "WiFi Direct",
                    wifiDirectManager.getConnectedDeviceName()
            );
            wifiDirectTransferList.add(0, transfer);
            wifiDirectTransferAdapter.notifyDataSetChanged();
            updateWiFiDirectStatus();
        });
    }

    @Override
    public void onFileTransferProgress(String fileName, int progress) {
        mainHandler.post(() -> {
            for (TransferItem transfer : wifiDirectTransferList) {
                if (transfer.getFileName().equals(fileName)) {
                    transfer.setProgress(progress);
                    transfer.setTransferStatus(progress + "%");
                    wifiDirectTransferAdapter.notifyDataSetChanged();
                    break;
                }
            }
        });
    }

    @Override
    public void onFileTransferCompleted(String fileName) {
        mainHandler.post(() -> {
            for (TransferItem transfer : wifiDirectTransferList) {
                if (transfer.getFileName().equals(fileName)) {
                    transfer.setProgress(100);
                    transfer.setTransferStatus("Completed");
                    wifiDirectTransferAdapter.notifyDataSetChanged();
                    break;
                }
            }
        });
    }

    @Override
    public void onFileTransferFailed(String fileName, String error) {
        mainHandler.post(() -> {
            for (TransferItem transfer : wifiDirectTransferList) {
                if (transfer.getFileName().equals(fileName)) {
                    transfer.setTransferStatus("Failed: " + error);
                    wifiDirectTransferAdapter.notifyDataSetChanged();
                    break;
                }
            }
        });
    }

    private String formatFileSize(long size) {
        if (size <= 0) return "0 B";
        final String[] units = new String[]{"B", "KB", "MB", "GB", "TB"};
        int digitGroups = (int) (Math.log10(size) / Math.log10(1024));
        return String.format("%.1f %s", size / Math.pow(1024, digitGroups), units[digitGroups]);
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateNetworkStatus();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (ftpServer != null) {
            ftpServer.stopServer();
        }
        if (wifiDirectManager != null) {
            wifiDirectManager.cleanup();
        }
        if (networkScanner != null) {
            networkScanner.stopScan();
        }
    }
}