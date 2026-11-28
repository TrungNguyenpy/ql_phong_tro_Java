package com.example.manager_room.ui.user;

import android.content.Context;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.databinding.DialogInvoiceDetailBinding;
import com.example.manager_room.databinding.ItemInvoiceBinding;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Objects;

public class InvoiceAdapter extends ListAdapter<Invoice, InvoiceAdapter.InvoiceViewHolder> {

    public interface OnInvoiceClickListener {
        void onExportPdf(Invoice invoice);
        void onMarkPaid(Invoice invoice);
        void onDeleteInvoice(Invoice invoice);
    }

    private final OnInvoiceClickListener listener;
    private final boolean isAdmin;

    public InvoiceAdapter(OnInvoiceClickListener listener, boolean isAdmin) {
        super(DIFF_CALLBACK);
        this.listener = listener;
        this.isAdmin = isAdmin;
    }

    private static final DiffUtil.ItemCallback<Invoice> DIFF_CALLBACK = new DiffUtil.ItemCallback<Invoice>() {
        @Override
        public boolean areItemsTheSame(@NonNull Invoice oldItem, @NonNull Invoice newItem) {
            return oldItem.getId() != null && oldItem.getId().equals(newItem.getId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Invoice oldItem, @NonNull Invoice newItem) {
            return oldItem.isPaid() == newItem.isPaid()
                    && Double.compare(oldItem.getTotalAmount(), newItem.getTotalAmount()) == 0
                    && Objects.equals(oldItem.getRoomNumber(), newItem.getRoomNumber())
                    && Objects.equals(oldItem.getCreatedDate(), newItem.getCreatedDate());
        }
    };

    @NonNull
    @Override
    public InvoiceViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        ItemInvoiceBinding binding = ItemInvoiceBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false);
        return new InvoiceViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(@NonNull InvoiceViewHolder holder, int position) {
        holder.bind(getItem(position), listener, isAdmin);
    }

    static class InvoiceViewHolder extends RecyclerView.ViewHolder {
        private final ItemInvoiceBinding binding;
        private final NumberFormat formatter = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));

        public InvoiceViewHolder(ItemInvoiceBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        public void bind(Invoice invoice, OnInvoiceClickListener listener, boolean isAdmin) {
            Context ctx = binding.getRoot().getContext();
            String roomName = (invoice.getRoomNumber() == null || invoice.getRoomNumber().isEmpty())
                    ? "Phòng ?" : "Phòng " + invoice.getRoomNumber();

            binding.tvTitle.setText("Hóa đơn Tháng " + invoice.getMonth() + "/" + invoice.getYear());
            binding.tvTotal.setText(String.format(new Locale("vi", "VN"), "%,.0fđ", invoice.getTotalAmount()));
            binding.tvCreatedDate.setText("Ngày lập: "
                    + (invoice.getCreatedDate() != null ? invoice.getCreatedDate() : "Chưa cập nhật"));
            binding.tvRoomName.setText(roomName);

            boolean paid = invoice.isPaid();
            int color = ContextCompat.getColor(ctx, paid ? R.color.status_green : R.color.status_red);
            int bg = ContextCompat.getColor(ctx, paid ? R.color.status_green_bg : R.color.status_red_bg);
            binding.tvStatus.setText(paid ? "ĐÃ THANH TOÁN"
                    : (isAdmin ? "CHƯA THANH TOÁN (BẤM ĐỔI)" : "CHƯA THANH TOÁN"));
            binding.tvStatus.setTextColor(color);
            binding.tvStatus.setBackgroundTintList(ColorStateList.valueOf(bg));

            binding.btnViewDetail.setOnClickListener(v -> showInvoiceDetailDialog(ctx, invoice, roomName));
            binding.btnExportPdf.setOnClickListener(v -> {
                if (listener != null) listener.onExportPdf(invoice);
            });

            if (isAdmin && !paid) {
                binding.tvStatus.setOnClickListener(v -> {
                    if (listener != null) listener.onMarkPaid(invoice);
                });
            } else {
                binding.tvStatus.setOnClickListener(null);
            }

            binding.getRoot().setOnLongClickListener(v -> {
                if (isAdmin && listener != null) {
                    new MaterialAlertDialogBuilder(ctx)
                            .setTitle("Xóa Hóa Đơn")
                            .setMessage("Bạn có chắc chắn muốn xóa " + binding.tvTitle.getText() + " của " + roomName + " không?")
                            .setPositiveButton("Xóa", (dialog, which) -> listener.onDeleteInvoice(invoice))
                            .setNegativeButton("Hủy", null)
                            .show();
                    return true;
                }
                return false;
            });
        }

        private void showInvoiceDetailDialog(Context context, Invoice invoice, String roomName) {
            DialogInvoiceDetailBinding d = DialogInvoiceDetailBinding.inflate(LayoutInflater.from(context));

            d.tvDetailTitle.setText("CHI TIẾT HÓA ĐƠN THÁNG " + invoice.getMonth() + "/" + invoice.getYear());
            d.tvDetailRoom.setText("Số phòng: " + roomName);
            d.tvDetailTenant.setText("Người ở: "
                    + (invoice.getTenantName() != null && !invoice.getTenantName().isEmpty()
                    ? invoice.getTenantName() : "Khách thuê"));
            d.tvDetailCreatedDate.setText("Ngày nộp / Ngày lập: "
                    + (invoice.getCreatedDate() != null ? invoice.getCreatedDate() : "N/A"));

            d.tvDetailRoomPrice.setText(formatter.format(invoice.getRoomAmount()));
            d.tvDetailElectricTotal.setText(formatter.format(invoice.getElectricityAmount()));
            d.tvDetailElectricUsage.setText("Thành tiền điện tiêu thụ trong tháng");
            d.tvDetailWaterTotal.setText(formatter.format(invoice.getWaterAmount()));
            d.tvDetailWaterUsage.setText("Thành tiền nước tiêu thụ trong tháng");
            d.tvDetailServiceFee.setText(formatter.format(invoice.getServiceAmount()));
            d.tvDetailTotal.setText(formatter.format(invoice.getTotalAmount()));

            new MaterialAlertDialogBuilder(context)
                    .setView(d.getRoot())
                    .setPositiveButton("Đóng", (dialog, which) -> dialog.dismiss())
                    .show();
        }
    }
}