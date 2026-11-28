package com.example.manager_room.ui.contract;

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
import com.example.manager_room.util.ContractTextBuilder;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.LandlordInfo;
import com.example.manager_room.util.PdfExporter;
import com.example.manager_room.util.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ContractActivity extends AppCompatActivity {
    public static final String EXTRA_ROOM_ID = "roomId";

    private ActivityContractBinding binding;
    private ContractTextBuilder.Data data;
    private LandlordInfo landlord;
    private String roomId = "";
    private boolean isAdmin;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityContractBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        String extra = getIntent().getStringExtra(EXTRA_ROOM_ID);
        roomId = extra == null ? "" : extra;
        landlord = new LandlordInfo();
        isAdmin = "ADMIN".equals(new SessionManager(this).getRole());

        binding.toolbarContract.setNavigationOnClickListener(v -> finish());
        binding.toolbarContract.inflateMenu(R.menu.contract_menu);
        binding.toolbarContract.getMenu().findItem(R.id.action_edit_contract).setVisible(isAdmin);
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

        ContractRepository.loadByRoom(roomId, tenantFilter, new ContractRepository.LoadCallback() {
            @Override
            public void onLoaded(Contract contract, RentalRoom room, UserProfile tenant) {
                if (gone()) return;
                data = new ContractTextBuilder.Data();
                data.contract = contract;
                data.room = room;
                data.tenantUser = tenant;
                data.landlord = landlord;
                render();
            }

            @Override
            public void onError(String message) {
                if (gone()) return;
                binding.tvContractBody.setText(message);
            }
        });
    }

    private void render() {
        binding.tvContractBody.setText(ContractTextBuilder.build(data));
    }

    private void exportPdf() {
        if (data == null) {
            Toast.makeText(this, "Chưa có dữ liệu hợp đồng!", Toast.LENGTH_SHORT).show();
            return;
        }
        PdfExporter.exportContractToPdf(this, ContractTextBuilder.build(data),
                "HopDong_Phong_" + data.room.getRoomNumber() + ".pdf");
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
                LandlordInfo.SERVICE};
        String[] labels = {"Họ tên chủ trọ (Bên A)", "Số CCCD của chủ trọ", "Số điện thoại",
                "Địa chỉ thường trú / liên hệ", "Địa chỉ nhà trọ", "Ngày thanh toán hằng tháng (1-31)",
                "Đơn giá điện (đồng/kWh)", "Đơn giá nước (đồng/m³)",
                getString(R.string.landlord_service_fee_label)};
        int[] types = {InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
                InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_TEXT,
                InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_NUMBER,
                InputType.TYPE_CLASS_NUMBER};

        LinearLayout container = newContainer();
        ScrollView scroll = new ScrollView(this);
        scroll.addView(container);

        List<ItemFormFieldBinding> fields = new ArrayList<>();
        for (int i = 0; i < keys.length; i++) {
            ItemFormFieldBinding f = ItemFormFieldBinding.inflate(getLayoutInflater(), container, false);
            f.tvFieldLabel.setText(labels[i]);
            f.etFieldValue.setInputType(types[i]);
            f.etFieldValue.setText(landlord.get(keys[i]));
            container.addView(f.getRoot());
            fields.add(f);
        }

        DialogUtils.showForm(new MaterialAlertDialogBuilder(this)
                .setTitle("Thông tin chủ trọ & khu trọ")
                .setView(scroll)
                .setPositiveButton("Lưu", (dialog, which) -> {
                    Map<String, String> newValues = new HashMap<>();
                    for (int i = 0; i < keys.length; i++) {
                        newValues.put(keys[i], fields.get(i).etFieldValue.getText().toString().trim());
                    }
                    landlord.save(newValues, new LandlordInfo.SaveCallback() {
                        @Override
                        public void onSuccess() {
                            if (gone()) return;
                            if (data != null) render();
                            Toast.makeText(ContractActivity.this, "Đã lưu thông tin chủ trọ!", Toast.LENGTH_SHORT).show();
                        }

                        @Override
                        public void onError(String message) {
                            if (gone()) return;
                            Toast.makeText(ContractActivity.this, message, Toast.LENGTH_SHORT).show();
                        }
                    });
                })
                .setNegativeButton("Hủy", null));
    }

    private void showEditContractDialog() {
        if (data == null) {
            Toast.makeText(this, "Chưa có dữ liệu hợp đồng!", Toast.LENGTH_SHORT).show();
            return;
        }
        Contract c = data.contract;
        String[] labels = {"Giá thuê (VNĐ/tháng)", "Tiền cọc (VNĐ)",
                "Ngày kết thúc (yyyy-MM-dd)", "Thỏa thuận khác (Điều 9)"};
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
                .setTitle("Sửa hợp đồng")
                .setView(scroll)
                .setPositiveButton("Lưu", (d, w) -> saveContract(fields))
                .setNegativeButton("Hủy", null));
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
            Toast.makeText(this, "Giá thuê hoặc tiền cọc không hợp lệ!", Toast.LENGTH_SHORT).show();
            return;
        }
        if (price <= 0 || deposit < 0) {
            Toast.makeText(this, "Giá thuê phải lớn hơn 0 và tiền cọc không âm!", Toast.LENGTH_SHORT).show();
            return;
        }

        try {
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            sdf.setLenient(false);
            Date end = sdf.parse(endDate);
            Date start = sdf.parse(data.contract.getStartDate());
            if (end == null || start == null || !end.after(start)) {
                Toast.makeText(this, "Ngày kết thúc phải sau ngày bắt đầu!", Toast.LENGTH_SHORT).show();
                return;
            }
        } catch (Exception e) {
            Toast.makeText(this, "Ngày kết thúc không hợp lệ (định dạng yyyy-MM-dd)!", Toast.LENGTH_SHORT).show();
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
                Toast.makeText(ContractActivity.this, "Đã cập nhật hợp đồng!", Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String message) {
                if (gone()) return;
                Toast.makeText(ContractActivity.this, "Lỗi cập nhật hợp đồng: " + message, Toast.LENGTH_SHORT).show();
            }
        });
    }
}