package com.example.manager_room.ui.admin;

import android.content.Context;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.graphics.Typeface;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.databinding.DialogMoveOutBinding;
import com.example.manager_room.databinding.ItemFormFieldBinding;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.LandlordInfo;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// Hộp thoại tạo hợp đồng cho phòng trống (chuyển từ AdminRoomListFragment sang dùng ở Chi tiết phòng)
public class ContractDialogs {

    private ContractDialogs() { }

    public static void showAssign(Fragment fragment, RentalRoom room, List<UserProfile> tenants,
                                  List<Contract> activeContracts, AdminViewModel vm) {
        Context ctx = fragment.requireContext();
        if (tenants == null || tenants.isEmpty()) {
            toast(fragment, ctx.getString(R.string.cd_no_tenants));
            return;
        }
        // Mẫu Điều 9 mặc định lấy từ settings/landlord; lỗi mạng hoặc chưa cấu hình thì dùng mẫu trong strings.xml
        final LandlordInfo landlord = new LandlordInfo();
        landlord.load(() -> {
            if (!fragment.isAdded()) return;
            String t = landlord.get(LandlordInfo.DEFAULT_TERMS).trim();
            if (t.isEmpty()) t = fragment.requireContext().getString(R.string.cd_default_terms);
            showAssignDialog(fragment, room, tenants, activeContracts, vm, t);
        });
    }

    private static void showAssignDialog(Fragment fragment, RentalRoom room, List<UserProfile> tenants,
                                         List<Contract> activeContracts, AdminViewModel vm,
                                         String defaultTerms) {
        Context ctx = fragment.requireContext();

        // Bỏ người thuê đã có hợp đồng đang hiệu lực
        Set<String> busy = new HashSet<>();
        if (activeContracts != null) {
            for (Contract c : activeContracts) busy.add(c.getTenantId());
        }
        final List<UserProfile> candidates = new ArrayList<>();
        for (UserProfile u : tenants) {
            if (!busy.contains(u.getUid())) candidates.add(u);
        }
        if (candidates.isEmpty()) {
            toast(fragment, ctx.getString(R.string.cd_all_busy));
            return;
        }

        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, 0, pad, pad);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(container);

        TextView label = new TextView(ctx);
        label.setText(R.string.cd_label_tenant);
        label.setTypeface(label.getTypeface(), Typeface.BOLD);
        label.setPadding(0, 24, 0, 8);
        container.addView(label);

        List<String> names = new ArrayList<>();
        for (UserProfile u : candidates) {
            names.add(ctx.getString(R.string.cd_tenant_item, u.getFullName(), u.getPhone()));
        }
        Spinner spinnerTenant = new Spinner(ctx);
        ArrayAdapter<String> tenantAdapter = new ArrayAdapter<>(ctx,
                android.R.layout.simple_spinner_item, names);
        tenantAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerTenant.setAdapter(tenantAdapter);
        container.addView(spinnerTenant);

        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        Calendar cal = Calendar.getInstance();
        String today = f.format(cal.getTime());
        cal.add(Calendar.YEAR, 1);
        String nextYear = f.format(cal.getTime());

        ItemFormFieldBinding fStart = addField(fragment, container, R.string.cd_start, InputType.TYPE_CLASS_TEXT, today);
        ItemFormFieldBinding fEnd = addField(fragment, container, R.string.cd_end, InputType.TYPE_CLASS_TEXT, nextYear);
        ItemFormFieldBinding fDeposit = addField(fragment, container, R.string.cd_deposit, InputType.TYPE_CLASS_NUMBER,
                String.valueOf((long) room.getPrice()));
        ItemFormFieldBinding fTerms = addField(fragment, container, R.string.cd_terms,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, defaultTerms);

