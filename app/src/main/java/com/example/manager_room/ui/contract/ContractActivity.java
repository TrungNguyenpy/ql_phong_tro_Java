package com.example.manager_room.ui.contract;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.ContractRepository;
import com.example.manager_room.databinding.ActivityContractBinding;
import com.example.manager_room.databinding.ItemFormFieldBinding;
import com.example.manager_room.ui.admin.ContractHistoryBinder;
import com.example.manager_room.util.ContractDates;
import com.example.manager_room.util.ContractTextBuilder;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.LandlordInfo;
import com.example.manager_room.util.PdfActions;
import com.example.manager_room.util.PdfExporter;
import com.example.manager_room.util.PdfFileNames;
import com.example.manager_room.util.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Xem một hợp đồng. Mở theo EXTRA_CONTRACT_ID (mọi hợp đồng, kể cả đã kết thúc) hoặc theo EXTRA_ROOM_ID
 * (hợp đồng đang hiệu lực của phòng, cách mở cũ vẫn dùng được).
 */
public class ContractActivity extends AppCompatActivity {
    public static final String EXTRA_ROOM_ID = "roomId";
    public static final String EXTRA_CONTRACT_ID = "contractId";

    private ActivityContractBinding binding;
    private ContractTextBuilder.Data data;
    private LandlordInfo landlord;
    private String roomId = "";
    private String contractId = "";
    private boolean isAdmin;
    // Phải khởi tạo ở field (registerForActivityResult trước khi STARTED)
    private final PdfActions pdfActions = new PdfActions(this);

