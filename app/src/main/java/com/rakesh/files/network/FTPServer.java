package com.rakesh.files.network;

import android.content.Context;
import android.net.wifi.WifiManager;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.text.format.Formatter;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class FTPServer {

    public interface FTPServerListener {
        void onFTPServerStarted(String ipAddress, int port);
        void onFTPServerStopped();
        void onFileUploaded(String fileName, String clientIp);
        void onFileDownloaded(String fileName, String clientIp);
    }

    private static final String TAG = "FTPServer";
    private static final int DEFAULT_PORT = 2121;

    private final Context context;
    private final FTPServerListener listener;
    private final Handler mainHandler;

    private volatile boolean isRunning = false;
    private ServerSocket serverSocket;
    private ExecutorService clientExecutor;
    private File rootDirectory;
    private String serverIpAddress = "";
    private int serverPort = DEFAULT_PORT;

    public FTPServer(Context context, FTPServerListener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
        this.mainHandler = new Handler(Looper.getMainLooper());

        // You can change this to a specific folder if you want
        rootDirectory = Environment.getExternalStorageDirectory();
        if (rootDirectory == null) {
            rootDirectory = context.getExternalFilesDir(null);
        }
    }

    public synchronized boolean startServer() {
        if (isRunning) return true;

        try {
            serverSocket = new ServerSocket(DEFAULT_PORT);
            serverPort = DEFAULT_PORT;
            serverIpAddress = getLocalIpAddress();

            clientExecutor = Executors.newCachedThreadPool();
            isRunning = true;

            // Notify listener
            mainHandler.post(() -> {
                if (listener != null) {
                    listener.onFTPServerStarted(serverIpAddress, serverPort);
                }
            });

            Log.d(TAG, "FTP server started on " + serverIpAddress + ":" + serverPort);

            // Accept loop
            Thread acceptThread = new Thread(() -> {
                try {
                    while (isRunning && !serverSocket.isClosed()) {
                        Socket client = serverSocket.accept();
                        clientExecutor.execute(() -> handleClient(client));
                    }
                } catch (IOException e) {
                    if (isRunning) {
                        Log.e(TAG, "Error in server accept loop", e);
                    }
                } finally {
                    // Ensure everything is cleaned up
                    stopServer();
                }
            });
            acceptThread.setName("FTPServer-AcceptThread");
            acceptThread.start();

            return true;

        } catch (IOException e) {
            Log.e(TAG, "Failed to start FTP server", e);

            // Try alternative port if default port is busy
            return startServerWithAlternativePort();
        }
    }

    private synchronized boolean startServerWithAlternativePort() {
        for (int port = DEFAULT_PORT + 1; port <= DEFAULT_PORT + 100; port++) {
            try {
                serverSocket = new ServerSocket(port);
                serverPort = port;
                serverIpAddress = getLocalIpAddress();

                clientExecutor = Executors.newCachedThreadPool();
                isRunning = true;

                // Notify listener
                mainHandler.post(() -> {
                    if (listener != null) {
                        listener.onFTPServerStarted(serverIpAddress, serverPort);
                    }
                });

                Log.d(TAG, "FTP server started on " + serverIpAddress + ":" + serverPort);

                // Accept loop
                Thread acceptThread = new Thread(() -> {
                    try {
                        while (isRunning && !serverSocket.isClosed()) {
                            Socket client = serverSocket.accept();
                            clientExecutor.execute(() -> handleClient(client));
                        }
                    } catch (IOException e) {
                        if (isRunning) {
                            Log.e(TAG, "Error in server accept loop", e);
                        }
                    } finally {
                        // Ensure everything is cleaned up
                        stopServer();
                    }
                });
                acceptThread.setName("FTPServer-AcceptThread");
                acceptThread.start();

                return true;

            } catch (IOException e) {
                Log.w(TAG, "Port " + port + " is busy, trying next...");
                continue;
            }
        }

        Log.e(TAG, "Failed to start FTP server on any port");
        return false;
    }

    public synchronized void stopServer() {
        if (!isRunning && serverSocket == null) {
            return;
        }

        isRunning = false;

        try {
            if (serverSocket != null && !serverSocket.isClosed()) {
                serverSocket.close();
            }
        } catch (IOException ignored) {
        } finally {
            serverSocket = null;
        }

        if (clientExecutor != null && !clientExecutor.isShutdown()) {
            clientExecutor.shutdownNow();
            clientExecutor = null;
        }

        serverIpAddress = "";
        serverPort = DEFAULT_PORT;

        mainHandler.post(() -> {
            if (listener != null) {
                listener.onFTPServerStopped();
            }
        });

        Log.d(TAG, "FTP server stopped");
    }

    public boolean isRunning() {
        return isRunning && serverSocket != null && !serverSocket.isClosed();
    }

    // New method: Get server IP address for UI display
    public String getServerIpAddress() {
        if (isRunning()) {
            return serverIpAddress;
        }
        return "0.0.0.0";
    }

    // New method: Get server port for UI display
    public int getPort() {
        if (isRunning()) {
            return serverPort;
        }
        return DEFAULT_PORT;
    }

    // New method: Get FTP URL for UI display
    public String getFtpUrl() {
        if (!isRunning()) return null;
        return "ftp://" + serverIpAddress + ":" + serverPort;
    }

    // New method: Get readable status for UI
    public String getStatus() {
        if (isRunning()) {
            return "Running on " + serverIpAddress + ":" + serverPort;
        }
        return "Stopped";
    }

    // New method: Get root directory path for UI
    public String getRootDirectoryPath() {
        if (rootDirectory != null) {
            return rootDirectory.getAbsolutePath();
        }
        return "Not set";
    }

    public File getRootDirectory() {
        return rootDirectory;
    }

    // New method: Set custom root directory
    public void setRootDirectory(File directory) {
        if (directory != null && directory.exists()) {
            this.rootDirectory = directory;
            Log.d(TAG, "FTP root directory set to: " + directory.getAbsolutePath());
        }
    }

    // New method: Set custom root directory by path
    public boolean setRootDirectory(String path) {
        File directory = new File(path);
        if (directory.exists()) {
            setRootDirectory(directory);
            return true;
        }
        return false;
    }

    private void handleClient(Socket client) {
        String clientIp = client.getInetAddress() != null
                ? client.getInetAddress().getHostAddress()
                : "unknown";

        Log.d(TAG, "Client connected: " + clientIp);

        try (Socket socket = client;
             InputStream in = socket.getInputStream();
             OutputStream out = socket.getOutputStream()) {

            while (isRunning && !socket.isClosed()) {
                String header = readLine(in);
                if (header == null) {
                    break;
                }

                if ("LIST".equalsIgnoreCase(header)) {
                    handleList(out);
                } else if (header.startsWith("DOWNLOAD:")) {
                    String fileName = header.substring("DOWNLOAD:".length());
                    handleDownload(fileName, out, clientIp);
                } else if (header.startsWith("GETINFO")) {
                    // Send server information to client
                    handleGetInfo(out);
                } else {
                    // Assume "filename:filesize" => upload
                    String[] parts = header.split(":");
                    if (parts.length == 2) {
                        String fileName = parts[0];
                        long size;
                        try {
                            size = Long.parseLong(parts[1]);
                        } catch (NumberFormatException e) {
                            out.write("ERROR:INVALID_SIZE\n".getBytes());
                            out.flush();
                            continue;
                        }
                        handleUpload(fileName, size, in, out, clientIp);
                    } else {
                        out.write("ERROR:UNKNOWN_COMMAND\n".getBytes());
                        out.flush();
                    }
                }
            }

        } catch (IOException e) {
            Log.e(TAG, "Client error", e);
        }

        Log.d(TAG, "Client disconnected: " + clientIp);
    }

    private void handleGetInfo(OutputStream out) throws IOException {
        StringBuilder info = new StringBuilder();
        info.append("FTPServer Information\n");
        info.append("IP: ").append(serverIpAddress).append("\n");
        info.append("Port: ").append(serverPort).append("\n");
        info.append("Status: ").append(isRunning ? "Running" : "Stopped").append("\n");
        info.append("Root Directory: ").append(rootDirectory != null ? rootDirectory.getAbsolutePath() : "Not set").append("\n");
        info.append("END\n");

        out.write(info.toString().getBytes());
        out.flush();
    }

    private void handleList(OutputStream out) throws IOException {
        if (rootDirectory == null || !rootDirectory.exists()) {
            out.write("ERROR:ROOT_UNAVAILABLE\n".getBytes());
            out.flush();
            return;
        }

        File[] files = rootDirectory.listFiles();
        if (files == null) files = new File[0];

        StringBuilder sb = new StringBuilder("OK\n");
        for (File f : files) {
            sb.append(f.getName());
            if (f.isDirectory()) sb.append("/");
            sb.append("\n");
        }
        sb.append("END\n");

        out.write(sb.toString().getBytes());
        out.flush();
    }

    private void handleDownload(String fileName, OutputStream out, String clientIp) throws IOException {
        if (rootDirectory == null) {
            out.write("ERROR:ROOT_UNAVAILABLE\n".getBytes());
            out.flush();
            return;
        }

        File target = new File(rootDirectory, fileName);
        if (!target.exists() || !target.isFile()) {
            out.write("ERROR:NOT_FOUND\n".getBytes());
            out.flush();
            return;
        }

        long size = target.length();
        out.write(("SIZE:" + size + "\n").getBytes());
        out.flush();

        try (FileInputStream fis = new FileInputStream(target)) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = fis.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
        }

        mainHandler.post(() -> {
            if (listener != null) {
                listener.onFileDownloaded(fileName, clientIp);
            }
        });

        Log.d(TAG, "File sent to client " + clientIp + ": " + fileName);
    }

    private void handleUpload(String fileName, long size, InputStream in, OutputStream out, String clientIp) throws IOException {
        if (rootDirectory == null) {
            out.write("ERROR:ROOT_UNAVAILABLE\n".getBytes());
            out.flush();
            return;
        }

        if (!rootDirectory.exists() && !rootDirectory.mkdirs()) {
            out.write("ERROR:CANNOT_CREATE_ROOT\n".getBytes());
            out.flush();
            return;
        }

        File dest = new File(rootDirectory, fileName);
        long remaining = size;

        try (FileOutputStream fos = new FileOutputStream(dest)) {
            byte[] buffer = new byte[8192];
            while (remaining > 0) {
                int toRead = (int) Math.min(buffer.length, remaining);
                int read = in.read(buffer, 0, toRead);
                if (read == -1) break;
                fos.write(buffer, 0, read);
                remaining -= read;
            }
            fos.flush();
        }

        if (remaining == 0) {
            out.write("OK\n".getBytes());
            out.flush();

            mainHandler.post(() -> {
                if (listener != null) {
                    listener.onFileUploaded(fileName, clientIp);
                }
            });

            Log.d(TAG, "File received from client " + clientIp + ": " + fileName);
        } else {
            out.write("ERROR:INCOMPLETE_UPLOAD\n".getBytes());
            out.flush();
            Log.e(TAG, "Incomplete upload for file " + fileName + " from " + clientIp);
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

    private String getLocalIpAddress() {
        try {
            WifiManager wifiManager =
                    (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifiManager != null && wifiManager.isWifiEnabled()) {
                int ip = wifiManager.getConnectionInfo().getIpAddress();
                if (ip != 0) {
                    String ipAddress = Formatter.formatIpAddress(ip);
                    // Store for later use
                    this.serverIpAddress = ipAddress;
                    return ipAddress;
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Error getting local IP address", e);
        }
        return "0.0.0.0";
    }

    // New method: Restart server
    public synchronized void restartServer() {
        if (isRunning()) {
            stopServer();
            // Small delay before restarting
            mainHandler.postDelayed(this::startServer, 1000);
        }
    }

    // New method: Check if server is reachable
    public boolean isReachable() {
        return isRunning() && !"0.0.0.0".equals(serverIpAddress);
    }

    // New method: Get statistics
    public String getStatistics() {
        StringBuilder stats = new StringBuilder();
        stats.append("FTP Server Statistics\n");
        stats.append("Status: ").append(isRunning() ? "Running" : "Stopped").append("\n");
        stats.append("Uptime: ").append("N/A").append("\n"); // Could add uptime tracking
        stats.append("Connections: ").append("N/A").append("\n"); // Could add connection tracking
        stats.append("Root Directory: ").append(rootDirectory != null ? rootDirectory.getName() : "N/A").append("\n");
        return stats.toString();
    }
}