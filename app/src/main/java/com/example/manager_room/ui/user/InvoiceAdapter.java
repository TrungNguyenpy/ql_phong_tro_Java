package com.example.manager_room.ui.user;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.repository.MeterReadingRepository;
import com.example.manager_room.databinding.DialogInvoiceDetailBinding;
import com.example.manager_room.databinding.ItemInvoiceBinding;
import com.example.manager_room.ui.common.InvoiceStatusUi;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.InvoiceCalculator.Status;
import com.example.manager_room.util.MeterUsage;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.NumberFormat;
import java.util.Locale;
import java.util.Objects;

/**
 * Danh sách hóa đơn dùng chung cho Admin (isAdmin = true) và người thuê (chỉ đọc).
 * Trạng thái 4 mức (chưa thu / thu một phần / quá hạn / đã thu) tính bằng InvoiceCalculator,
 * "quá hạn" cần ngày thanh toán hằng tháng của chủ trọ: gọi setPayDay sau khi đọc settings/landlord.
 */
public class InvoiceAdapter extends ListAdapter<Invoice, InvoiceAdapter.InvoiceViewHolder> {

    public interface OnInvoiceClickListener {
        void onExportPdf(Invoice invoice);
        void onRecordPayment(Invoice invoice);   // Admin: ghi nhận thu (thay cho onMarkPaid cũ)
        void onUndoPayment(Invoice invoice);     // Admin: hoàn tác thu
        void onDeleteInvoice(Invoice invoice);

        // Phần 6A: mặc định không làm gì để các nơi cài đặt cũ không phải sửa
        default void onReportTransfer(Invoice invoice) { }        // Người thuê: "Tôi đã chuyển khoản"
        default void onCancelTransferReport(Invoice invoice) { }  // Người thuê: hủy báo
        default void onShowTransferGuide(Invoice invoice) { }     // Người thuê: xem hướng dẫn chuyển khoản
        default void onClearTransferReport(Invoice invoice) { }   // Admin: xóa báo của người thuê
        default void onRemind(Invoice invoice) { }                // Admin: nhắc thu tiền
    }

    private final OnInvoiceClickListener listener;
    private final boolean isAdmin;
    private String payDay = "";

    public InvoiceAdapter(OnInvoiceClickListener listener, boolean isAdmin) {
        super(DIFF_CALLBACK);
        this.listener = listener;
        this.isAdmin = isAdmin;
    }

    // Ngày thanh toán hằng tháng ("" = chưa cấu hình, không tính quá hạn)
    public void setPayDay(String payDay) {
        String v = payDay == null ? "" : payDay;
        if (v.equals(this.payDay)) return;
        this.payDay = v;
        notifyDataSetChanged();
    }

    private static final DiffUtil.ItemCallback<Invoice> DIFF_CALLBACK = new DiffUtil.ItemCallback<Invoice>() {
        @Override
        public boolean areItemsTheSame(@NonNull Invoice oldItem, @NonNull Invoice newItem) {
            return oldItem.getId() != null && oldItem.getId().equals(newItem.getId());
        }

        @Override
        public boolean areContentsTheSame(@NonNull Invoice oldItem, @NonNull Invoice newItem) {
            return oldItem.isPaid() == newItem.isPaid()
                    && Double.compare(oldItem.getPaidAmount(), newItem.getPaidAmount()) == 0
                    && Objects.equals(oldItem.getPaidAt(), newItem.getPaidAt())
                    && Objects.equals(oldItem.getPayMethod(), newItem.getPayMethod())
                    && Double.compare(oldItem.getTotalAmount(), newItem.getTotalAmount()) == 0
                    && oldItem.getMonth() == newItem.getMonth()
                    && oldItem.getYear() == newItem.getYear()
                    && Objects.equals(oldItem.getRoomNumber(), newItem.getRoomNumber())
                    && Objects.equals(oldItem.getCreatedDate(), newItem.getCreatedDate())
                    && Objects.equals(oldItem.getTransferReportedAt(), newItem.getTransferReportedAt())
                    && Objects.equals(oldItem.getTransferNote(), newItem.getTransferNote());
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
        holder.bind(getItem(position), listener, isAdmin, payDay);
    }

    static class InvoiceViewHolder extends RecyclerView.ViewHolder {
        private final ItemInvoiceBinding binding;
        private final NumberFormat formatter = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));

