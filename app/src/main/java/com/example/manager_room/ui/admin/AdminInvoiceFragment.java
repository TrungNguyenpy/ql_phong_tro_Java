package com.example.manager_room.ui.admin;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentAdminInvoiceBinding;
import com.example.manager_room.ui.common.InvoiceStatusUi;
import com.example.manager_room.ui.user.InvoiceAdapter;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.InvoiceFilters;
import com.example.manager_room.util.LandlordInfo;
import com.example.manager_room.util.PdfActions;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;

public class AdminInvoiceFragment extends Fragment {
    private FragmentAdminInvoiceBinding binding;
    private AdminViewModel adminViewModel;
    private InvoiceAdapter invoiceAdapter;
    // Phải khởi tạo ở field (registerForActivityResult trước khi fragment STARTED)
    private final PdfActions pdfActions = new PdfActions(this);
    private final LandlordInfo landlordInfo = new LandlordInfo();
    private List<Invoice> allInvoices = new ArrayList<>();
    private boolean loaded = false;
    private int tabIndex = 0;

    // Bộ lọc phòng/kỳ (Phần 5B). Vị trí 0 của mỗi spinner = "Tất cả"
    private List<RentalRoom> allRooms = new ArrayList<>();
    private final List<String> roomFilterIds = new ArrayList<>();   // song song với spinnerFilterRoom
    private final List<Integer> periodFilterKeys = new ArrayList<>();   // năm*100+tháng, 0 = mọi kỳ
    private String filterRoomId = "";
    private int filterPeriodKey = 0;
    private String pendingRoomId = "";   // phòng yêu cầu từ Chi tiết phòng, áp dụng khi danh sách phòng đã có
    private boolean updatingSpinners = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminInvoiceBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adminViewModel = new ViewModelProvider(this).get(AdminViewModel.class);

