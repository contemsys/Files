package com.rakesh.files.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.rakesh.files.R;
import com.rakesh.files.network.NetworkScanner;

import java.util.List;

public class NetworkDevicesAdapter extends RecyclerView.Adapter<NetworkDevicesAdapter.DeviceViewHolder> {

    public interface OnDeviceClickListener {
        void onDeviceClick(NetworkScanner.NetworkDevice device);
    }

    private List<NetworkScanner.NetworkDevice> deviceList;
    private OnDeviceClickListener clickListener;

    public NetworkDevicesAdapter(List<NetworkScanner.NetworkDevice> deviceList, OnDeviceClickListener clickListener) {
        this.deviceList = deviceList;
        this.clickListener = clickListener;
    }

    @NonNull
    @Override
    public DeviceViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_network_device, parent, false);
        return new DeviceViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull DeviceViewHolder holder, int position) {
        NetworkScanner.NetworkDevice device = deviceList.get(position);
        holder.bind(device);

        holder.itemView.setOnClickListener(v -> {
            if (clickListener != null) {
                clickListener.onDeviceClick(device);
            }
        });
    }

    @Override
    public int getItemCount() {
        return deviceList.size();
    }

    static class DeviceViewHolder extends RecyclerView.ViewHolder {
        private ImageView deviceIcon;
        private TextView deviceName;
        private TextView deviceIp;
        private TextView deviceStatus;

        public DeviceViewHolder(@NonNull View itemView) {
            super(itemView);
            deviceIcon = itemView.findViewById(R.id.device_icon);
            deviceName = itemView.findViewById(R.id.device_name);
            deviceIp = itemView.findViewById(R.id.device_ip);
            deviceStatus = itemView.findViewById(R.id.device_status);
        }

        public void bind(NetworkScanner.NetworkDevice device) {
            deviceName.setText(device.getDeviceName());
            deviceIp.setText(device.getIpAddress());

            if (device.isReachable()) {
                deviceStatus.setText("Online");
                deviceStatus.setTextColor(itemView.getContext().getResources().getColor(R.color.green));
                deviceIcon.setImageResource(R.drawable.ic_device_online);
            } else {
                deviceStatus.setText("Offline");
                deviceStatus.setTextColor(itemView.getContext().getResources().getColor(R.color.red));
                deviceIcon.setImageResource(R.drawable.ic_device_offline);
            }
        }
    }
}