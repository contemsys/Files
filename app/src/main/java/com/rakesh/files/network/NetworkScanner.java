package com.rakesh.files.network;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.util.Log;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class NetworkScanner {

    public interface DeviceScanListener {
        void onScanStarted();
        void onDeviceFound(NetworkDevice device);
        void onScanCompleted();
        void onError(String error);
    }

    public static class NetworkDevice {
        private final String deviceName;
        private final String ipAddress;
        private String macAddress;
        private boolean isReachable;

        public NetworkDevice(String deviceName, String ipAddress) {
            this.deviceName = deviceName;
            this.ipAddress = ipAddress;
        }

        public String getDeviceName() { return deviceName; }
        public String getIpAddress() { return ipAddress; }
        public String getMacAddress() { return macAddress; }
        public boolean isReachable() { return isReachable; }

        public void setMacAddress(String macAddress) { this.macAddress = macAddress; }
        public void setReachable(boolean reachable) { this.isReachable = reachable; }
    }

    private static final String TAG = "NetworkScanner";

    private final Context context;
    private DeviceScanListener listener;
    private final Handler mainHandler;
    private volatile boolean isScanning = false;

    private ExecutorService scanExecutor;

    public NetworkScanner(Context context) {
        this.context = context.getApplicationContext();
        this.mainHandler = new Handler(Looper.getMainLooper());
        this.scanExecutor = Executors.newSingleThreadExecutor();
    }

    public boolean isWifiConnected() {
        try {
            ConnectivityManager cm =
                    (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Network active = cm.getActiveNetwork();
                if (active == null) return false;
                NetworkCapabilities caps = cm.getNetworkCapabilities(active);
                return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            } else {
                android.net.NetworkInfo info = cm.getNetworkInfo(ConnectivityManager.TYPE_WIFI);
                return info != null && info.isConnected();
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Permission error checking WiFi connection", e);
            return false;
        }
    }

    public void startDeviceScan(DeviceScanListener listener) {
        if (isScanning) return;

        this.listener = listener;
        isScanning = true;

        mainHandler.post(() -> {
            if (listener != null) listener.onScanStarted();
        });

        scanExecutor.execute(this::scanNetwork);
    }

    private void scanNetwork() {
        ExecutorService workers = null;
        try {
            WifiManager wifiManager =
                    (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifiManager == null) {
                notifyError("WiFi manager not available");
                return;
            }

            int ipInt = wifiManager.getConnectionInfo().getIpAddress();
            if (ipInt == 0) {
                notifyError("Unable to get IP address. Check WiFi connection and permissions.");
                return;
            }

            String ipAddress = Formatter.formatIpAddress(ipInt);
            String networkPrefix = getNetworkPrefix(ipAddress);

            workers = Executors.newFixedThreadPool(20);

            List<String> scannedHosts = new ArrayList<>();

            for (int i = 1; i <= 254 && isScanning; i++) {
                String host = networkPrefix + i;
                scannedHosts.add(host);

                final String finalHost = host;
                workers.execute(() -> checkHost(finalHost));
            }

            workers.shutdown();
            workers.awaitTermination(15, TimeUnit.SECONDS);

        } catch (SecurityException e) {
            notifyError("Permission denied: " + e.getMessage());
        } catch (Exception e) {
            notifyError("Scan failed: " + e.getMessage());
        } finally {
            if (workers != null && !workers.isShutdown()) {
                workers.shutdownNow();
            }
            isScanning = false;
            mainHandler.post(() -> {
                if (listener != null) listener.onScanCompleted();
            });
        }
    }

    private void checkHost(String host) {
        // Try TCP connect to common ports: 445 (SMB), 139 (NetBIOS), 80 (HTTP)
        int[] portsToTry = {445, 139, 80};

        boolean reachable = false;
        for (int port : portsToTry) {
            if (!isScanning) return;
            if (tcpPing(host, port, 200)) {
                reachable = true;
                break;
            }
        }

        if (reachable) {
            NetworkDevice device = new NetworkDevice(
                    "Device " + host,
                    host
            );
            device.setReachable(true);

            mainHandler.post(() -> {
                if (listener != null && isScanning) {
                    listener.onDeviceFound(device);
                }
            });
        }
    }

    private boolean tcpPing(String host, int port, int timeoutMs) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private String getNetworkPrefix(String ipAddress) {
        int lastDot = ipAddress.lastIndexOf('.');
        if (lastDot > 0) {
            return ipAddress.substring(0, lastDot + 1);
        }
        return "192.168.1."; // Fallback
    }

    private void notifyError(String error) {
        mainHandler.post(() -> {
            if (listener != null) listener.onError(error);
        });
    }

    public void stopScan() {
        isScanning = false;
        if (scanExecutor != null && !scanExecutor.isShutdown()) {
            scanExecutor.shutdownNow();
        }
        scanExecutor = Executors.newSingleThreadExecutor();
    }

    public String getWifiInfo() {
        try {
            WifiManager wifiManager =
                    (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifiManager != null && wifiManager.isWifiEnabled()) {
                int ipInt = wifiManager.getConnectionInfo().getIpAddress();
                if (ipInt != 0) {
                    return Formatter.formatIpAddress(ipInt);
                }
            }
        } catch (SecurityException e) {
            Log.e(TAG, "Permission error getting WiFi info", e);
        }
        return "Unknown";
    }
}