        public InvoiceViewHolder(ItemInvoiceBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        public void bind(Invoice invoice, OnInvoiceClickListener listener, boolean isAdmin, String payDay) {
            Context ctx = binding.getRoot().getContext();
            String roomName = roomLabel(ctx, invoice);
            Status status = InvoiceCalculator.status(invoice, payDay, InvoiceCalculator.today());
            long remaining = InvoiceCalculator.remaining(invoice);
            boolean canUndo = InvoiceCalculator.canUndo(invoice);

            binding.tvTitle.setText(ctx.getString(R.string.inv_title, invoice.getMonth(), invoice.getYear()));
            binding.tvTotal.setText(String.format(new Locale("vi", "VN"), "%,.0fđ", invoice.getTotalAmount()));
            binding.tvCreatedDate.setText(ctx.getString(R.string.inv_created,
                    invoice.getCreatedDate() != null ? invoice.getCreatedDate()
                            : ctx.getString(R.string.inv_created_unknown)));
            binding.tvRoomName.setText(roomName);

            InvoiceStatusUi.applyBadge(ctx, binding.tvStatus, status);

            // Hạn thanh toán (chỉ khi còn nợ và đã cấu hình ngày thanh toán)
            String due = InvoiceCalculator.dueDate(invoice, payDay);
            if (status != Status.PAID && due != null) {
                binding.tvDueInfo.setVisibility(View.VISIBLE);
                binding.tvDueInfo.setText(ctx.getString(R.string.inv_due, InvoiceStatusUi.formatDate(due)));
                binding.tvDueInfo.setTextColor(ContextCompat.getColor(ctx,
                        status == Status.OVERDUE ? R.color.status_warning : R.color.text_secondary));
            } else {
                binding.tvDueInfo.setVisibility(View.GONE);
            }

            String payLine = InvoiceStatusUi.paymentLine(ctx, invoice);
            binding.tvPaymentInfo.setVisibility(payLine.isEmpty() ? View.GONE : View.VISIBLE);
            binding.tvPaymentInfo.setText(payLine);

            InvoiceStatusUi.applyTransferBadge(ctx, binding.tvTransferBadge, binding.tvTransferNote, invoice);

            binding.btnViewDetail.setOnClickListener(v -> showInvoiceDetailDialog(ctx, invoice, roomName, status, payDay));
            binding.btnExportPdf.setOnClickListener(v -> {
                if (listener != null) listener.onExportPdf(invoice);
            });

            // Hành động của Admin: ghi nhận thu (còn nợ) / hoàn tác thu (đã có tiền thu, không phải trừ cọc)
            boolean showRecord = isAdmin && remaining > 0;
            boolean showUndo = isAdmin && canUndo;
            binding.llAdminActions.setVisibility(showRecord || showUndo ? View.VISIBLE : View.GONE);
            binding.btnRecordPayment.setVisibility(showRecord ? View.VISIBLE : View.GONE);
            binding.btnUndoPayment.setVisibility(showUndo ? View.VISIBLE : View.GONE);
            binding.btnRecordPayment.setOnClickListener(v -> {
                if (listener != null) listener.onRecordPayment(invoice);
            });
            binding.btnUndoPayment.setOnClickListener(v -> {
                if (listener != null) listener.onUndoPayment(invoice);
            });

            // Người thuê: báo / hủy báo chuyển khoản (chỉ khi còn nợ, khớp điều kiện của Security Rules)
            boolean canReport = !isAdmin && InvoiceCalculator.canReportTransfer(invoice);
            boolean reported = InvoiceCalculator.hasTransferReport(invoice);
            binding.llTenantActions.setVisibility(canReport ? View.VISIBLE : View.GONE);
            binding.btnReportTransfer.setVisibility(canReport && !reported ? View.VISIBLE : View.GONE);
            binding.btnCancelReport.setVisibility(canReport && reported ? View.VISIBLE : View.GONE);
            binding.btnTransferGuide.setVisibility(canReport ? View.VISIBLE : View.GONE);
            binding.btnReportTransfer.setOnClickListener(v -> {
                if (listener != null) listener.onReportTransfer(invoice);
            });
            binding.btnCancelReport.setOnClickListener(v -> {
                if (listener != null) listener.onCancelTransferReport(invoice);
            });
            binding.btnTransferGuide.setOnClickListener(v -> {
                if (listener != null) listener.onShowTransferGuide(invoice);
            });

            // Admin: nhắc thu tiền (còn nợ) và xóa báo chuyển khoản (có báo)
            boolean showRemind = isAdmin && remaining > 0;
            boolean showClear = isAdmin && InvoiceCalculator.showTransferReport(invoice);
            binding.llAdminRemind.setVisibility(showRemind || showClear ? View.VISIBLE : View.GONE);
            binding.btnRemind.setVisibility(showRemind ? View.VISIBLE : View.GONE);
            binding.btnClearReport.setVisibility(showClear ? View.VISIBLE : View.GONE);
            binding.btnRemind.setOnClickListener(v -> {
                if (listener != null) listener.onRemind(invoice);
            });
            binding.btnClearReport.setOnClickListener(v -> {
                if (listener != null) listener.onClearTransferReport(invoice);
            });

            binding.getRoot().setOnLongClickListener(v -> {
                if (!isAdmin || listener == null) return false;
                if (InvoiceCalculator.collected(invoice) > 0) {
                    // Hóa đơn đã có tiền thu không xóa được (Rules cũng chặn): phải hoàn tác thu trước
                    Toast.makeText(ctx, R.string.inv_err_delete_paid, Toast.LENGTH_SHORT).show();
                    return true;
                }
                new MaterialAlertDialogBuilder(ctx)
                        .setTitle(R.string.inv_delete_title)
                        .setMessage(ctx.getString(R.string.inv_delete_msg, binding.tvTitle.getText(), roomName))
                        .setPositiveButton(R.string.inv_delete_confirm, (dialog, which) -> listener.onDeleteInvoice(invoice))
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
                return true;
            });
        }

        private static String roomLabel(Context ctx, Invoice invoice) {
            return (invoice.getRoomNumber() == null || invoice.getRoomNumber().isEmpty())
                    ? ctx.getString(R.string.inv_room_unknown)
                    : ctx.getString(R.string.inv_room, invoice.getRoomNumber());
        }

        private void showInvoiceDetailDialog(Context context, Invoice invoice, String roomName,
                                             Status status, String payDay) {
            DialogInvoiceDetailBinding d = DialogInvoiceDetailBinding.inflate(LayoutInflater.from(context));

            d.tvDetailTitle.setText(context.getString(R.string.inv_detail_title, invoice.getMonth(), invoice.getYear()));
            d.tvDetailRoom.setText(context.getString(R.string.inv_detail_room, roomName));
            d.tvDetailTenant.setText(context.getString(R.string.inv_detail_tenant,
                    invoice.getTenantName() != null && !invoice.getTenantName().isEmpty()
                            ? invoice.getTenantName() : context.getString(R.string.inv_detail_tenant_default)));
            d.tvDetailCreatedDate.setText(context.getString(R.string.inv_detail_created,
                    invoice.getCreatedDate() != null ? invoice.getCreatedDate() : context.getString(R.string.inv_na)));

            d.tvDetailRoomPrice.setText(formatter.format(invoice.getRoomAmount()));
            d.tvDetailElectricTotal.setText(formatter.format(invoice.getElectricityAmount()));
            d.tvDetailElectricUsage.setText(R.string.inv_detail_electric_usage);
            d.tvDetailWaterTotal.setText(formatter.format(invoice.getWaterAmount()));
            d.tvDetailWaterUsage.setText(R.string.inv_detail_water_usage);
            d.tvDetailServiceFee.setText(formatter.format(invoice.getServiceAmount()));
            d.tvDetailTotal.setText(formatter.format(invoice.getTotalAmount()));

            // Thanh toán
            InvoiceStatusUi.applyBadge(context, d.tvDetailStatus, status);
            long collected = InvoiceCalculator.collected(invoice);
            d.tvDetailCollected.setText(InvoiceStatusUi.money(collected));
            d.tvDetailRemaining.setText(InvoiceStatusUi.money(InvoiceCalculator.remaining(invoice)));
            String paidAt = invoice.getPaidAt() == null ? "" : invoice.getPaidAt();
            d.tvDetailPaidAt.setText(collected <= 0 || paidAt.isEmpty()
                    ? context.getString(R.string.inv_na) : InvoiceStatusUi.formatDate(paidAt));
            String method = InvoiceStatusUi.methodLabel(context, invoice.getPayMethod());
            d.tvDetailMethod.setText(collected <= 0 || method.isEmpty() ? context.getString(R.string.inv_na) : method);
            String due = InvoiceCalculator.dueDate(invoice, payDay);
            d.tvDetailDue.setText(due == null ? context.getString(R.string.inv_due_none)
                    : InvoiceStatusUi.formatDate(due));

            // Báo chuyển khoản của người thuê (nếu có)
            if (InvoiceCalculator.showTransferReport(invoice)) {
                d.llDetailTransfer.setVisibility(View.VISIBLE);
                d.tvDetailTransfer.setText(InvoiceStatusUi.formatStamp(invoice.getTransferReportedAt()));
                String note = invoice.getTransferNote() == null ? "" : invoice.getTransferNote().trim();
                d.tvDetailTransferNote.setVisibility(note.isEmpty() ? View.GONE : View.VISIBLE);
                d.tvDetailTransferNote.setText(note);
            }

            androidx.appcompat.app.AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                    .setView(d.getRoot())
                    .setPositiveButton(R.string.rd_close, (dlg, which) -> dlg.dismiss())
                    .show();

            // Số cũ / số mới từ chỉ số điện nước gắn với hóa đơn (1 lượt đọc). Không đọc được
            // (không có quyền, hóa đơn cũ không gắn chỉ số, mất mạng...) thì giữ dòng chữ cũ.
            MeterReadingRepository.loadById(invoice.getMeterReadingId(), reading -> {
                if (reading == null || !dialog.isShowing()) return;
                d.tvDetailElectricUsage.setText(context.getString(R.string.inv_detail_reading_electric,
                        reading.getOldElectricity(), reading.getNewElectricity(), MeterUsage.electric(reading)));
                d.tvDetailWaterUsage.setText(context.getString(R.string.inv_detail_reading_water,
                        reading.getOldWater(), reading.getNewWater(), MeterUsage.water(reading)));
            });
        }
    }
}
