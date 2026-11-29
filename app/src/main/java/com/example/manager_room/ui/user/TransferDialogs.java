package com.example.manager_room.ui.user;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.view.LayoutInflater;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.databinding.DialogTransferReportBinding;
import com.example.manager_room.ui.common.InvoiceStatusUi;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.TransferContent;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** Hộp thoại phía người thuê: báo đã chuyển khoản và xem hướng dẫn chuyển khoản (Phần 6A). */
public final class TransferDialogs {
    private TransferDialogs() { }

    public interface NoteCallback {
        void onSubmit(String note);
    }

    public static void showReport(Context ctx, Invoice invoice, NoteCallback callback) {
        DialogTransferReportBinding d = DialogTransferReportBinding.inflate(LayoutInflater.from(ctx));
        String suggestion = TransferContent.suggest(invoice.getRoomNumber(), invoice.getMonth(),
                invoice.getYear(), invoice.getTenantName());
        d.tvReportSummary.setText(ctx.getString(R.string.xfer_report_summary, invoice.getMonth(),
                invoice.getYear(), InvoiceStatusUi.money(InvoiceCalculator.remaining(invoice))));
        d.tvReportSuggestion.setText(suggestion);
        d.btnCopySuggestion.setOnClickListener(v -> copy(ctx, suggestion));

        AlertDialog dialog = DialogUtils.showForm(new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.xfer_report_title)
                .setView(d.getRoot())
                .setPositiveButton(R.string.xfer_report_send, null)
                .setNegativeButton(R.string.action_cancel, null));
        // Ghi đè để kiểm tra ghi chú mà không tự đóng hộp thoại khi sai
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String note = InvoiceCalculator.normalizeTransferNote(
                    d.etReportNote.getText() == null ? "" : d.etReportNote.getText().toString());
            if (!InvoiceCalculator.isValidTransferNote(note)) {
                d.tilReportNote.setError(ctx.getString(R.string.xfer_err_note_long, InvoiceCalculator.TRANSFER_NOTE_MAX));
                return;
            }
            d.tilReportNote.setError(null);
            dialog.dismiss();
            callback.onSubmit(note);
        });
    }

    public static void showGuide(Context ctx, String transferInfo) {
        String info = transferInfo == null ? "" : transferInfo.trim();
        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.xfer_guide_title)
                .setMessage(info.isEmpty() ? ctx.getString(R.string.xfer_guide_empty) : info)
                .setNegativeButton(R.string.xfer_close, null);
        if (!info.isEmpty()) {
            b.setPositiveButton(R.string.xfer_report_copy, (dlg, which) -> copy(ctx, info));
        }
        b.show();
    }

    static void copy(Context ctx, String text) {
        ClipboardManager cm = (ClipboardManager) ctx.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) return;
        cm.setPrimaryClip(ClipData.newPlainText("transfer", text));
        Toast.makeText(ctx, R.string.xfer_copied, Toast.LENGTH_SHORT).show();
    }
}
