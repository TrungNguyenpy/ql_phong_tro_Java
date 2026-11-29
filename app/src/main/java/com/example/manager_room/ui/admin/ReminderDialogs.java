package com.example.manager_room.ui.admin;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.databinding.DialogRemindBinding;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.LandlordInfo;
import com.example.manager_room.util.ReminderMessageBuilder;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/**
 * "Nhắc thu tiền" (Phần 6A): soạn sẵn tin nhắn, chủ trọ sửa được rồi gửi bằng SMS của máy hoặc chia sẻ
 * qua ứng dụng khác. Ứng dụng không tự gửi gì, không cần quyền SEND_SMS và không tốn dịch vụ trả phí
 * (cước SMS, nếu có, do nhà mạng của chủ trọ tính).
 */
public final class ReminderDialogs {
    private ReminderDialogs() { }

    public static ReminderMessageBuilder.Templates templates(Context ctx) {
        return new ReminderMessageBuilder.Templates(
                ctx.getString(R.string.remind_msg_normal), ctx.getString(R.string.remind_msg_overdue),
                ctx.getString(R.string.remind_msg_nodue), ctx.getString(R.string.remind_msg_sign),
                ctx.getString(R.string.remind_default_name));
    }

    /** Đọc SĐT người thuê (1 lượt đọc) rồi mở hộp thoại; lỗi đọc thì vẫn mở, chỉ còn nút Chia sẻ. */
    public static void show(Context ctx, AdminViewModel vm, Invoice invoice, LandlordInfo landlord, String payDay) {
        vm.loadTenantPhone(invoice.getTenantId(), new AdminViewModel.PhoneCallback() {
            @Override
            public void onLoaded(String phone) {
                showDialog(ctx, invoice, landlord, payDay, phone, null);
            }

            @Override
            public void onError(String error) {
                showDialog(ctx, invoice, landlord, payDay, "", error);
            }
        });
    }

    private static void showDialog(Context ctx, Invoice invoice, LandlordInfo landlord, String payDay,
                                   String phone, String phoneError) {
        boolean overdue = InvoiceCalculator.status(invoice, payDay, InvoiceCalculator.today())
                == InvoiceCalculator.Status.OVERDUE;
        String message = ReminderMessageBuilder.build(templates(ctx), invoice.getTenantName(),
                invoice.getRoomNumber(), invoice.getMonth(), invoice.getYear(),
                InvoiceCalculator.remaining(invoice), InvoiceCalculator.dueDate(invoice, payDay),
                overdue, landlord.get(LandlordInfo.NAME));

        DialogRemindBinding d = DialogRemindBinding.inflate(LayoutInflater.from(ctx));
        if (!phone.isEmpty()) {
            d.tvRemindPhone.setText(ctx.getString(R.string.remind_to, phone));
        } else if (phoneError != null) {
            d.tvRemindPhone.setText(ctx.getString(R.string.remind_phone_error, phoneError));
        } else {
            d.tvRemindPhone.setText(R.string.remind_no_phone);
        }
        d.etRemindMessage.setText(message);
        updateCounter(ctx, d);
        d.etRemindMessage.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                d.tilRemindMessage.setError(null);
                updateCounter(ctx, d);
            }
        });

        AlertDialog dialog = DialogUtils.showForm(new MaterialAlertDialogBuilder(ctx)
                .setTitle(R.string.remind_title)
                .setView(d.getRoot())
                .setPositiveButton(R.string.remind_btn_sms, null)
                .setNeutralButton(R.string.remind_btn_share, null)
                .setNegativeButton(R.string.xfer_close, null));

        // Không có SĐT hợp lệ thì tắt nút SMS (chỉ chia sẻ được)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(!phone.isEmpty());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String text = currentText(d);
            if (text.isEmpty()) {
                d.tilRemindMessage.setError(ctx.getString(R.string.remind_empty_message));
                return;
            }
            Intent sms = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + phone));
            sms.putExtra("sms_body", text);
            try {
                ctx.startActivity(sms);
                dialog.dismiss();
            } catch (ActivityNotFoundException e) {
                Toast.makeText(ctx, R.string.remind_err_no_sms_app, Toast.LENGTH_LONG).show();
            }
        });
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            String text = currentText(d);
            if (text.isEmpty()) {
                d.tilRemindMessage.setError(ctx.getString(R.string.remind_empty_message));
                return;
            }
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT, text);
            try {
                ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.remind_share_chooser)));
                dialog.dismiss();
            } catch (ActivityNotFoundException e) {
                Toast.makeText(ctx, R.string.remind_err_no_share_app, Toast.LENGTH_LONG).show();
            }
        });
    }

    private static String currentText(DialogRemindBinding d) {
        return d.etRemindMessage.getText() == null ? "" : d.etRemindMessage.getText().toString().trim();
    }

    private static void updateCounter(Context ctx, DialogRemindBinding d) {
        String text = currentText(d);
        d.tvRemindCounter.setText(ctx.getString(R.string.remind_counter, text.length(),
                ReminderMessageBuilder.smsSegments(text)));
    }
}
