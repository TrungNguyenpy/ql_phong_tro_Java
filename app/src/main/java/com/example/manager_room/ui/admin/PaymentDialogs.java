package com.example.manager_room.ui.admin;

import android.app.DatePickerDialog;
import android.content.Context;
import android.view.LayoutInflater;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.databinding.DialogRecordPaymentBinding;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.InvoiceCalculator;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** Hộp thoại ghi nhận thu và hoàn tác thu của hóa đơn (Phần 5A). */
public final class PaymentDialogs {
    private PaymentDialogs() { }

    public static String money(long v) {
        return String.format(new Locale("vi", "VN"), "%,d đ", v);
    }

    // ---------- Ghi nhận thu ----------
    // Số tiền mặc định = số còn nợ; ngày mặc định = hôm nay (không chọn được ngày tương lai).
    // Hộp thoại giữ nguyên khi còn lỗi nhập; onDone chạy sau khi ghi thành công.
    public static void showRecord(Fragment fragment, Invoice invoice, AdminViewModel vm, Runnable onDone) {
        Context ctx = fragment.requireContext();
        final long remaining = InvoiceCalculator.remaining(invoice);
        if (remaining <= 0) {
            toast(fragment, ctx.getString(R.string.inv_err_pay_already));
            return;
        }
        final SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        iso.setLenient(false);
        final String today = iso.format(new Date());
        final String[] chosenDate = {today};

        DialogRecordPaymentBinding b = DialogRecordPaymentBinding.inflate(LayoutInflater.from(ctx));
        b.tvPaySummary.setText(ctx.getString(R.string.pay_summary, invoice.getMonth(), invoice.getYear(),
                roomLabel(ctx, invoice), money(InvoiceCalculator.total(invoice.getTotalAmount())),
                money(remaining)));
        b.etPayAmount.setText(String.valueOf(remaining));
        b.etPayDate.setText(ContractHistoryBinder.formatDate(today));
        b.btnPayFull.setOnClickListener(v -> b.etPayAmount.setText(String.valueOf(remaining)));
        b.etPayDate.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            try {
                Date d = iso.parse(chosenDate[0]);
                if (d != null) cal.setTime(d);
            } catch (Exception ignored) {
                // giữ hôm nay
            }
            DatePickerDialog picker = new DatePickerDialog(ctx, (view, y, m, day) -> {
                chosenDate[0] = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, day);
                b.etPayDate.setText(ContractHistoryBinder.formatDate(chosenDate[0]));
                b.tilPayDate.setError(null);
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
            picker.getDatePicker().setMaxDate(System.currentTimeMillis());
            picker.show();
        });

        AlertDialog dialog = DialogUtils.showForm(new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.pay_title)
                .setView(b.getRoot())
                .setPositiveButton(R.string.pay_confirm, null)
                .setNegativeButton(R.string.action_cancel, null));

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            b.tilPayAmount.setError(null);
            b.tilPayDate.setError(null);

            long amount;
            try {
                amount = Long.parseLong(b.etPayAmount.getText().toString().trim());
            } catch (NumberFormatException e) {
                amount = 0;
            }
            if (amount <= 0) {
                b.tilPayAmount.setError(ctx.getString(R.string.inv_err_pay_nonpositive));
                b.etPayAmount.requestFocus();
                return;
            }
            if (amount > remaining) {
                b.tilPayAmount.setError(ctx.getString(R.string.inv_err_pay_exceeds, money(remaining)));
                b.etPayAmount.requestFocus();
                return;
            }
            if (chosenDate[0].compareTo(today) > 0) {
                b.tilPayDate.setError(ctx.getString(R.string.inv_err_pay_date_future));
                return;
            }
            final String method = b.rbPayTransfer.isChecked()
                    ? InvoiceCalculator.METHOD_TRANSFER : InvoiceCalculator.METHOD_CASH;

            v.setEnabled(false);
            vm.recordPayment(invoice.getId(), amount, chosenDate[0], method, new AdminViewModel.ActionCallback() {
                @Override
                public void onSuccess() {
                    dialog.dismiss();
                    toast(fragment, ctx.getString(R.string.pay_done));
                    if (onDone != null && fragment.isAdded()) onDone.run();
                }

                @Override
                public void onError(String error) {
                    v.setEnabled(true);
                    toast(fragment, error);
                }
            });
        });
    }

    // ---------- Hoàn tác thu ----------
    public static void showUndo(Fragment fragment, Invoice invoice, AdminViewModel vm) {
        Context ctx = fragment.requireContext();
        if (!InvoiceCalculator.canUndo(invoice)) {
            toast(fragment, ctx.getString(
                    InvoiceCalculator.METHOD_DEPOSIT.equals(invoice.getPayMethod())
                            ? R.string.inv_err_undo_deposit : R.string.inv_err_undo_nothing));
            return;
        }
        new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.undo_title)
                .setMessage(ctx.getString(R.string.undo_msg,
                        money(InvoiceCalculator.collected(invoice)),
                        ctx.getString(R.string.inv_title, invoice.getMonth(), invoice.getYear()),
                        roomLabel(ctx, invoice)))
                .setPositiveButton(R.string.undo_confirm, (d, w) ->
                        vm.undoPayment(invoice.getId(), new AdminViewModel.ActionCallback() {
                            @Override
                            public void onSuccess() {
                                toast(fragment, ctx.getString(R.string.undo_done));
                            }

                            @Override
                            public void onError(String error) {
                                toast(fragment, error);
                            }
                        }))
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private static String roomLabel(Context ctx, Invoice inv) {
        String n = inv.getRoomNumber();
        return n == null || n.isEmpty() ? ctx.getString(R.string.inv_room_unknown)
                : ctx.getString(R.string.inv_room, n);
    }

    private static void toast(Fragment f, String msg) {
        if (f.isAdded()) Toast.makeText(f.requireContext(), msg, Toast.LENGTH_SHORT).show();
    }
}
