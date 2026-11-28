package com.example.manager_room.ui.admin;

import android.content.Context;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.databinding.ItemRoomContractBinding;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

// Dựng danh sách lịch sử hợp đồng, dùng chung cho Chi tiết phòng và Chi tiết người thuê
public class ContractHistoryBinder {

    private ContractHistoryBinder() { }

    // titleIsRoom = true: tiêu đề là "Phòng X" (lịch sử của người thuê); false: tên người thuê (lịch sử của phòng)
    public static void render(ViewGroup container, List<Contract> contracts, boolean titleIsRoom) {
        render(container, contracts, titleIsRoom, null);
    }

    // Bấm vào một dòng hợp đồng (listener != null) để xem nội dung hợp đồng (Phần 4A)
    public interface OnContractClick {
        void onClick(Contract contract);
    }

    public static void render(ViewGroup container, List<Contract> contracts, boolean titleIsRoom,
                              OnContractClick listener) {
        Context ctx = container.getContext();
        LayoutInflater inflater = LayoutInflater.from(ctx);
        container.removeAllViews();
        boolean first = true;
        for (Contract c : contracts) {
            if (!first) {
                View divider = new View(ctx);
                divider.setBackgroundColor(ContextCompat.getColor(ctx, R.color.stroke_light));
                container.addView(divider, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
            first = false;
            container.addView(bindItem(ctx, inflater, container, c, titleIsRoom, listener));
        }
    }

    private static View bindItem(Context ctx, LayoutInflater inflater, ViewGroup parent, Contract c,
                                 boolean titleIsRoom, OnContractClick listener) {
        ItemRoomContractBinding item = ItemRoomContractBinding.inflate(inflater, parent, false);

        String title;
        if (titleIsRoom) {
            title = ctx.getString(R.string.rd_title, c.getRoomNumber() == null ? "" : c.getRoomNumber());
        } else {
            String name = c.getTenantName();
            title = name == null || name.isEmpty() ? ctx.getString(R.string.rd_tenant_unknown) : name;
        }
        item.tvHistTenant.setText(title);
        item.tvHistPeriod.setText(ctx.getString(R.string.rd_history_period,
                formatDate(c.getStartDate()), formatDate(c.getEndDate())));

        String ended = c.getEndedAt();
        if (ended != null && !ended.isEmpty()) {
            item.tvHistEnded.setText(ctx.getString(R.string.rd_history_ended, formatDate(ended)));
            item.tvHistEnded.setVisibility(View.VISIBLE);
        }
        if (c.getRenewCount() > 0) {
            item.tvHistRenew.setText(ctx.getString(R.string.hist_renewed, c.getRenewCount()));
            item.tvHistRenew.setVisibility(View.VISIBLE);
        }

        String st = c.getStatus() == null ? "" : c.getStatus();
        boolean active = "ACTIVE".equals(st);
        String settle = active ? "" : settlementText(ctx, c);
        if (!settle.isEmpty()) {
            item.tvHistSettle.setText(settle);
            item.tvHistSettle.setVisibility(View.VISIBLE);
        }

        applyStatus(ctx, item.tvHistStatus, st);

        if (listener != null) {
            TypedValue tv = new TypedValue();
            if (ctx.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                item.getRoot().setBackgroundResource(tv.resourceId);
            }
            item.getRoot().setOnClickListener(v -> listener.onClick(c));
        }
        return item.getRoot();
    }

    // Chỉ hiện khi hợp đồng có ghi quyết toán (hợp đồng trả phòng trước Phần 3B không có thì bỏ qua)
    public static String settlementText(Context ctx, Contract c) {
        double refund = c.getDepositRefund();
        double deductions = c.getDeductions();
        String note = c.getSettlementNote() == null ? "" : c.getSettlementNote().trim();
        if (refund == 0 && deductions == 0 && note.isEmpty()) return "";

        List<String> lines = new ArrayList<>();
        if (refund >= 0) {
            lines.add(ctx.getString(R.string.hist_settle_refund, money(refund)));
        } else {
            lines.add(ctx.getString(R.string.hist_settle_owed, money(-refund)));
        }
        if (deductions != 0) lines.add(ctx.getString(R.string.hist_settle_deductions, money(deductions)));
        if (!note.isEmpty()) lines.add(ctx.getString(R.string.hist_settle_note, note));
        return android.text.TextUtils.join("\n", lines);
    }

    public static String money(double v) {
        return String.format(new Locale("vi", "VN"), "%,.0fđ", v);
    }

    public static String formatDate(String iso) {
        if (iso == null) return "";
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso);
            return d != null ? new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(d) : iso;
        } catch (Exception e) {
            return iso;
        }
    }

    // Huy hiệu trạng thái hợp đồng (đang hiệu lực / hết hạn / đã chấm dứt), dùng chung với màn xem hợp đồng
    public static void applyStatus(Context ctx, TextView badge, String status) {
        int textRes, colorRes, bgRes;
        if ("ACTIVE".equals(status)) {
            textRes = R.string.rd_contract_status_active;
            colorRes = R.color.status_green;
            bgRes = R.color.status_green_bg;
        } else if ("EXPIRED".equals(status)) {
            textRes = R.string.rd_contract_status_expired;
            colorRes = R.color.status_warning;
            bgRes = R.color.status_warning_bg;
        } else {
            textRes = R.string.rd_contract_status_terminated;
            colorRes = R.color.text_secondary;
            bgRes = R.color.tonal_btn_bg;
        }
        badge.setText(textRes);
        badge.setTextColor(ContextCompat.getColor(ctx, colorRes));
        badge.setBackgroundTintList(ColorStateList.valueOf(ContextCompat.getColor(ctx, bgRes)));
    }
}
