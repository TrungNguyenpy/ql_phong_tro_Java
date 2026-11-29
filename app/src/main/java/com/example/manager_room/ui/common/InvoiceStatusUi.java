package com.example.manager_room.ui.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.InvoiceCalculator.Status;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Nhãn, màu và dòng mô tả thanh toán của hóa đơn, dùng chung cho Admin, người thuê, hộp thoại chi tiết. */
public final class InvoiceStatusUi {
    private InvoiceStatusUi() { }

    @StringRes
    public static int labelRes(Status s) {
        switch (s) {
            case PAID:
                return R.string.inv_status_paid;
            case PARTIAL:
                return R.string.inv_status_partial;
            case OVERDUE:
                return R.string.inv_status_overdue;
            default:
                return R.string.inv_status_unpaid;
        }
    }

    @ColorRes
    public static int colorRes(Status s) {
        switch (s) {
            case PAID:
                return R.color.status_green;
            case PARTIAL:
                return R.color.stat_blue;
            case OVERDUE:
                return R.color.status_warning;
            default:
                return R.color.text_secondary;
        }
    }

    @ColorRes
    public static int bgRes(Status s) {
        switch (s) {
            case PAID:
                return R.color.status_green_bg;
            case PARTIAL:
                return R.color.stat_blue_bg;
            case OVERDUE:
                return R.color.status_warning_bg;
            default:
                return R.color.input_bg;
        }
    }

    public static void applyBadge(Context ctx, TextView badge, Status s) {
        badge.setText(labelRes(s));
        badge.setTextColor(ContextCompat.getColor(ctx, colorRes(s)));
        badge.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, bgRes(s))));
    }

    /** "yyyy-MM-dd HH:mm" -> "dd/MM/yyyy HH:mm"; sai định dạng thì trả nguyên chuỗi, null -> "". */
    public static String formatStamp(String stamp) {
        if (stamp == null) return "";
        if (!InvoiceCalculator.isValidTransferStamp(stamp)) return stamp;
        return stamp.substring(8, 10) + "/" + stamp.substring(5, 7) + "/" + stamp.substring(0, 4)
                + " " + stamp.substring(11);
    }

    /** Gắn nhãn "Đã báo chuyển khoản" (màu primary, dùng được cả chế độ tối) hoặc ẩn nếu không có báo. */
    public static void applyTransferBadge(Context ctx, TextView badge, TextView note, Invoice inv) {
        if (!InvoiceCalculator.showTransferReport(inv)) {
            badge.setVisibility(android.view.View.GONE);
            note.setVisibility(android.view.View.GONE);
            return;
        }
        badge.setVisibility(android.view.View.VISIBLE);
        badge.setText(ctx.getString(R.string.xfer_badge, formatStamp(inv.getTransferReportedAt())));
        String n = inv.getTransferNote();
        if (n == null || n.trim().isEmpty()) {
            note.setVisibility(android.view.View.GONE);
        } else {
            note.setVisibility(android.view.View.VISIBLE);
            note.setText(ctx.getString(R.string.xfer_note_line, n.trim()));
        }
    }

    public static String money(long v) {
        return String.format(new Locale("vi", "VN"), "%,dđ", v);
    }

    /** "" nếu hình thức rỗng/không rõ. */
    public static String methodLabel(Context ctx, String method) {
        if (InvoiceCalculator.METHOD_CASH.equals(method)) return ctx.getString(R.string.inv_method_cash);
        if (InvoiceCalculator.METHOD_TRANSFER.equals(method)) return ctx.getString(R.string.inv_method_transfer);
        if (InvoiceCalculator.METHOD_DEPOSIT.equals(method)) return ctx.getString(R.string.inv_method_deposit);
        return "";
    }

    /** "yyyy-MM-dd" -> "dd/MM/yyyy"; trả nguyên chuỗi nếu sai định dạng, "" nếu null. */
    public static String formatDate(String iso) {
        if (iso == null) return "";
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso);
            return d != null ? new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(d) : iso;
        } catch (Exception e) {
            return iso;
        }
    }

    /**
     * Dòng mô tả thanh toán ở thẻ hóa đơn: đã thu đủ -> "Đã thu đủ · 25/11/2026 · Tiền mặt"
     * (bỏ phần thiếu); còn nợ nhưng đã thu một phần -> "Đã thu 500.000đ · còn nợ 1.000.000đ";
     * chưa thu gì -> "" (ẩn dòng).
     */
    public static String paymentLine(Context ctx, Invoice inv) {
        long collected = InvoiceCalculator.collected(inv);
        long remaining = InvoiceCalculator.remaining(inv);
        if (collected <= 0) return "";
        if (remaining > 0) {
            return ctx.getString(R.string.inv_info_partial, money(collected), money(remaining));
        }
        StringBuilder sb = new StringBuilder(ctx.getString(R.string.inv_info_paid_full));
        if (inv.getPaidAt() != null && !inv.getPaidAt().isEmpty()) {
            sb.append(" · ").append(formatDate(inv.getPaidAt()));
        }
        String method = methodLabel(ctx, inv.getPayMethod());
        if (!method.isEmpty()) sb.append(" · ").append(method);
        return sb.toString();
    }
}