    public static Intent intentFor(Context context, String contractId) {
        Intent intent = new Intent(context, ContractActivity.class);
        intent.putExtra(EXTRA_CONTRACT_ID, contractId);
        return intent;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityContractBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        String extra = getIntent().getStringExtra(EXTRA_ROOM_ID);
        roomId = extra == null ? "" : extra;
        String idExtra = getIntent().getStringExtra(EXTRA_CONTRACT_ID);
        contractId = idExtra == null ? "" : idExtra;
        landlord = new LandlordInfo();
        isAdmin = "ADMIN".equals(new SessionManager(this).getRole());

        binding.stateContract.setContentView(binding.contentContract);

        binding.toolbarContract.setNavigationOnClickListener(v -> finish());
        binding.toolbarContract.inflateMenu(R.menu.contract_menu);
        binding.toolbarContract.getMenu().findItem(R.id.action_edit_contract).setVisible(false);
        binding.toolbarContract.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_edit_contract) {
                showEditContractDialog();
                return true;
            }
            return false;
        });

        binding.btnEditLandlord.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        binding.btnEditLandlord.setOnClickListener(v -> showLandlordDialog());
        binding.btnExportContract.setOnClickListener(v -> exportPdf());

        start();
    }

    private void start() {
        binding.stateContract.showLoading();
        binding.barContract.setVisibility(View.GONE);
        // Tải thông tin chủ trọ trước, rồi tải hợp đồng
        landlord.load(this::loadContract);
    }

    private boolean gone() {
        return isFinishing() || isDestroyed();
    }

    private void loadContract() {
        if (gone()) return;
        FirebaseUser fu = FirebaseAuth.getInstance().getCurrentUser();
        // Người thuê chỉ được đọc hợp đồng của chính mình
        String tenantFilter = isAdmin ? null : (fu != null ? fu.getUid() : "");

        ContractRepository.LoadCallback callback = new ContractRepository.LoadCallback() {
            @Override
            public void onLoaded(Contract contract, RentalRoom room, UserProfile tenant) {
                if (gone()) return;
                data = new ContractTextBuilder.Data();
                data.contract = contract;
                data.room = room;
                data.tenantUser = tenant;
                data.landlord = landlord;
                binding.stateContract.showContent();
                binding.barContract.setVisibility(View.VISIBLE);
                render();
            }

            @Override
            public void onError(String message) {
                if (gone()) return;
                binding.barContract.setVisibility(View.GONE);
                binding.stateContract.showErrorMessage(message, ContractActivity.this::start);
            }
        };

        if (!contractId.isEmpty()) {
            ContractRepository.loadById(contractId, tenantFilter, callback);
        } else {
            ContractRepository.loadByRoom(roomId, tenantFilter, callback);
        }
    }

    // Vẽ lại phần tóm tắt, cảnh báo, quyết toán và nội dung hợp đồng
    private void render() {
        Contract c = data.contract;
        String status = c.getStatus() == null ? "" : c.getStatus();
        boolean active = "ACTIVE".equals(status);

        binding.tvContractRoom.setText(getString(R.string.ct_summary_room,
                data.room.getRoomNumber() == null ? "" : data.room.getRoomNumber()));
        ContractHistoryBinder.applyStatus(this, binding.tvContractStatus, status);
        binding.tvContractPeriod.setText(getString(R.string.ct_summary_period,
                ContractHistoryBinder.formatDate(c.getStartDate()), ContractHistoryBinder.formatDate(c.getEndDate())));
        binding.tvContractMoney.setText(getString(R.string.ct_summary_money,
                ContractHistoryBinder.money(c.getRentalPrice()), ContractHistoryBinder.money(c.getDeposit())));

        // Cảnh báo sắp hết hạn (trong 30 ngày) hoặc quá hạn: chỉ hợp đồng đang hiệu lực
        String warning = "";
        if (active) {
            Integer days = ContractDates.daysLeft(c.getEndDate());
            String end = ContractHistoryBinder.formatDate(c.getEndDate());
            if (days != null && days < 0) {
                warning = getString(R.string.ct_expiry_overdue, -days, end);
            } else if (days != null && days == 0) {
                warning = getString(R.string.ct_expiry_today, end);
            } else if (days != null && days <= ContractDates.EXPIRING_DAYS) {
                warning = getString(R.string.ct_expiry_days, days, end);
            }
        }
        binding.tvContractExpiry.setText(warning);
        binding.tvContractExpiry.setVisibility(warning.isEmpty() ? View.GONE : View.VISIBLE);

        // Hợp đồng đã kết thúc: bản quyết toán cọc + ghi chú "dùng thông tin hiện tại"
        binding.cardContractSettle.setVisibility(active ? View.GONE : View.VISIBLE);
        if (!active) {
            StringBuilder sb = new StringBuilder();
            String ended = c.getEndedAt();
            if (ended != null && !ended.isEmpty()) {
                sb.append(getString(R.string.ct_settle_ended, ContractHistoryBinder.formatDate(ended))).append('\n');
            }
            String settle = ContractHistoryBinder.settlementText(this, c);
            sb.append(settle.isEmpty() ? getString(R.string.ct_settle_none) : settle);
            binding.tvContractSettle.setText(sb.toString());
        }

        // Chỉ sửa được hợp đồng đang hiệu lực
        binding.toolbarContract.getMenu().findItem(R.id.action_edit_contract).setVisible(isAdmin && active);

        binding.tvContractBody.setText(ContractTextBuilder.build(data));
    }

    private void exportPdf() {
        if (data == null) {
            Toast.makeText(this, R.string.ct_no_data, Toast.LENGTH_SHORT).show();
            return;
        }
        String name = PdfFileNames.contract(data.room.getRoomNumber(), data.contract.getStartDate());
        try {
            File file = PdfExporter.exportContractToPdf(this, ContractTextBuilder.build(data), name);
            pdfActions.show(file);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.pdf_error,
                    e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()), Toast.LENGTH_LONG).show();
        }
    }

    private LinearLayout newContainer() {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(pad, 0, pad, pad);
        return container;
    }

    private void showLandlordDialog() {
        String[] keys = {LandlordInfo.NAME, LandlordInfo.CCCD, LandlordInfo.PHONE, LandlordInfo.ADDRESS,
                LandlordInfo.PROPERTY, LandlordInfo.PAY_DAY, LandlordInfo.ELEC, LandlordInfo.WATER,
                LandlordInfo.SERVICE, LandlordInfo.DEFAULT_TERMS, LandlordInfo.TRANSFER_INFO};
        String[] labels = {getString(R.string.ct_ll_name), getString(R.string.ct_ll_cccd),
                getString(R.string.ct_ll_phone), getString(R.string.ct_ll_address),
                getString(R.string.ct_ll_property), getString(R.string.ct_ll_pay_day),
                getString(R.string.ct_ll_elec), getString(R.string.ct_ll_water),
                getString(R.string.landlord_service_fee_label),
                getString(R.string.ct_ll_default_terms),
                getString(R.string.ct_ll_transfer_info)};
        int[] types = {InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
                InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_TEXT,
                InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE};

        LinearLayout container = newContainer();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);

        List<ItemFormFieldBinding> fields = new ArrayList<>();
        for (int i = 0; i < keys.length; i++) {
            ItemFormFieldBinding f = ItemFormFieldBinding.inflate(getLayoutInflater(), container, false);
            f.tvFieldLabel.setText(labels[i]);
            f.etFieldValue.setInputType(types[i]);
            if (LandlordInfo.TRANSFER_INFO.equals(keys[i])) {
                // Giới hạn 500 ký tự ngay lúc nhập (không bị mất nội dung khi hộp thoại đóng lại)
                f.etFieldValue.setFilters(new android.text.InputFilter[]{
                        new android.text.InputFilter.LengthFilter(LandlordInfo.TRANSFER_INFO_MAX)});
            }
            f.etFieldValue.setText(landlord.get(keys[i]));
            container.addView(f.getRoot());
            fields.add(f);
        }

        DialogUtils.showForm(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.ct_ll_title)
                .setView(scroll)
                .setPositiveButton(R.string.action_save, (dialog, which) -> {
                    Map<String, String> newValues = new HashMap<>();
                    for (int i = 0; i < keys.length; i++) {
                        newValues.put(keys[i], fields.get(i).etFieldValue.getText().toString().trim());
                    }
                    landlord.save(newValues, new LandlordInfo.SaveCallback() {
                        @Override
                        public void onSuccess() {
                            if (gone()) return;
                            if (data != null) render();
                            Toast.makeText(ContractActivity.this, R.string.ct_ll_saved, Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onError(String message) {
                            if (gone()) return;
                            Toast.makeText(ContractActivity.this, message, Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton(R.string.action_cancel, null));
    }

    private void showEditContractDialog() {
        if (data == null) {
            Toast.makeText(this, R.string.ct_no_data, Toast.LENGTH_SHORT).show();
            return;
        }
        Contract c = data.contract;
        String[] labels = {getString(R.string.ct_edit_price), getString(R.string.ct_edit_deposit),
                getString(R.string.ct_edit_end), getString(R.string.ct_edit_terms)};
        int[] types = {InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_TEXT,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE};
        String[] values = {String.valueOf((long) c.getRentalPrice()),
                String.valueOf((long) c.getDeposit()), c.getEndDate(),
                c.getTerms() == null ? "" : c.getTerms()};

        LinearLayout container = newContainer();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);

        List<ItemFormFieldBinding> fields = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) {
            ItemFormFieldBinding f = ItemFormFieldBinding.inflate(getLayoutInflater(), container, false);
            f.tvFieldLabel.setText(labels[i]);
            f.etFieldValue.setInputType(types[i]);
            f.etFieldValue.setText(values[i]);
            container.addView(f.getRoot());
            fields.add(f);
        }

        DialogUtils.showForm(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.ct_edit_title)
                .setView(scroll)
                .setPositiveButton(R.string.action_save, (d, w) -> saveContract(fields))
                .setNegativeButton(R.string.action_cancel, null));
    }

    private void saveContract(List<ItemFormFieldBinding> fields) {
        String priceStr = fields.get(0).etFieldValue.getText().toString().trim();
        String depositStr = fields.get(1).etFieldValue.getText().toString().trim();
        final String endDate = fields.get(2).etFieldValue.getText().toString().trim();
        final String terms = fields.get(3).etFieldValue.getText().toString().trim();

        final double price, deposit;
        try {
            price = Double.parseDouble(priceStr);
            deposit = Double.parseDouble(depositStr);
        } catch (NumberFormatException e) {
            Toast.makeText(this, R.string.ct_err_money, Toast.LENGTH_SHORT).show();
            return;
        }
        if (price <= 0 || deposit < 0) {
            Toast.makeText(this, R.string.ct_err_money_range, Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            sdf.setLenient(false);
            Date end = sdf.parse(endDate);
            Date start = sdf.parse(data.contract.getStartDate());
            if (end == null || start == null || !end.after(start)) {
                Toast.makeText(this, R.string.ct_err_end_after, Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (Exception e) {
            Toast.makeText(this, R.string.ct_err_end_format, Toast.LENGTH_SHORT).show();
            return;
        }

        final Contract c = data.contract;
        ContractRepository.update(c.getId(), price, deposit, endDate, terms, new ContractRepository.ResultCallback() {
            @Override
            public void onSuccess() {
                if (gone()) return;
                c.setRentalPrice(price);
                c.setDeposit(deposit);
                c.setEndDate(endDate);
                c.setTerms(terms);
                render();
                Toast.makeText(ContractActivity.this, R.string.ct_updated, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                if (gone()) return;
                Toast.makeText(ContractActivity.this, getString(R.string.ct_update_error, message),
                        Toast.LENGTH_SHORT).show();
            }
        });
    }
}
