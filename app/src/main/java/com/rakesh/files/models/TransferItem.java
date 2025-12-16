package com.rakesh.files.models;

public class TransferItem {
    private String fileName;
    private String fileSize;
    private String transferStatus;
    private int progress;
    private String deviceName;
    private String transferType; // upload or download

    public TransferItem(String fileName, String fileSize, String transferStatus, int progress, String deviceName, String transferType) {
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.transferStatus = transferStatus;
        this.progress = progress;
        this.deviceName = deviceName;
        this.transferType = transferType;
    }

    // Getters and setters
    public String getFileName() { return fileName; }
    public void setFileName(String fileName) { this.fileName = fileName; }

    public String getFileSize() { return fileSize; }
    public void setFileSize(String fileSize) { this.fileSize = fileSize; }

    public String getTransferStatus() { return transferStatus; }
    public void setTransferStatus(String transferStatus) { this.transferStatus = transferStatus; }

    public int getProgress() { return progress; }
    public void setProgress(int progress) { this.progress = progress; }

    public String getDeviceName() { return deviceName; }
    public void setDeviceName(String deviceName) { this.deviceName = deviceName; }

    public String getTransferType() { return transferType; }
    public void setTransferType(String transferType) { this.transferType = transferType; }
}