        DialogUtils.showForm(new MaterialAlertDialogBuilder(ctx)
                .setTitle(ctx.getString(R.string.cd_title, room.getRoomNumber()))
                .setView(scroll)
                .setPositiveButton(R.string.cd_create, (d, w) -> {
                    int pos = spinnerTenant.getSelectedItemPosition();
                    if (pos < 0) return;
                    String start = fStart.etFieldValue.getText().toString().trim();
                    String end = fEnd.etFieldValue.getText().toString().trim();
                    String depositStr = fDeposit.etFieldValue.getText().toString().trim();
                    String terms = fTerms.etFieldValue.getText().toString().trim();

                    if (!isValidDateRange(start, end)) {
                        toast(fragment, ctx.getString(R.string.cd_bad_dates));
                        return;
                    }
                    double deposit;
                    try {
                        deposit = depositStr.isEmpty() ? room.getPrice() : Double.parseDouble(depositStr);
                    } catch (NumberFormatException e) {
                        toast(fragment, ctx.getString(R.string.cd_bad_deposit));
                        return;
                    }

                    vm.createContract(room.getId(), room.getRoomNumber(), candidates.get(pos),
                            start, end, room.getPrice(), deposit, terms,
                            new AdminViewModel.ActionCallback() {
                                @Override
                                public void onSuccess() {
                                    toast(fragment, ctx.getString(R.string.cd_done, room.getRoomNumber()));
                                }

                                @Override
                                public void onError(String error) {
                                    toast(fragment, error);
                                }
                            });
                })
                .setNegativeButton(R.string.action_cancel, null));
    }

    // ---------- Gia hạn hợp đồng (Phần 3B) ----------
    // Gia hạn ngay trên hợp đồng ACTIVE: ngày kết thúc mới (sau ngày hết hạn hiện tại và sau hôm nay) + giá thuê.
    // Dialog giữ nguyên khi còn lỗi nhập liệu; onDone chạy sau khi lưu thành công.
    public static void showRenew(Fragment fragment, Contract contract, AdminViewModel vm, Runnable onDone) {
        Context ctx = fragment.requireContext();
        final SimpleDateFormat iso = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        iso.setLenient(false);
        final String today = iso.format(new Date());
        final String oldEnd = contract.getEndDate() == null ? "" : contract.getEndDate();

        // Gợi ý: thêm 1 năm kể từ ngày muộn hơn giữa hạn hiện tại và hôm nay
        Calendar cal = Calendar.getInstance();
        try {
            Date end = oldEnd.isEmpty() ? null : iso.parse(oldEnd);
            if (end != null && end.after(cal.getTime())) cal.setTime(end);
        } catch (Exception ignored) {
            // giữ hôm nay
        }
        cal.add(Calendar.YEAR, 1);

        int pad = (int) (20 * ctx.getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, 0, pad, pad);
        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(container);

        TextView info = new TextView(ctx);
        info.setText(ctx.getString(R.string.rn_current_end, ContractHistoryBinder.formatDate(oldEnd))
                + "\n" + ctx.getString(R.string.rn_hint));
        info.setPadding(0, 16, 0, 0);
        container.addView(info);

        ItemFormFieldBinding fEnd = addField(fragment, container, R.string.rn_end,
                InputType.TYPE_CLASS_TEXT, iso.format(cal.getTime()));
        ItemFormFieldBinding fPrice = addField(fragment, container, R.string.rn_price,
                InputType.TYPE_CLASS_NUMBER, String.valueOf((long) contract.getRentalPrice()));

        AlertDialog dialog = DialogUtils.showForm(new MaterialAlertDialogBuilder(ctx)
                .setTitle(ctx.getString(R.string.rn_title, contract.getRoomNumber()))
                .setView(scroll)
                .setPositiveButton(R.string.rn_confirm, null)
                .setNegativeButton(R.string.action_cancel, null));

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String newEnd = fEnd.etFieldValue.getText().toString().trim();
            String priceStr = fPrice.etFieldValue.getText().toString().trim();

            try {
                if (iso.parse(newEnd) == null) throw new IllegalArgumentException();
            } catch (Exception e) {
                fEnd.etFieldValue.setError(ctx.getString(R.string.rn_err_date_format));
                fEnd.etFieldValue.requestFocus();
                return;
            }
            if (newEnd.compareTo(today) <= 0 || (!oldEnd.isEmpty() && newEnd.compareTo(oldEnd) <= 0)) {
                fEnd.etFieldValue.setError(ctx.getString(R.string.rn_err_not_after));
                fEnd.etFieldValue.requestFocus();
                return;
            }
            double price;
            try {
                price = Double.parseDouble(priceStr);
            } catch (NumberFormatException e) {
                price = 0;
            }
            if (price <= 0) {
                fPrice.etFieldValue.setError(ctx.getString(R.string.rn_err_price));
                fPrice.etFieldValue.requestFocus();
                return;
            }

            v.setEnabled(false);
            vm.renewContract(contract.getId(), newEnd, price, new AdminViewModel.ActionCallback() {
                @Override
                public void onSuccess() {
                    dialog.dismiss();
                    toast(fragment, ctx.getString(R.string.rn_done, ContractHistoryBinder.formatDate(newEnd)));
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

    // ---------- Trả phòng và quyết toán cọc (Phần 3B) ----------
    // onCreateInvoice: người dùng chọn "Lập hóa đơn" khi chưa có hóa đơn kỳ hiện tại (dialog đóng, màn gọi tự điều hướng)
    // onDone: chạy sau khi trả phòng thành công
    public static void showMoveOut(Fragment fragment, Contract contract, AdminViewModel.MoveOutInfo info,
                                   AdminViewModel vm, Runnable onCreateInvoice, Runnable onDone) {
        Context ctx = fragment.requireContext();
        DialogMoveOutBinding b = DialogMoveOutBinding.inflate(LayoutInflater.from(ctx));

        final String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        final String endDate = contract.getEndDate();
        final boolean reachedEnd = endDate != null && !endDate.isEmpty() && today.compareTo(endDate) >= 0;

        b.tvMoSummary.setText(ctx.getString(R.string.mo_summary, contract.getTenantName(),
                ContractHistoryBinder.money(contract.getDeposit()), info.unpaidCount,
                ContractHistoryBinder.money(info.unpaidTotal)));
        b.tvMoStatusNote.setText(reachedEnd ? R.string.mo_status_expired : R.string.mo_status_terminated);
        b.cbMoApplyUnpaid.setVisibility(info.unpaidCount > 0 ? View.VISIBLE : View.GONE);
        b.llMoNoInvoice.setVisibility(info.hasCurrentInvoice ? View.GONE : View.VISIBLE);

        Runnable refresh = () -> {
            double refund = moveOutRefund(contract, info, b.cbMoApplyUnpaid.isChecked(),
                    b.etMoDeductions.getText().toString());
            // Cảnh báo: tổng khoản trừ (hóa đơn chưa thu + khấu trừ khác) vượt tiền cọc
            if (refund < 0) {
                b.tvMoWarning.setText(ctx.getString(R.string.mo_warn_over_deposit,
                        ContractHistoryBinder.money(contract.getDeposit() - refund),
                        ContractHistoryBinder.money(contract.getDeposit()),
                        ContractHistoryBinder.money(-refund)));
                b.tvMoWarning.setVisibility(View.VISIBLE);
            } else {
                b.tvMoWarning.setVisibility(View.GONE);
            }
            StringBuilder sb = new StringBuilder(refund >= 0
                    ? ctx.getString(R.string.mo_result_refund, ContractHistoryBinder.money(refund))
                    : ctx.getString(R.string.mo_result_owed, ContractHistoryBinder.money(-refund)));
            if (info.unpaidCount > 0 && !b.cbMoApplyUnpaid.isChecked()) {
                sb.append('\n').append(ctx.getString(R.string.mo_result_unpaid_left,
                        info.unpaidCount, ContractHistoryBinder.money(info.unpaidTotal)));
            }
            b.tvMoResult.setText(sb.toString());
        };
        b.etMoDeductions.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int c, int a) { }

            @Override
            public void afterTextChanged(Editable s) {
                b.tilMoDeductions.setError(null);
                refresh.run();
            }
        });
        b.cbMoApplyUnpaid.setOnCheckedChangeListener((v, checked) -> refresh.run());
        refresh.run();

        AlertDialog dialog = DialogUtils.showForm(new MaterialAlertDialogBuilder(ctx)
                .setTitle(ctx.getString(R.string.move_out_title, contract.getRoomNumber()))
                .setView(b.getRoot())
                .setPositiveButton(R.string.move_out_confirm, null)
                .setNegativeButton(R.string.action_cancel, null));

        b.btnMoCreateInvoice.setOnClickListener(v -> {
            dialog.dismiss();
            if (onCreateInvoice != null) onCreateInvoice.run();
        });

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double ded = parseMoney(b.etMoDeductions.getText().toString());
            if (Double.isNaN(ded) || ded < 0) {
                b.tilMoDeductions.setError(ctx.getString(R.string.mo_err_deductions));
                return;
            }
            final boolean apply = b.cbMoApplyUnpaid.getVisibility() == View.VISIBLE && b.cbMoApplyUnpaid.isChecked();
            final String note = b.etMoNote.getText().toString();
            Runnable go = () -> {
                v.setEnabled(false);
                vm.terminateContract(contract.getRoomId(), contract.getId(), ded,
                        note, apply, info.unpaidInvoiceIds,
                        new AdminViewModel.ActionCallback() {
                            @Override
                            public void onSuccess() {
                                dialog.dismiss();
                                toast(fragment, ctx.getString(R.string.move_out_done));
                                if (onDone != null && fragment.isAdded()) onDone.run();
                            }

                            @Override
                            public void onError(String error) {
                                v.setEnabled(true);
                                toast(fragment, error);
                            }
                        });
            };

            // Khoản trừ vượt tiền cọc (hoàn cọc âm): hỏi lại trước khi trả phòng (không chặn cứng)
            Runnable checkOwed = () -> {
                double refund = moveOutRefund(contract, info, apply, b.etMoDeductions.getText().toString());
                if (refund < 0) {
                    new MaterialAlertDialogBuilder(ctx)
                            .setTitle(R.string.mo_confirm_owed_title)
                            .setMessage(ctx.getString(R.string.mo_confirm_owed_msg, ContractHistoryBinder.money(-refund)))
                            .setPositiveButton(R.string.mo_confirm_owed_yes, (d, w) -> go.run())
                            .setNegativeButton(R.string.action_cancel, null)
                            .show();
                } else {
                    go.run();
                }
            };

            // Chưa có hóa đơn kỳ hiện tại: sau khi trả phòng hợp đồng chấm dứt nên Rules không cho lập hóa đơn
            // cuối kỳ nữa. Hỏi lại trước (không chặn cứng, vì có thể đã thu ngoài app).
            if (!info.hasCurrentInvoice) {
                new MaterialAlertDialogBuilder(ctx)
                        .setTitle(R.string.mo_confirm_noinv_title)
                        .setMessage(R.string.mo_confirm_noinv_msg)
                        .setPositiveButton(R.string.mo_confirm_noinv_yes, (d, w) -> checkOwed.run())
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            } else {
                checkOwed.run();
            }
        });
    }

    // Hoàn cọc = cọc - hóa đơn chưa thu được trừ vào cọc - khấu trừ khác (âm = người thuê còn thiếu)
    private static double moveOutRefund(Contract contract, AdminViewModel.MoveOutInfo info,
                                        boolean applyUnpaid, String deductionsText) {
        double ded = parseMoney(deductionsText);
        double applied = applyUnpaid ? info.unpaidTotal : 0;
        return contract.getDeposit() - applied - (Double.isNaN(ded) ? 0 : ded);
    }

    // Rỗng = 0; số không hợp lệ = NaN
    private static double parseMoney(String s) {
        String t = s == null ? "" : s.trim();
        if (t.isEmpty()) return 0;
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    private static ItemFormFieldBinding addField(Fragment fragment, LinearLayout container, int labelRes,
                                                 int inputType, String value) {
        ItemFormFieldBinding f = ItemFormFieldBinding.inflate(fragment.getLayoutInflater(), container, false);
        f.tvFieldLabel.setText(labelRes);
        f.etFieldValue.setInputType(inputType);
        f.etFieldValue.setText(value);
        container.addView(f.getRoot());
        return f;
    }

    private static boolean isValidDateRange(String start, String end) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setLenient(false);
            Date s = f.parse(start);
            Date e = f.parse(end);
            return s != null && e != null && e.after(s);
        } catch (Exception ex) {
            return false;
        }
    }

    private static void toast(Fragment fragment, String message) {
        if (fragment.isAdded()) Toast.makeText(fragment.requireContext(), message, Toast.LENGTH_SHORT).show();
    }
}
