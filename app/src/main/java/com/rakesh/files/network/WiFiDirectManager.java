package com.rakesh.files.network;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pDevice;
import android.net.wifi.p2p.WifiP2pDeviceList;
import android.net.wifi.p2p.WifiP2pInfo;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.core.app.ActivityCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;

public class WiFiDirectManager {

    public interface WiFiDirectListener {
        void onWiFiDirectEnabled();
        void onWiFiDirectDisabled();
        void onDeviceConnected(String deviceName);
        void onDeviceDisconnected(String deviceName);
        void onFileTransferStarted(String fileName, long fileSize);
        void onFileTransferProgress(String fileName, int progress);
        void onFileTransferCompleted(String fileName);
        void onFileTransferFailed(String fileName, String error);
    }

    private static final String TAG = "WiFiDirectManager";
    private static final int PORT = 8888;

    private final Context context;
    private final WiFiDirectListener listener;
    private final Handler mainHandler;

    private WifiP2pManager wifiP2pManager;
    private WifiP2pManager.Channel channel;
    private BroadcastReceiver receiver;
    private IntentFilter intentFilter;

    private boolean isEnabled = false;
    private List<WifiP2pDevice> peerList = new ArrayList<>();
    private WifiP2pDevice connectedDevice = null;
    private WifiP2pDevice thisDevice = null;

    private ServerSocket serverSocket = null;
    private Socket clientSocket = null;

    public WiFiDirectManager(Context context, WiFiDirectListener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.mainHandler = new Handler(Looper.getMainLooper());

        if (context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) {
            wifiP2pManager = (WifiP2pManager) context.getSystemService(Context.WIFI_P2P_SERVICE);

            if (wifiP2pManager != null) {
                channel = wifiP2pManager.initialize(context, Looper.getMainLooper(), null);
                setupBroadcastReceiver();
            }
        } else {
            Log.w(TAG, "WiFi Direct is not supported on this device");
        }
    }

