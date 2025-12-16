package com.rakesh.files.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.rakesh.files.R;
import com.rakesh.files.models.TransferItem;

import java.util.List;

public class TransferAdapter extends RecyclerView.Adapter<TransferAdapter.TransferViewHolder> {

    private List<TransferItem> transferList;

    public TransferAdapter(List<TransferItem> transferList) {
        this.transferList = transferList;
    }

    @NonNull
    @Override
    public TransferViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_transfer, parent, false);
        return new TransferViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull TransferViewHolder holder, int position) {
        TransferItem transferItem = transferList.get(position);
        holder.bind(transferItem);
    }

    @Override
    public int getItemCount() {
        return transferList.size();
    }

    static class TransferViewHolder extends RecyclerView.ViewHolder {
        private ImageView transferIcon;
        private TextView fileName;
        private TextView deviceName;
        private TextView transferStatus;
        private ProgressBar progressBar;
        private TextView progressText;

        public TransferViewHolder(@NonNull View itemView) {
            super(itemView);
            transferIcon = itemView.findViewById(R.id.transfer_icon);
            fileName = itemView.findViewById(R.id.file_name);
            deviceName = itemView.findViewById(R.id.device_name);
            transferStatus = itemView.findViewById(R.id.transfer_status);
            progressBar = itemView.findViewById(R.id.progress_bar);
            progressText = itemView.findViewById(R.id.progress_text);
        }

        public void bind(TransferItem transferItem) {
            fileName.setText(transferItem.getFileName());
            deviceName.setText(transferItem.getDeviceName());
            transferStatus.setText(transferItem.getTransferStatus());

            progressBar.setProgress(transferItem.getProgress());
            progressText.setText(transferItem.getProgress() + "%");

            // Set icon based on transfer type
            if ("upload".equals(transferItem.getTransferType())) {
                transferIcon.setImageResource(R.drawable.ic_upload);
            } else {
                transferIcon.setImageResource(R.drawable.ic_download);
            }
        }
    }
}