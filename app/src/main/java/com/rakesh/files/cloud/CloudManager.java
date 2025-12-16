package com.rakesh.files.cloud;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

public class CloudManager {

    private static CloudManager instance;
    private Context context;
    private SharedPreferences prefs;
    private Handler mainHandler;

    private CloudManager(Context context) {
        this.context = context.getApplicationContext();
        this.prefs = context.getSharedPreferences("cloud_prefs", Context.MODE_PRIVATE);
        this.mainHandler = new Handler(Looper.getMainLooper());
    }

    public static synchronized CloudManager getInstance(Context context) {
        if (instance == null) {
            instance = new CloudManager(context);
        }
        return instance;
    }

    public void connectToService(CloudService service, CloudConnectListener listener) {
        // Simulate cloud connection without external SDKs
        new Thread(() -> {
            try {
                // Simulate network delay and authentication
                Thread.sleep(2000);

                // Simulate successful connection 80% of the time
                boolean success = Math.random() > 0.2;

                if (success) {
                    // Save connection status
                    prefs.edit().putBoolean(service.name() + "_connected", true).apply();

                    // Simulate random file count
                    int fileCount = (int) (Math.random() * 100) + 1;
                    prefs.edit().putInt(service.name() + "_file_count", fileCount).apply();

                    mainHandler.post(() -> listener.onSuccess(service));
                } else {
                    mainHandler.post(() -> listener.onError(service, "Authentication failed"));
                }

            } catch (InterruptedException e) {
                mainHandler.post(() -> listener.onError(service, "Connection interrupted"));
            }
        }).start();
    }

    public boolean isConnected(CloudService service) {
        return prefs.getBoolean(service.name() + "_connected", false);
    }

    public int getFileCount(CloudService service) {
        return prefs.getInt(service.name() + "_file_count", 0);
    }

    public String getServiceDisplayName(CloudService service) {
        switch (service) {
            case GOOGLE_DRIVE: return "Google Drive";
            case ONE_DRIVE: return "OneDrive";
            case DROPBOX: return "Dropbox";
            case MEGA: return "MEGA";
            default: return service.name();
        }
    }

    public void disconnectService(CloudService service) {
        prefs.edit()
                .putBoolean(service.name() + "_connected", false)
                .putInt(service.name() + "_file_count", 0)
                .apply();
    }

    // Simulate file operations
    public void uploadFile(CloudService service, String filePath, CloudOperationListener listener) {
        new Thread(() -> {
            try {
                Thread.sleep(1500); // Simulate upload time
                boolean success = Math.random() > 0.1; // 90% success rate

                mainHandler.post(() -> {
                    if (success) {
                        listener.onSuccess("File uploaded successfully");
                    } else {
                        listener.onError("Upload failed");
                    }
                });
            } catch (InterruptedException e) {
                mainHandler.post(() -> listener.onError("Upload interrupted"));
            }
        }).start();
    }

    public void downloadFile(CloudService service, String fileId, CloudOperationListener listener) {
        new Thread(() -> {
            try {
                Thread.sleep(1000); // Simulate download time
                boolean success = Math.random() > 0.1; // 90% success rate

                mainHandler.post(() -> {
                    if (success) {
                        listener.onSuccess("File downloaded successfully");
                    } else {
                        listener.onError("Download failed");
                    }
                });
            } catch (InterruptedException e) {
                mainHandler.post(() -> listener.onError("Download interrupted"));
            }
        }).start();
    }

    public interface CloudConnectListener {
        void onSuccess(CloudService service);
        void onError(CloudService service, String error);
    }

    public interface CloudOperationListener {
        void onSuccess(String message);
        void onError(String error);
    }
}