    private void setupBroadcastReceiver() {
        intentFilter = new IntentFilter();
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION);
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION);
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION);
        intentFilter.addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION);

        receiver = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                String action = intent.getAction();

                if (WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION.equals(action)) {
                    int state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1);
                    if (state == WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                        isEnabled = true;
                        mainHandler.post(() -> {
                            if (listener != null) listener.onWiFiDirectEnabled();
                        });
                        Log.d(TAG, "WiFi Direct enabled");
                    } else {
                        isEnabled = false;
                        mainHandler.post(() -> {
                            if (listener != null) listener.onWiFiDirectDisabled();
                        });
                        Log.d(TAG, "WiFi Direct disabled");
                    }
                } else if (WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION.equals(action)) {
                    if (wifiP2pManager != null && hasWifiPermission()) {
                        wifiP2pManager.requestPeers(channel, peerListListener);
                    } else {
                        Log.w(TAG, "Cannot discover peers: WiFi permission required");
                    }
                } else if (WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION.equals(action)) {
                    if (wifiP2pManager != null) {
                        wifiP2pManager.requestConnectionInfo(channel, connectionInfoListener);
                    }
                } else if (WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION.equals(action)) {
                    thisDevice = intent.getParcelableExtra(WifiP2pManager.EXTRA_WIFI_P2P_DEVICE);
                    if (thisDevice != null) {
                        Log.d(TAG, "This device updated: " + thisDevice.deviceName);
                    }
                }
            }
        };

        context.registerReceiver(receiver, intentFilter);
    }

    private boolean hasWifiPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ActivityCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES)
                    == PackageManager.PERMISSION_GRANTED;
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            return ActivityCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private final WifiP2pManager.PeerListListener peerListListener = new WifiP2pManager.PeerListListener() {
        @Override
        public void onPeersAvailable(WifiP2pDeviceList peers) {
            peerList.clear();
            peerList.addAll(peers.getDeviceList());
            Log.d(TAG, "Found " + peerList.size() + " peers");
        }
    };

    private final WifiP2pManager.ConnectionInfoListener connectionInfoListener = new WifiP2pManager.ConnectionInfoListener() {
        @Override
        public void onConnectionInfoAvailable(WifiP2pInfo info) {
            if (info.groupFormed) {
                if (info.isGroupOwner) {
                    // This device is the group owner (server)
                    startServer();
                } else {
                    // This device is a client
                    InetAddress groupOwnerAddress = info.groupOwnerAddress;
                    connectToServer(groupOwnerAddress);
                }

                mainHandler.post(() -> {
                    if (connectedDevice != null && listener != null) {
                        listener.onDeviceConnected(connectedDevice.deviceName);
                    }
                });
            } else {
                mainHandler.post(() -> {
                    if (connectedDevice != null && listener != null) {
                        listener.onDeviceDisconnected(connectedDevice.deviceName);
                    }
                });
                connectedDevice = null;
            }
        }
    };

    public boolean enable() {
        if (wifiP2pManager == null || channel == null) {
            return false;
        }

        if (!hasWifiPermission()) {
            Log.w(TAG, "WiFi/Location permission required for WiFi Direct");
            return false;
        }

        wifiP2pManager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "WiFi Direct discovery started successfully");
            }

            @Override
            public void onFailure(int reason) {
                Log.e(TAG, "WiFi Direct discovery failed: " + reason);
            }
        });

        isEnabled = true;
        return true;
    }

    public void disable() {
        if (wifiP2pManager != null && channel != null) {
            wifiP2pManager.stopPeerDiscovery(channel, null);

            if (connectedDevice != null) {
                disconnect();
            }
        }

        isEnabled = false;

        // Stop server/client sockets
        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
        }
        serverSocket = null;

        try {
            if (clientSocket != null && !clientSocket.isClosed()) {
                clientSocket.close();
            }
        } catch (IOException ignored) {
        }
        clientSocket = null;
    }

    public void cleanup() {
        disable();
        if (receiver != null) {
            try {
                context.unregisterReceiver(receiver);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public boolean isEnabled() {
        return isEnabled;
    }

    public List<WifiP2pDevice> getPeerList() {
        return new ArrayList<>(peerList);
    }

    // New method: Get device name for UI display
    public String getDeviceName() {
        if (thisDevice != null) {
            return thisDevice.deviceName;
        }
        return Build.MODEL; // Fallback to device model
    }

    // New method: Get connected device name
    public String getConnectedDeviceName() {
        if (connectedDevice != null) {
            return connectedDevice.deviceName;
        }
        return "No device connected";
    }

    // New method: Discover devices (for UI button)
    public void discoverDevices() {
        if (wifiP2pManager == null || channel == null) {
            return;
        }

        if (!hasWifiPermission()) {
            Log.w(TAG, "WiFi/Location permission required for WiFi Direct");
            return;
        }

        wifiP2pManager.discoverPeers(channel, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "WiFi Direct discovery started successfully");
                mainHandler.post(() -> {
                    Toast.makeText(context, "Discovering WiFi Direct devices...", Toast.LENGTH_SHORT).show();
                });
            }

            @Override
            public void onFailure(int reason) {
                Log.e(TAG, "WiFi Direct discovery failed: " + reason);
                String errorMessage = "Failed to discover devices";
                switch (reason) {
                    case WifiP2pManager.P2P_UNSUPPORTED:
                        errorMessage = "WiFi Direct not supported";
                        break;
                    case WifiP2pManager.ERROR:
                        errorMessage = "Internal error";
                        break;
                    case WifiP2pManager.BUSY:
                        errorMessage = "System busy, try again";
                        break;
                }
                final String finalMessage = errorMessage;
                mainHandler.post(() -> {
                    Toast.makeText(context, finalMessage, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    public void connectToDevice(WifiP2pDevice device) {
        if (wifiP2pManager == null || channel == null) return;

        if (!hasWifiPermission()) {
            Log.w(TAG, "WiFi/Location permission required to connect to device");
            return;
        }

        WifiP2pConfig config = new WifiP2pConfig();
        config.deviceAddress = device.deviceAddress;

        wifiP2pManager.connect(channel, config, new WifiP2pManager.ActionListener() {
            @Override
            public void onSuccess() {
                Log.d(TAG, "Connection initiated with " + device.deviceName);
                connectedDevice = device;
                mainHandler.post(() -> {
                    Toast.makeText(context, "Connecting to " + device.deviceName, Toast.LENGTH_SHORT).show();
                });
            }

            @Override
            public void onFailure(int reason) {
                Log.e(TAG, "Connection failed: " + reason);
                mainHandler.post(() -> {
                    Toast.makeText(context, "Failed to connect to device", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    public void disconnect() {
        if (wifiP2pManager != null && channel != null && connectedDevice != null) {
            wifiP2pManager.removeGroup(channel, new WifiP2pManager.ActionListener() {
                @Override
                public void onSuccess() {
                    Log.d(TAG, "WiFi Direct disconnected successfully");
                    connectedDevice = null;
                    mainHandler.post(() -> {
                        Toast.makeText(context, "WiFi Direct disconnected", Toast.LENGTH_SHORT).show();
                    });
                }

                @Override
                public void onFailure(int reason) {
                    Log.e(TAG, "WiFi Direct disconnection failed: " + reason);
                    mainHandler.post(() -> {
                        Toast.makeText(context, "Failed to disconnect", Toast.LENGTH_SHORT).show();
                    });
                }
            });
        }
    }

    private void startServer() {
        new Thread(() -> {
            try {
                serverSocket = new ServerSocket(PORT);
                Log.d(TAG, "WiFi Direct server started on port " + PORT);

                while (isEnabled && serverSocket != null && !serverSocket.isClosed()) {
                    Socket socket = serverSocket.accept();
                    Log.d(TAG, "WiFi Direct client connected");
                    handleConnection(socket);
                }
            } catch (IOException e) {
                if (isEnabled) { // Only log if we're supposed to be running
                    Log.e(TAG, "WiFi Direct server error", e);
                }
            }
        }).start();
    }

    private void connectToServer(InetAddress serverAddress) {
        new Thread(() -> {
            try {
                clientSocket = new Socket(serverAddress, PORT);
                Log.d(TAG, "Connected to WiFi Direct server");
                mainHandler.post(() -> {
                    Toast.makeText(context, "Connected to WiFi Direct server", Toast.LENGTH_SHORT).show();
                });
            } catch (IOException e) {
                Log.e(TAG, "Failed to connect to WiFi Direct server", e);
                mainHandler.post(() -> {
                    Toast.makeText(context, "Failed to connect to server", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    /**
     * Receive file from incoming WiFi Direct connection.
     * Protocol: "<filename>:<filesize>\n" + raw bytes
     */
    private void handleConnection(Socket socket) {
        new Thread(() -> {
            try (Socket s = socket;
                 InputStream in = s.getInputStream()) {

                // Read header line: "filename:filesize"
                String header = readLine(in);
                if (header == null) return;

                String[] parts = header.split(":");
                if (parts.length != 2) {
                    Log.e(TAG, "Invalid WiFi Direct header: " + header);
                    return;
                }

                String fileName = parts[0];
                long fileSize;
                try {
                    fileSize = Long.parseLong(parts[1]);
                } catch (NumberFormatException e) {
                    Log.e(TAG, "Invalid file size in header: " + header, e);
                    return;
                }

                File destDir = new File(Environment.getExternalStoragePublicDirectory(
                        Environment.DIRECTORY_DOWNLOADS), "WiFiDirect");
                if (!destDir.exists() && !destDir.mkdirs()) {
                    Log.e(TAG, "Failed to create WiFiDirect folder");
                    mainHandler.post(() -> {
                        Toast.makeText(context, "Failed to create download folder", Toast.LENGTH_SHORT).show();
                    });
                    return;
                }

                File destFile = new File(destDir, fileName);

                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onFileTransferStarted(fileName, fileSize);
                    }
                    Toast.makeText(context, "Receiving: " + fileName, Toast.LENGTH_SHORT).show();
                });

                byte[] buffer = new byte[8192];
                long totalRead = 0;

                try (FileOutputStream fos = new FileOutputStream(destFile)) {
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        fos.write(buffer, 0, read);
                        totalRead += read;

                        int progress = (int) ((totalRead * 100) / fileSize);
                        mainHandler.post(() -> {
                            if (listener != null) {
                                listener.onFileTransferProgress(fileName, progress);
                            }
                        });

                        if (totalRead >= fileSize) break;
                    }
                    fos.flush();
                }

                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onFileTransferCompleted(fileName);
                    }
                    Toast.makeText(context, "File received: " + fileName, Toast.LENGTH_SHORT).show();
                });

                Log.d(TAG, "WiFi Direct file received: " + destFile.getAbsolutePath());

            } catch (IOException e) {
                Log.e(TAG, "WiFi Direct receive failed", e);
                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onFileTransferFailed("Unknown", e.getMessage());
                    }
                    Toast.makeText(context, "File transfer failed", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    public void sendFile(File file) {
        if (clientSocket == null || !clientSocket.isConnected()) {
            Log.e(TAG, "Not connected to any WiFi Direct device");
            mainHandler.post(() -> {
                Toast.makeText(context, "Not connected to any device", Toast.LENGTH_SHORT).show();
            });
            return;
        }

        if (!file.exists()) {
            Log.e(TAG, "File does not exist: " + file.getPath());
            mainHandler.post(() -> {
                Toast.makeText(context, "File not found", Toast.LENGTH_SHORT).show();
            });
            return;
        }

        new Thread(() -> {
            try {
                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onFileTransferStarted(file.getName(), file.length());
                    }
                    Toast.makeText(context, "Sending: " + file.getName(), Toast.LENGTH_SHORT).show();
                });

                InputStream fileInputStream = new java.io.FileInputStream(file);
                OutputStream outputStream = clientSocket.getOutputStream();

                // Send file name and size
                String header = file.getName() + ":" + file.length() + "\n";
                outputStream.write(header.getBytes());

                // Send file data
                byte[] buffer = new byte[4096];
                int bytesRead;
                long totalBytes = 0;

                while ((bytesRead = fileInputStream.read(buffer)) != -1) {
                    outputStream.write(buffer, 0, bytesRead);
                    totalBytes += bytesRead;

                    // Calculate progress
                    int progress = (int) ((totalBytes * 100) / file.length());
                    long finalTotalBytes = totalBytes;
                    mainHandler.post(() -> {
                        if (listener != null) {
                            listener.onFileTransferProgress(file.getName(), progress);
                        }
                    });
                }

                fileInputStream.close();
                outputStream.flush();

                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onFileTransferCompleted(file.getName());
                    }
                    Toast.makeText(context, "File sent successfully", Toast.LENGTH_SHORT).show();
                });

                Log.d(TAG, "WiFi Direct file sent: " + file.getName());

            } catch (IOException e) {
                Log.e(TAG, "WiFi Direct send file failed", e);
                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onFileTransferFailed(file.getName(), e.getMessage());
                    }
                    Toast.makeText(context, "Failed to send file", Toast.LENGTH_SHORT).show();
                });
            }
        }).start();
    }

    // New method: Send multiple files
    public void sendFiles(List<File> files) {
        if (files == null || files.isEmpty()) {
            return;
        }

        for (File file : files) {
            sendFile(file);
        }
    }

    private String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int ch;
        while ((ch = in.read()) != -1) {
            if (ch == '\n') break;
            if (ch != '\r') sb.append((char) ch);
        }
        if (sb.length() == 0 && ch == -1) return null;
        return sb.toString();
    }

    // Helper Toast method (if you don't have access to Toast in this context)
    private void showToast(final String message) {
        mainHandler.post(() -> {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
        });
    }
}