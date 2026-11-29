package com.example.manager_room.ui.admin;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Issue;
import com.example.manager_room.databinding.DialogIssueAdminBinding;
import com.example.manager_room.ui.common.IssueUi;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.IssueLogic;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

/** Hộp thoại chủ trọ xử lý sự cố (Phần 6C-2): xem chi tiết, đổi trạng thái, phản hồi, gọi/SMS, xóa khi đã đóng. */
public final class IssueAdminDialogs {
    private IssueAdminDialogs() { }

    public static void show(Context ctx, AdminViewModel vm, Issue issue) {
        DialogIssueAdminBinding d = DialogIssueAdminBinding.inflate(LayoutInflater.from(ctx));
        IssueUi.bindStatusBadge(ctx, d.tvAdminIssueStatus, issue.getStatus());
        String room = issue.getRoomNumber().isEmpty() ? "-" : issue.getRoomNumber();
        String who = issue.getTenantName().isEmpty() ? ctx.getString(R.string.issue_admin_unknown_tenant) : issue.getTenantName();
        d.tvAdminIssueMeta.setText(ctx.getString(R.string.issue_admin_meta, who, room,
                ctx.getString(IssueUi.categoryRes(issue.getCategory())),
                ctx.getString(Issue.URGENCY_URGENT.equals(issue.getUrgency())
                        ? R.string.issue_urgency_urgent : R.string.issue_urgency_normal)));
        d.tvAdminIssueDesc.setText(issue.getDescription());
        StringBuilder times = new StringBuilder(ctx.getString(R.string.issue_detail_created, IssueUi.time(issue.getCreatedAt())));
        if (!issue.getResolvedAt().isEmpty()) {
            times.append('\n').append(ctx.getString(R.string.issue_detail_resolved, IssueUi.time(issue.getResolvedAt())));
        } else if (!issue.getUpdatedAt().equals(issue.getCreatedAt())) {
            times.append('\n').append(ctx.getString(R.string.issue_detail_updated, IssueUi.time(issue.getUpdatedAt())));
        }
        d.tvAdminIssueTimes.setText(times.toString());

        // Trạng thái chọn được: sự cố đã CANCELLED chỉ xem (người thuê đã hủy, Rules chặn sửa)
        boolean editable = !Issue.STATUS_CANCELLED.equals(issue.getStatus());
        d.llIssueEdit.setVisibility(editable ? View.VISIBLE : View.GONE);
        d.tvAdminIssueReadOnly.setVisibility(editable ? View.GONE : View.VISIBLE);
        final String[] selected = {issue.getStatus()};
        if (editable) {
            List<String> targets = IssueLogic.adminTargets(issue.getStatus());
            for (String t : targets) {
                RadioButton rb = new RadioButton(ctx);
                rb.setId(View.generateViewId());
                rb.setText(IssueUi.statusRes(t));
                rb.setMinHeight(ctx.getResources().getDimensionPixelSize(R.dimen.min_touch_target));
                rb.setTag(t);
                d.rgIssueStatus.addView(rb);
                if (t.equals(issue.getStatus())) rb.setChecked(true);
            }
            d.rgIssueStatus.setOnCheckedChangeListener((g, id) -> {
                View v = g.findViewById(id);
                if (v != null && v.getTag() instanceof String) selected[0] = (String) v.getTag();
            });
            d.etAdminNote.setText(issue.getAdminNote());
        }

        // SĐT người thuê: đọc 1 lần; lỗi hoặc không có thì tắt nút gọi/SMS
        d.tvAdminIssuePhone.setText(R.string.issue_admin_phone_loading);
        vm.loadTenantPhone(issue.getTenantId(), new AdminViewModel.PhoneCallback() {
            @Override
            public void onLoaded(String phone) {
                bindPhone(ctx, d, phone, issue);
            }

            @Override
            public void onError(String error) {
                d.tvAdminIssuePhone.setText(ctx.getString(R.string.remind_phone_error, error));
            }
        });

        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(ctx)
                .setTitle(issue.getTitle())
                .setView(d.getRoot())
                .setNegativeButton(R.string.xfer_close, null);
        if (editable) b.setPositiveButton(R.string.action_save, null);
        if (IssueLogic.canAdminDelete(issue)) b.setNeutralButton(R.string.issue_admin_delete, null);
        AlertDialog dialog = DialogUtils.showForm(b);

        if (editable) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String note = IssueLogic.normalize(d.etAdminNote.getText() == null ? "" : d.etAdminNote.getText().toString());
                if (!IssueLogic.isValidNote(note)) {
                    d.tilAdminNote.setError(ctx.getString(R.string.issue_err_note_long, IssueLogic.NOTE_MAX));
                    return;
                }
                d.tilAdminNote.setError(null);
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                vm.updateIssue(issue.getId(), selected[0], note, new AdminViewModel.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        if (dialog.isShowing()) dialog.dismiss();
                        Toast.makeText(ctx, R.string.issue_admin_saved, Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(String error) {
                        if (dialog.isShowing()) dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                        Toast.makeText(ctx, error, Toast.LENGTH_LONG).show();
                    }
                });
            });
        }
        if (IssueLogic.canAdminDelete(issue)) {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                    new MaterialAlertDialogBuilder(ctx)
                            .setTitle(R.string.issue_admin_delete_title)
                            .setMessage(R.string.issue_admin_delete_msg)
                            .setPositiveButton(R.string.issue_admin_delete, (dlg, w) ->
                                    vm.deleteIssue(issue.getId(), new AdminViewModel.ActionCallback() {
                                        @Override
                                        public void onSuccess() {
                                            if (dialog.isShowing()) dialog.dismiss();
                                            Toast.makeText(ctx, R.string.issue_admin_deleted, Toast.LENGTH_SHORT).show();
                                        }

                                        @Override
                                        public void onError(String error) {
                                            Toast.makeText(ctx, error, Toast.LENGTH_LONG).show();
                                        }
                                    }))
                            .setNegativeButton(R.string.action_cancel, null)
                            .show());
        }
    }

    private static void bindPhone(Context ctx, DialogIssueAdminBinding d, String phone, Issue issue) {
        if (phone == null || phone.isEmpty()) {
            d.tvAdminIssuePhone.setText(R.string.remind_no_phone);
            return;
        }
        d.tvAdminIssuePhone.setText(ctx.getString(R.string.remind_to, phone));
        d.btnIssueCall.setEnabled(true);
        d.btnIssueSms.setEnabled(true);
        d.btnIssueCall.setOnClickListener(v -> start(ctx, new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone))));
        d.btnIssueSms.setOnClickListener(v -> {
            Intent sms = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + phone));
            sms.putExtra("sms_body", ctx.getString(R.string.issue_admin_sms_body, issue.getTitle()));
            start(ctx, sms);
        });
    }

    private static void start(Context ctx, Intent intent) {
        try {
            ctx.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(ctx, R.string.remind_err_no_sms_app, Toast.LENGTH_LONG).show();
        }
    }
}
