package com.example.manager_room.ui.common;

import android.content.Context;
import android.content.res.ColorStateList;
import android.widget.TextView;

import androidx.annotation.ColorRes;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Issue;

/** Nhãn và màu dùng chung cho sự cố (người thuê và, ở 6C-2, chủ trọ). */
public final class IssueUi {
    private IssueUi() { }

    @StringRes
    public static int categoryRes(String category) {
        if (Issue.CAT_ELECTRIC.equals(category)) return R.string.issue_cat_electric;
        if (Issue.CAT_WATER.equals(category)) return R.string.issue_cat_water;
        if (Issue.CAT_DEVICE.equals(category)) return R.string.issue_cat_device;
        if (Issue.CAT_SECURITY.equals(category)) return R.string.issue_cat_security;
        return R.string.issue_cat_other;
    }

    @StringRes
    public static int statusRes(String status) {
        if (Issue.STATUS_IN_PROGRESS.equals(status)) return R.string.issue_status_in_progress;
        if (Issue.STATUS_DONE.equals(status)) return R.string.issue_status_done;
        if (Issue.STATUS_REJECTED.equals(status)) return R.string.issue_status_rejected;
        if (Issue.STATUS_CANCELLED.equals(status)) return R.string.issue_status_cancelled;
        return R.string.issue_status_open;
    }

    @ColorRes
    public static int statusColor(String status) {
        if (Issue.STATUS_IN_PROGRESS.equals(status)) return R.color.status_warning;
        if (Issue.STATUS_DONE.equals(status)) return R.color.status_green;
        if (Issue.STATUS_REJECTED.equals(status)) return R.color.status_red;
        if (Issue.STATUS_CANCELLED.equals(status)) return R.color.text_secondary;
        return R.color.primary_slate_blue;
    }

    @ColorRes
    public static int statusBg(String status) {
        if (Issue.STATUS_IN_PROGRESS.equals(status)) return R.color.status_warning_bg;
        if (Issue.STATUS_DONE.equals(status)) return R.color.status_green_bg;
        if (Issue.STATUS_REJECTED.equals(status)) return R.color.status_red_bg;
        if (Issue.STATUS_CANCELLED.equals(status)) return R.color.stroke_light;
        return R.color.primary_container;
    }

    public static void bindStatusBadge(Context ctx, TextView badge, String status) {
        badge.setText(statusRes(status));
        badge.setTextColor(ContextCompat.getColor(ctx, statusColor(status)));
        badge.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, statusBg(status))));
    }

    /** "yyyy-MM-dd HH:mm" -> "dd/MM/yyyy HH:mm" (dùng chung hàm của hóa đơn). */
    public static String time(String stamp) {
        return InvoiceStatusUi.formatStamp(stamp);
    }
}
