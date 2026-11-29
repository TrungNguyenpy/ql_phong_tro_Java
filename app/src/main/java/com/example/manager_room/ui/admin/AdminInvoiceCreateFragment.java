package com.example.manager_room.ui.admin;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.databinding.FragmentAdminInvoiceCreateBinding;
import com.example.manager_room.databinding.ItemBulkRoomBinding;
import com.example.manager_room.ui.common.InvoiceStatusUi;
import com.example.manager_room.util.BulkInvoicePlanner;
import com.example.manager_room.util.BulkInvoicePlanner.Action;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.LandlordInfo;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class AdminInvoiceCreateFragment extends Fragment {
    private FragmentAdminInvoiceCreateBinding binding;
    private AdminViewModel adminViewModel;
    private List<RentalRoom> roomList = new ArrayList<>();
    private final LandlordInfo landlordInfo = new LandlordInfo();
    private final List<Integer> years = new ArrayList<>();
    private int curMonth, curYear;

    // Tạo hàng loạt
    private List<AdminViewModel.BulkItem> bulkItems = new ArrayList<>();
    private boolean bulkLoaded = false;
    private boolean bulkRunning = false;
    private int planRequest = 0;   // bỏ qua kết quả của lần tải cũ khi đổi kỳ

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminInvoiceCreateBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adminViewModel = new ViewModelProvider(this).get(AdminViewModel.class);
        setupPeriodSpinners();
        binding.stateBulk.setContentView(binding.llBulkRooms);

        // Chỉ liệt kê phòng đang thuê (phòng trống chưa có hợp đồng nên không lập được hóa đơn)
        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms == null || binding == null) return;
            roomList = new ArrayList<>();
            List<String> roomNames = new ArrayList<>();
            for (RentalRoom r : rooms) {
                if ("RENTED".equals(r.getStatus())) {
                    roomList.add(r);
                    roomNames.add(getString(R.string.inv_room, r.getRoomNumber()));
                }
            }
            ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, roomNames);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            binding.spinnerRooms.setAdapter(adapter);
        });

        // Điền sẵn đơn giá từ settings/landlord; chưa có thì để trống và nhắc người dùng
        landlordInfo.load(() -> {
            if (binding == null) return;
            String elec = validRate(landlordInfo.get(LandlordInfo.ELEC));
            String water = validRate(landlordInfo.get(LandlordInfo.WATER));
            String service = validRate(landlordInfo.get(LandlordInfo.SERVICE));
            if (binding.etElectricRate.getText().length() == 0 && elec != null) {
                binding.etElectricRate.setText(elec);
            }
            if (binding.etWaterRate.getText().length() == 0 && water != null) {
                binding.etWaterRate.setText(water);
            }
            if (binding.etServiceFee.getText().length() == 0 && service != null) {
                binding.etServiceFee.setText(service);
            }
            binding.tvRateHint.setVisibility(
                    elec == null || water == null || service == null ? View.VISIBLE : View.GONE);
        });

        // Đổi kỳ thì tải lại kế hoạch hàng loạt; đổi đơn giá thì chỉ tính lại tạm tính
        AdapterView.OnItemSelectedListener periodListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                loadBulkPlan();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        };
        binding.spinnerMonth.setOnItemSelectedListener(periodListener);
        binding.spinnerYear.setOnItemSelectedListener(periodListener);

        TextWatcher rateWatcher = new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                renderBulk();
            }
        };
        binding.etElectricRate.addTextChangedListener(rateWatcher);
        binding.etWaterRate.addTextChangedListener(rateWatcher);
        binding.etServiceFee.addTextChangedListener(rateWatcher);

        binding.btnGenerateInvoice.setOnClickListener(v -> createSingle());
        binding.btnBulkCreate.setOnClickListener(v -> confirmBulk());
    }

    // ---------- Tạo cho một phòng ----------
    private void createSingle() {
        int selectedPos = binding.spinnerRooms.getSelectedItemPosition();
        if (selectedPos < 0 || roomList.isEmpty()) {
            toast(getString(R.string.invc_err_no_rented_room));
            return;
        }
        double[] rates = parseRates();
        if (rates == null) return;

        RentalRoom selectedRoom = roomList.get(selectedPos);
        adminViewModel.createOrUpdateInvoice(selectedRoom.getId(), selectedMonth(), selectedYear(),
                rates[0], rates[1], rates[2],
                new AdminViewModel.SaveCallback() {
                    @Override
                    public void onSuccess(String message) {
                        if (getActivity() == null || binding == null) return;
                        toast(message);
                        NavHostFragment.findNavController(AdminInvoiceCreateFragment.this).popBackStack();
                    }

                    @Override
                    public void onError(String error) {
                        toast(error);
                    }
                });
    }

    // Đọc 3 ô đơn giá; báo lỗi và trả null nếu thiếu/sai
    @Nullable
    private double[] parseRates() {
        String e = binding.etElectricRate.getText().toString().trim();
        String w = binding.etWaterRate.getText().toString().trim();
        String s = binding.etServiceFee.getText().toString().trim();
        if (e.isEmpty() || w.isEmpty() || s.isEmpty()) {
            toast(getString(R.string.invc_err_rates_missing));
            return null;
        }
        try {
            return new double[]{Double.parseDouble(e), Double.parseDouble(w), Double.parseDouble(s)};
        } catch (NumberFormatException ex) {
            toast(getString(R.string.invc_err_rates_invalid));
            return null;
        }
    }

    // Không báo lỗi: dùng để tạm tính khi gõ dở
    @Nullable
    private double[] parseRatesQuiet() {
        try {
            String e = binding.etElectricRate.getText().toString().trim();
            String w = binding.etWaterRate.getText().toString().trim();
            String s = binding.etServiceFee.getText().toString().trim();
            if (e.isEmpty() || w.isEmpty() || s.isEmpty()) return null;
            return new double[]{Double.parseDouble(e), Double.parseDouble(w), Double.parseDouble(s)};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    // ---------- Tạo hàng loạt ----------
    private void loadBulkPlan() {
        if (binding == null || bulkRunning) return;
        final int request = ++planRequest;
        bulkLoaded = false;
        binding.tvBulkSummary.setText("");
        binding.btnBulkCreate.setEnabled(false);
        binding.stateBulk.showLoading();
        adminViewModel.loadBulkPlan(selectedMonth(), selectedYear(), new AdminViewModel.BulkPlanCallback() {
            @Override
            public void onLoaded(List<AdminViewModel.BulkItem> items) {
                if (binding == null || request != planRequest) return;
                bulkItems = items;
                bulkLoaded = true;
                renderBulk();
            }

            @Override
            public void onError(String error) {
                if (binding == null || request != planRequest) return;
                bulkItems = new ArrayList<>();
                binding.btnBulkCreate.setEnabled(false);
                binding.tvBulkSummary.setText("");
                binding.stateBulk.showErrorMessage(error, AdminInvoiceCreateFragment.this::loadBulkPlan);
            }
        });
    }

    private void renderBulk() {
        if (binding == null || !bulkLoaded) return;
        binding.llBulkRooms.removeAllViews();
        if (bulkItems.isEmpty()) {
            binding.tvBulkSummary.setText("");
            binding.btnBulkCreate.setEnabled(false);
            binding.btnBulkCreate.setText(R.string.bulk_btn_none);
            binding.stateBulk.showEmpty(R.string.bulk_empty_title, R.string.bulk_empty_msg, R.drawable.ic_receipt);
            return;
        }
        binding.stateBulk.showContent();

        double[] rates = parseRatesQuiet();
        int creates = 0, updates = 0, skipped = 0;
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (AdminViewModel.BulkItem it : bulkItems) {
            if (it.action == Action.CREATE) creates++;
            else if (it.action == Action.UPDATE) updates++;
            else skipped++;

            ItemBulkRoomBinding row = ItemBulkRoomBinding.inflate(inflater, binding.llBulkRooms, false);
            row.tvBulkRoom.setText(it.tenantName.isEmpty()
                    ? getString(R.string.inv_room, it.roomNumber)
                    : getString(R.string.bulk_room_tenant, it.roomNumber, it.tenantName));
            row.tvBulkStatus.setText(statusText(it.action));
            row.tvBulkStatus.setTextColor(ContextCompat.getColor(requireContext(), statusColor(it.action)));
            if (BulkInvoicePlanner.writes(it.action) && rates != null) {
                InvoiceCalculator.Amounts a = InvoiceCalculator.compute(it.roomPrice,
                        it.electricUsage, rates[0], it.waterUsage, rates[1], rates[2]);
                row.tvBulkTotal.setText(InvoiceStatusUi.money(a.total));
            } else {
                row.tvBulkTotal.setText(R.string.inv_na);
            }
            binding.llBulkRooms.addView(row.getRoot());
        }

        binding.tvBulkSummary.setText(getString(R.string.bulk_summary,
                selectedMonth(), selectedYear(), creates, updates, skipped));
        int writes = creates + updates;
        binding.btnBulkCreate.setEnabled(writes > 0 && rates != null);
        binding.btnBulkCreate.setText(writes > 0
                ? getString(R.string.bulk_btn_count, writes) : getString(R.string.bulk_btn_none));
    }

    private int statusText(Action a) {
        switch (a) {
            case CREATE: return R.string.bulk_st_create;
            case UPDATE: return R.string.bulk_st_update;
            case LOCKED: return R.string.bulk_st_locked;
            case FUTURE: return R.string.bulk_st_future;
            case NO_CONTRACT: return R.string.bulk_st_no_contract;
            case NO_READING: return R.string.bulk_st_no_reading;
            case BEFORE_CONTRACT: return R.string.bulk_st_before_contract;
            default: return R.string.bulk_st_other_tenant;
        }
    }

    private int statusColor(Action a) {
        switch (a) {
            case CREATE: return R.color.status_green;
            case UPDATE: return R.color.stat_blue;
            case LOCKED: return R.color.text_secondary;
            default: return R.color.status_warning;
        }
    }

    private void confirmBulk() {
        if (bulkRunning || !bulkLoaded) return;
        double[] rates = parseRates();
        if (rates == null) return;
        int creates = 0, updates = 0;
        for (AdminViewModel.BulkItem it : bulkItems) {
            if (it.action == Action.CREATE) creates++;
            else if (it.action == Action.UPDATE) updates++;
        }
        if (creates + updates == 0) return;
        final int month = selectedMonth(), year = selectedYear();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.bulk_confirm_title)
                .setMessage(getString(R.string.bulk_confirm_msg, month, year, creates, updates))
                .setPositiveButton(R.string.bulk_confirm_ok, (d, w) -> runBulk(month, year, rates))
                .setNegativeButton(R.string.rd_close, null)
                .show();
    }

    private void runBulk(int month, int year, double[] rates) {
        bulkRunning = true;
        setControlsEnabled(false);
        binding.pbBulk.setVisibility(View.VISIBLE);
        binding.pbBulk.setIndeterminate(false);
        binding.pbBulk.setProgress(0);
        adminViewModel.createInvoicesBulk(bulkItems, month, year, rates[0], rates[1], rates[2],
                new AdminViewModel.BulkRunCallback() {
                    @Override
                    public void onProgress(int done, int total) {
                        if (binding == null) return;
                        binding.pbBulk.setMax(Math.max(total, 1));
                        binding.pbBulk.setProgress(done);
                        binding.btnBulkCreate.setText(getString(R.string.bulk_btn_running, done, total));
                    }

                    @Override
                    public void onDone(AdminViewModel.BulkResult result) {
                        bulkRunning = false;
                        if (binding == null) return;
                        binding.pbBulk.setVisibility(View.GONE);
                        setControlsEnabled(true);
                        showBulkResult(month, year, result);
                        loadBulkPlan();
                    }
                });
    }

    private void setControlsEnabled(boolean enabled) {
        binding.spinnerMonth.setEnabled(enabled);
        binding.spinnerYear.setEnabled(enabled);
        binding.btnGenerateInvoice.setEnabled(enabled);
        binding.btnBulkCreate.setEnabled(enabled);
        binding.etElectricRate.setEnabled(enabled);
        binding.etWaterRate.setEnabled(enabled);
        binding.etServiceFee.setEnabled(enabled);
    }

    private void showBulkResult(int month, int year, AdminViewModel.BulkResult r) {
        StringBuilder sb = new StringBuilder(getString(R.string.bulk_result_msg, r.created, r.updated, r.failures.size()));
        for (String f : r.failures) sb.append('\n').append(f);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.bulk_result_title, month, year))
                .setMessage(sb.toString())
                .setPositiveButton(R.string.rd_close, null)
                .show();
    }

    // Kỳ mặc định = tháng hiện tại; năm hiện tại trước, lùi dần 3 năm (giống màn Điện nước)
    private void setupPeriodSpinners() {
        Calendar now = Calendar.getInstance();
        curMonth = now.get(Calendar.MONTH) + 1;
        curYear = now.get(Calendar.YEAR);

        List<String> months = new ArrayList<>();
        for (int m = 1; m <= 12; m++) months.add(getString(R.string.invc_month_item, m));
        ArrayAdapter<String> monthAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, months);
        monthAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerMonth.setAdapter(monthAdapter);
        binding.spinnerMonth.setSelection(curMonth - 1);

        years.clear();
        List<String> yearNames = new ArrayList<>();
        for (int y = curYear; y >= curYear - 3; y--) {
            years.add(y);
            yearNames.add(getString(R.string.invc_year_item, y));
        }
        ArrayAdapter<String> yearAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, yearNames);
        yearAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spinnerYear.setAdapter(yearAdapter);
        binding.spinnerYear.setSelection(0);
    }

    private int selectedMonth() {
        return binding.spinnerMonth.getSelectedItemPosition() + 1;
    }

    private int selectedYear() {
        int pos = binding.spinnerYear.getSelectedItemPosition();
        return pos >= 0 && pos < years.size() ? years.get(pos) : curYear;
    }

    // Trả về chuỗi số hợp lệ (vd "3500") hoặc null nếu chưa cấu hình / sai định dạng
    private static String validRate(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        return t.matches("\\d+(\\.\\d+)?") ? t : null;
    }

    private void toast(String message) {
        if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        planRequest++;
        binding = null;
    }
}