        invoiceAdapter = new InvoiceAdapter(new InvoiceAdapter.OnInvoiceClickListener() {
            @Override
            public void onExportPdf(Invoice invoice) {
                pdfActions.exportInvoice(invoice,
                        invoice.getRoomNumber() != null ? invoice.getRoomNumber() : getString(R.string.pdf_default_room),
                        invoice.getTenantName() != null ? invoice.getTenantName() : getString(R.string.pdf_default_tenant));
            }

            @Override
            public void onRecordPayment(Invoice invoice) {
                PaymentDialogs.showRecord(AdminInvoiceFragment.this, invoice, adminViewModel, null);
            }

            @Override
            public void onUndoPayment(Invoice invoice) {
                PaymentDialogs.showUndo(AdminInvoiceFragment.this, invoice, adminViewModel);
            }

            @Override
            public void onDeleteInvoice(Invoice invoice) {
                adminViewModel.deleteInvoice(invoice, new AdminViewModel.ActionCallback() {
                    @Override
                    public void onSuccess() {
                        toast(getString(R.string.inv_deleted));
                    }

                    @Override
                    public void onError(String error) {
                        toast(error);
                    }
                });
            }

            @Override
            public void onRemind(Invoice invoice) {
                ReminderDialogs.show(requireContext(), adminViewModel, invoice, landlordInfo,
                        landlordInfo.get(LandlordInfo.PAY_DAY));
            }

            @Override
            public void onClearTransferReport(Invoice invoice) {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.xfer_clear_title)
                        .setMessage(R.string.xfer_clear_msg)
                        .setPositiveButton(R.string.xfer_btn_clear, (d, w) ->
                                adminViewModel.clearTransferReport(invoice.getId(), new AdminViewModel.ActionCallback() {
                                    @Override
                                    public void onSuccess() {
                                        toast(getString(R.string.xfer_clear_ok));
                                    }

                                    @Override
                                    public void onError(String error) {
                                        toast(error);
                                    }
                                }))
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            }
        }, true);

        binding.rvAdminInvoices.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvAdminInvoices.setAdapter(invoiceAdapter);
        binding.stateAdminInvoices.setContentView(binding.rvAdminInvoices);

        // Ngày thanh toán hằng tháng (để tính "Quá hạn"); lỗi mạng thì coi như chưa cấu hình
        landlordInfo.load(() -> {
            if (binding == null) return;
            String payDay = landlordInfo.get(LandlordInfo.PAY_DAY);
            invoiceAdapter.setPayDay(payDay);
            binding.tvPayDayHint.setVisibility(
                    InvoiceCalculator.parsePayDay(payDay) < 0 ? View.VISIBLE : View.GONE);
        });

        adminViewModel.getInvoicesState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || loaded || st == null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateAdminInvoices.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                binding.stateAdminInvoices.showError(st, adminViewModel::retryInvoices);
            }
        });

        adminViewModel.getAllInvoices().observe(getViewLifecycleOwner(), list -> {
            if (list == null) return;
            loaded = true;
            allInvoices = list;
            rebuildFilterSpinners();
            applyFilter();
        });

        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms == null) return;
            allRooms = rooms;
            rebuildFilterSpinners();
            applyFilter();
        });

        AdapterView.OnItemSelectedListener filterListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (updatingSpinners || binding == null) return;
                int r = binding.spinnerFilterRoom.getSelectedItemPosition();
                int p = binding.spinnerFilterPeriod.getSelectedItemPosition();
                filterRoomId = r >= 0 && r < roomFilterIds.size() ? roomFilterIds.get(r) : "";
                filterPeriodKey = p >= 0 && p < periodFilterKeys.size() ? periodFilterKeys.get(p) : 0;
                applyFilter();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        };
        binding.spinnerFilterRoom.setOnItemSelectedListener(filterListener);
        binding.spinnerFilterPeriod.setOnItemSelectedListener(filterListener);

        binding.tabInvoices.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                tabIndex = tab.getPosition();
                applyFilter();
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });

        binding.fabCreateInvoice.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.navigation_admin_invoice_create));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding == null) return;
        // Đi từ Tổng quan sang: chọn sẵn tab lọc (Chưa thu...) rồi xóa yêu cầu
        AdminNavState nav = new ViewModelProvider(requireActivity()).get(AdminNavState.class);
        int tab = nav.consumeInvoiceTab();
        TabLayout.Tab target = tab >= 0 ? binding.tabInvoices.getTabAt(tab) : null;
        if (target != null) target.select();
        // Đi từ Chi tiết phòng sang: lọc sẵn theo phòng đó
        String room = nav.consumeInvoiceRoom();
        if (!room.isEmpty()) {
            pendingRoomId = room;
            filterRoomId = room;
            rebuildFilterSpinners();
            applyFilter();
        }
    }

    // Dựng lại hai ô lọc từ danh sách phòng và các kỳ đang có hóa đơn, giữ lựa chọn hiện tại nếu còn
    private void rebuildFilterSpinners() {
        if (binding == null) return;
        updatingSpinners = true;
        try {
            roomFilterIds.clear();
            List<String> roomNames = new ArrayList<>();
            roomFilterIds.add("");
            roomNames.add(getString(R.string.inv_filter_all_rooms));
            for (RentalRoom r : allRooms) {
                roomFilterIds.add(r.getId());
                roomNames.add(getString(R.string.inv_room, r.getRoomNumber()));
            }
            // Phòng được yêu cầu nhưng chưa có trong danh sách (đang tải) thì giữ lại để không mất lọc
            int roomPos = roomFilterIds.indexOf(filterRoomId);
            if (roomPos < 0) {
                if (!pendingRoomId.isEmpty() && pendingRoomId.equals(filterRoomId)) {
                    roomFilterIds.add(filterRoomId);
                    roomNames.add(getString(R.string.inv_room_unknown));
                    roomPos = roomFilterIds.size() - 1;
                } else {
                    filterRoomId = "";
                    roomPos = 0;
                }
            } else if (!allRooms.isEmpty()) {
                pendingRoomId = "";
            }
            ArrayAdapter<String> roomAdapter = new ArrayAdapter<>(requireContext(),
                    android.R.layout.simple_spinner_item, roomNames);
            roomAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            binding.spinnerFilterRoom.setAdapter(roomAdapter);
            binding.spinnerFilterRoom.setSelection(roomPos);

            // allInvoices đã sắp mới nhất trước nên các kỳ ra đúng thứ tự mới -> cũ
            periodFilterKeys.clear();
            List<String> periodNames = new ArrayList<>();
            periodFilterKeys.add(0);
            periodNames.add(getString(R.string.inv_filter_all_periods));
            for (Invoice inv : allInvoices) {
                int key = inv.getYear() * 100 + inv.getMonth();
                if (key > 0 && !periodFilterKeys.contains(key)) {
                    periodFilterKeys.add(key);
                    periodNames.add(getString(R.string.inv_filter_period_item, inv.getMonth(), inv.getYear()));
                }
            }
            int periodPos = periodFilterKeys.indexOf(filterPeriodKey);
            if (periodPos < 0) {
                filterPeriodKey = 0;
                periodPos = 0;
            }
            ArrayAdapter<String> periodAdapter = new ArrayAdapter<>(requireContext(),
                    android.R.layout.simple_spinner_item, periodNames);
            periodAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            binding.spinnerFilterPeriod.setAdapter(periodAdapter);
            binding.spinnerFilterPeriod.setSelection(periodPos);
        } finally {
            updatingSpinners = false;
        }
    }

    // "Chưa thu" = còn nợ (chưa thu, thu một phần, quá hạn); "Đã thu" = đã thu đủ
    private void applyFilter() {
        if (binding == null || !loaded) return;
        List<Invoice> result = new ArrayList<>();
        for (Invoice inv : allInvoices) {
            boolean paid = InvoiceCalculator.status(inv, "", null) == InvoiceCalculator.Status.PAID;
            boolean ok = tabIndex == 0 || (tabIndex == 1 && !paid) || (tabIndex == 2 && paid);
            if (ok && InvoiceFilters.matches(inv, filterRoomId,
                    filterPeriodKey % 100, filterPeriodKey / 100)) {
                result.add(inv);
            }
        }
        invoiceAdapter.submitList(result);
        InvoiceFilters.Totals totals = InvoiceFilters.totals(result);
        binding.tvInvoiceSummary.setText(getString(R.string.inv_filter_summary, totals.count,
                InvoiceStatusUi.money(totals.collected), InvoiceStatusUi.money(totals.remaining)));
        if (allInvoices.isEmpty()) {
            binding.stateAdminInvoices.showEmpty(R.string.inv_admin_empty_title,
                    R.string.inv_admin_empty_msg, R.drawable.ic_receipt);
        } else if (result.isEmpty()) {
            binding.stateAdminInvoices.showEmpty(R.string.inv_filter_empty_title,
                    R.string.inv_filter_empty_msg, R.drawable.ic_receipt);
        } else {
            binding.stateAdminInvoices.showContent();
        }
    }

    private void toast(String message) {
        if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
