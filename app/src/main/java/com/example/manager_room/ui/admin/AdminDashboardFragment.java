package com.example.manager_room.ui.admin;

import android.os.Bundle;
import android.util.TypedValue;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.manager_room.R;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentAdminDashboardBinding;
import com.example.manager_room.databinding.ItemSheetRowBinding;
import com.example.manager_room.databinding.SheetListBinding;
import com.example.manager_room.util.LandlordInfo;
import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.components.YAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.Entry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.github.mikephil.charting.highlight.Highlight;
import com.github.mikephil.charting.listener.OnChartValueSelectedListener;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public class AdminDashboardFragment extends Fragment {
    private static final int CHART_MONTHS = 6;
    private static final int EXPIRING_DAYS = 30;
    private static final long DAY_MS = 24L * 60 * 60 * 1000;

    private FragmentAdminDashboardBinding binding;
    private AdminViewModel adminViewModel;
    private AdminNavState navState;
    private final LandlordInfo landlordInfo = new LandlordInfo();

    private List<RentalRoom> roomList = new ArrayList<>();
    private List<Invoice> invoiceList = new ArrayList<>();
    private List<Contract> activeContracts = new ArrayList<>();
    private List<ExpiringItem> expiringList = new ArrayList<>();
    private boolean roomsLoaded = false, invoicesLoaded = false, contractsLoaded = false;
    private int[] chartKeys = new int[CHART_MONTHS];   // năm*100 + tháng của từng cột

    // Hợp đồng sắp hết hạn kèm số ngày còn lại (âm = đã quá hạn)
    private static class ExpiringItem {
        final Contract contract;
        final long daysLeft;

        ExpiringItem(Contract contract, long daysLeft) {
            this.contract = contract;
            this.daysLeft = daysLeft;
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminDashboardBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adminViewModel = new ViewModelProvider(this).get(AdminViewModel.class);
        navState = new ViewModelProvider(requireActivity()).get(AdminNavState.class);

        binding.tvGreeting.setText(greetingRes());
        binding.stateDashboard.setContentView(binding.scrollDashboard);
        binding.stateDashboard.showLoading();
        setupChart();

        // Trạng thái tải / lỗi: chỉ hiện khi CHƯA có dữ liệu lần đầu
        adminViewModel.getRoomsState().observe(getViewLifecycleOwner(), this::onSourceState);
        adminViewModel.getInvoicesState().observe(getViewLifecycleOwner(), this::onSourceState);

        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms == null) return;
            roomList = rooms;
            roomsLoaded = true;
            renderRooms();
            updateGate();
        });

        adminViewModel.getAllInvoices().observe(getViewLifecycleOwner(), invoices -> {
            if (invoices == null) return;
            invoiceList = invoices;
            invoicesLoaded = true;
            renderInvoices();
            updateGate();
        });

        adminViewModel.getActiveContracts().observe(getViewLifecycleOwner(), contracts -> {
            if (contracts == null) return;
            activeContracts = contracts;
            contractsLoaded = true;
            renderExpiring();
        });

        // Bấm vào số liệu để xem chi tiết hoặc đi tới màn tương ứng
        binding.cardTotalRooms.setOnClickListener(v -> goToRooms(0));
        binding.cardAvailableRooms.setOnClickListener(v -> goToRooms(2));
        binding.cardOccupancy.setOnClickListener(v -> goToRooms(1));
        binding.cardRented.setOnClickListener(v -> showRentedSheet());
        binding.cardRevenue.setOnClickListener(v -> showRevenueSheet());
        binding.cardUnpaid.setOnClickListener(v -> goToInvoices(1));
        binding.cardExpiring.setOnClickListener(v -> showExpiringSheet());

        // Sự cố mới (Phần 6C-2): đếm sự cố OPEN; bấm để mở danh sách đã lọc "Mới"
        adminViewModel.getOpenIssues().observe(getViewLifecycleOwner(), issues -> {
            if (binding == null || issues == null) return;
            binding.tvIssuesSummary.setText(issues.isEmpty() ? getString(R.string.dash_issues_none)
                    : getString(R.string.dash_issues_count, issues.size()));
        });
        adminViewModel.getIssues(com.example.manager_room.data.entity.Issue.STATUS_OPEN).getState()
                .observe(getViewLifecycleOwner(), st -> {
                    if (binding == null || st == null || st.status != LoadState.Status.ERROR) return;
                    if (adminViewModel.getOpenIssues().getValue() == null) {
                        binding.tvIssuesSummary.setText(R.string.dash_issues_error);
                    }
                });
        binding.cardIssues.setOnClickListener(v -> {
            navState.requestIssueStatus(com.example.manager_room.data.entity.Issue.STATUS_OPEN);
            NavHostFragment.findNavController(this).navigate(R.id.navigation_admin_issues);
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        landlordInfo.load(() -> {
            if (binding == null) return;
            String ownerName = landlordInfo.get(LandlordInfo.NAME);
            if (!ownerName.isEmpty()) binding.tvOwnerName.setText(ownerName);
        });
        // Ngày có thể đã sang ngày mới khi quay lại màn hình: tính lại số ngày còn lại
        if (binding != null && contractsLoaded) renderExpiring();
    }

    // ---------- Trạng thái tải / lỗi ----------
    private void onSourceState(LoadState st) {
        if (binding == null || st == null || (roomsLoaded && invoicesLoaded)) return;
        if (st.status == LoadState.Status.ERROR) {
            binding.stateDashboard.showError(st, () -> {
                binding.stateDashboard.showLoading();
                adminViewModel.retryRooms();
                adminViewModel.retryInvoices();
            });
        }
    }

    private void updateGate() {
        if (binding != null && roomsLoaded && invoicesLoaded) binding.stateDashboard.showContent();
    }

    // ---------- Phòng ----------
    private void renderRooms() {
        if (binding == null) return;
        int total = roomList.size();
        int rented = 0, available = 0, maintenance = 0;
        for (RentalRoom r : roomList) {
            if ("RENTED".equals(r.getStatus())) rented++;
            else if ("AVAILABLE".equals(r.getStatus())) available++;
            else maintenance++;   // MAINTENANCE hoặc giá trị lạ
        }
        binding.tvTotalRooms.setText(String.valueOf(total));
        binding.tvAvailableRooms.setText(String.valueOf(available));
        binding.tvRentedRooms.setText(String.valueOf(rented));

        binding.tvMaintenanceNote.setVisibility(maintenance > 0 ? View.VISIBLE : View.GONE);
        binding.tvMaintenanceNote.setText(getString(R.string.dash_maintenance_note, maintenance));

        int usable = total - maintenance;   // phòng có thể cho thuê
        if (usable > 0) {
            int percent = Math.round(rented * 100f / usable);
            binding.tvOccupancyPercent.setText(getString(R.string.dash_chart_percent_fmt, percent));
            binding.pbOccupancy.setProgress(percent);
            binding.tvOccupancyDetail.setText(getString(R.string.dash_occupancy_detail, rented, usable));
            binding.cardOccupancy.setContentDescription(getString(R.string.dash_occupancy_cd, percent));
        } else {
            binding.tvOccupancyPercent.setText("--");
            binding.pbOccupancy.setProgress(0);
            binding.tvOccupancyDetail.setText(R.string.dash_occupancy_none);
            binding.cardOccupancy.setContentDescription(getString(R.string.dash_occupancy_none));
        }
    }

    // ---------- Hóa đơn: chưa thu, doanh thu tháng, biểu đồ ----------
    private void renderInvoices() {
        if (binding == null) return;

        // Hóa đơn chờ thu = còn nợ > 0 (gồm đã thu một phần); tổng = SỐ CÒN NỢ, không phải tổng hóa đơn
        int unpaidCount = 0;
        double unpaidTotal = 0;
        for (Invoice inv : invoiceList) {
            long owed = InvoiceCalculator.remaining(inv);
            if (owed > 0) {
                unpaidCount++;
                unpaidTotal += owed;
            }
        }
        binding.tvUnpaidSummary.setText(unpaidCount > 0
                ? getString(R.string.dash_unpaid_summary, unpaidCount, money(unpaidTotal))
                : getString(R.string.dash_unpaid_none));

        Map<Integer, double[]> byMonth = aggregateByMonth();
        double[] thisMonth = byMonth.get(currentKey());
        double revenueThisMonth = thisMonth != null ? thisMonth[0] : 0;
        binding.tvRevenue.setText(formatCompact(revenueThisMonth));
        renderChart(byMonth, revenueThisMonth);
    }

    // key = năm*100 + tháng; value = {ĐÃ THU THỰC TẾ, CÒN NỢ, số hóa đơn}. Bỏ hóa đơn thiếu kỳ (dữ liệu cũ).
    // Đã thu thực tế = tổng tiền hóa đơn đã thu đủ + số đã thu của hóa đơn thu một phần; tính theo KỲ hóa đơn.
    private Map<Integer, double[]> aggregateByMonth() {
        Map<Integer, double[]> byMonth = new HashMap<>();
        for (Invoice inv : invoiceList) {
            if (inv.getYear() <= 0 || inv.getMonth() < 1 || inv.getMonth() > 12) continue;
            int key = inv.getYear() * 100 + inv.getMonth();
            double[] agg = byMonth.get(key);
            if (agg == null) {
                agg = new double[3];
                byMonth.put(key, agg);
            }
            agg[0] += InvoiceCalculator.collected(inv);
            agg[1] += InvoiceCalculator.remaining(inv);
            agg[2] += 1;
        }
        return byMonth;
    }

    private int currentKey() {
        Calendar cal = Calendar.getInstance();
        return cal.get(Calendar.YEAR) * 100 + (cal.get(Calendar.MONTH) + 1);
    }

    private void setupChart() {
        BarChart chart = binding.chartRevenue;
        int textColor = ContextCompat.getColor(requireContext(), R.color.text_secondary);
        int gridColor = ContextCompat.getColor(requireContext(), R.color.stroke_light);

        chart.getDescription().setEnabled(false);
        chart.setScaleEnabled(false);
        chart.setPinchZoom(false);
        chart.setDrawGridBackground(false);
        chart.setFitBars(true);
        chart.getAxisRight().setEnabled(false);
        chart.getLegend().setTextColor(textColor);
        chart.getLegend().setTextSize(12f);

        XAxis x = chart.getXAxis();
        x.setPosition(XAxis.XAxisPosition.BOTTOM);
        x.setGranularity(1f);
        x.setDrawGridLines(false);
        x.setTextColor(textColor);
        x.setAxisLineColor(gridColor);

        YAxis y = chart.getAxisLeft();
        y.setAxisMinimum(0f);
        y.setTextColor(textColor);
        y.setGridColor(gridColor);
        y.setAxisLineColor(gridColor);
        y.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return formatCompact(value);
            }
        });

        chart.setOnChartValueSelectedListener(new OnChartValueSelectedListener() {
            @Override
            public void onValueSelected(Entry e, Highlight h) {
                chart.highlightValues(null);
                int i = (int) e.getX();
                if (i >= 0 && i < chartKeys.length) showMonthSheet(chartKeys[i]);
            }

            @Override
            public void onNothingSelected() { }
        });
    }

    private void renderChart(Map<Integer, double[]> byMonth, double revenueThisMonth) {
        BarChart chart = binding.chartRevenue;
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.DAY_OF_MONTH, 1);
        cal.add(Calendar.MONTH, -(CHART_MONTHS - 1));

        List<BarEntry> entries = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        boolean any = false;
        for (int i = 0; i < CHART_MONTHS; i++) {
            int month = cal.get(Calendar.MONTH) + 1;
            int year = cal.get(Calendar.YEAR);
            int key = year * 100 + month;
            chartKeys[i] = key;
            double[] agg = byMonth.get(key);
            float paid = agg != null ? (float) agg[0] : 0f;
            float unpaid = agg != null ? (float) agg[1] : 0f;
            if (paid > 0 || unpaid > 0) any = true;
            entries.add(new BarEntry(i, new float[]{paid, unpaid}));
            labels.add(String.format(Locale.US, "%02d/%02d", month, year % 100));
            cal.add(Calendar.MONTH, 1);
        }

        binding.tvChartEmpty.setVisibility(any ? View.GONE : View.VISIBLE);
        chart.setVisibility(any ? View.VISIBLE : View.INVISIBLE);
        chart.setContentDescription(getString(R.string.dash_chart_cd, money(revenueThisMonth)));
        if (!any) return;

        BarDataSet set = new BarDataSet(entries, "");
        set.setColors(ContextCompat.getColor(requireContext(), R.color.status_green),
                ContextCompat.getColor(requireContext(), R.color.status_red));
        set.setStackLabels(new String[]{getString(R.string.dash_paid), getString(R.string.dash_unpaid)});
        set.setDrawValues(false);

        BarData data = new BarData(set);
        data.setBarWidth(0.6f);
        chart.setData(data);
        chart.getXAxis().setValueFormatter(new IndexAxisValueFormatter(labels));
        chart.getXAxis().setLabelCount(CHART_MONTHS);
        chart.invalidate();
    }

    // ---------- Hợp đồng sắp hết hạn ----------
    private void renderExpiring() {
        if (binding == null) return;
        expiringList = computeExpiring();

        int overdue = 0;
        for (ExpiringItem it : expiringList) if (it.daysLeft < 0) overdue++;
        int upcoming = expiringList.size() - overdue;

        if (expiringList.isEmpty()) {
            binding.tvExpiringSummary.setText(R.string.dash_expiring_none);
            return;
        }
        StringBuilder sb = new StringBuilder();
        if (upcoming > 0) sb.append(getString(R.string.dash_expiring_summary, upcoming));
        if (overdue > 0) {
            if (sb.length() > 0) sb.append("\n");
            sb.append(getString(R.string.dash_expiring_overdue, overdue));
        }
        binding.tvExpiringSummary.setText(sb.toString());
    }

    // Hợp đồng ACTIVE hết hạn trong 30 ngày tới, gồm cả hợp đồng đã quá hạn mà chưa được xử lý
    private List<ExpiringItem> computeExpiring() {
        SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        sdf.setLenient(false);
        long todayStart = startOfToday();
        List<ExpiringItem> result = new ArrayList<>();
        for (Contract c : activeContracts) {
            if (c.getEndDate() == null) continue;
            try {
                Date end = sdf.parse(c.getEndDate());
                if (end == null) continue;
                long days = Math.round((end.getTime() - todayStart) / (double) DAY_MS);
                if (days <= EXPIRING_DAYS) result.add(new ExpiringItem(c, days));
            } catch (Exception ignored) {
                // Ngày sai định dạng: bỏ qua hợp đồng này
            }
        }
        Collections.sort(result, Comparator.comparingLong((ExpiringItem it) -> it.daysLeft));
        return result;
    }

    private long startOfToday() {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
        cal.set(Calendar.MILLISECOND, 0);
        return cal.getTimeInMillis();
    }

    // ---------- Điều hướng ----------
    private void goToRooms(int tab) {
        navState.requestRoomTab(tab);
        selectBottomTab(R.id.navigation_admin_rooms);
    }

    private void goToInvoices(int tab) {
        navState.requestInvoiceTab(tab);
        selectBottomTab(R.id.navigation_admin_invoices);
    }

    private void selectBottomTab(int itemId) {
        BottomNavigationView nav = requireActivity().findViewById(R.id.bottomNavigationAdmin);
        if (nav != null) nav.setSelectedItemId(itemId);
    }

    private void openRoom(String roomId) {
        if (roomId == null || roomId.isEmpty() || !isAdded()) return;
        Bundle args = new Bundle();
        args.putString("roomId", roomId);
        NavHostFragment.findNavController(this).navigate(R.id.navigation_admin_room_detail, args);
    }

    // ---------- Bottom sheet ----------
    private void showRentedSheet() {
        SheetListBinding sb = SheetListBinding.inflate(getLayoutInflater());
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());

        List<Contract> sorted = new ArrayList<>(activeContracts);
        Collections.sort(sorted, (a, b) -> compareRoomNumber(a.getRoomNumber(), b.getRoomNumber()));

        sb.tvSheetTitle.setText(R.string.dash_sheet_rented_title);
        sb.tvSheetSubtitle.setText(getString(R.string.dash_sheet_rented_sub, sorted.size()));
        setSheetEmpty(sb, sorted.isEmpty(), R.string.dash_sheet_rented_empty);

        for (Contract c : sorted) {
            ItemSheetRowBinding row = ItemSheetRowBinding.inflate(getLayoutInflater(), sb.llSheetItems, false);
            String name = c.getTenantName() == null || c.getTenantName().trim().isEmpty()
                    ? getString(R.string.dash_no_name) : c.getTenantName();
            row.tvRowAvatar.setText(name.substring(0, 1).toUpperCase());
            row.tvRowTitle.setText(getString(R.string.dash_sheet_month_row, nz(c.getRoomNumber()), name));
            row.tvRowSub.setText(getString(R.string.dash_ends_on, displayDate(c.getEndDate())));
            row.tvRowAmount.setText(money(c.getRentalPrice()));
            makeClickable(row.getRoot(), () -> {
                dialog.dismiss();
                openRoom(c.getRoomId());
            });
            sb.llSheetItems.addView(row.getRoot());
        }
        dialog.setContentView(sb.getRoot());
        dialog.show();
    }

    private void showExpiringSheet() {
        SheetListBinding sb = SheetListBinding.inflate(getLayoutInflater());
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());

        sb.tvSheetTitle.setText(R.string.dash_sheet_expiring_title);
        sb.tvSheetSubtitle.setText(getString(R.string.dash_sheet_expiring_sub, expiringList.size()));
        setSheetEmpty(sb, expiringList.isEmpty(), R.string.dash_expiring_none);

        int warn = ContextCompat.getColor(requireContext(), R.color.status_warning);
        int red = ContextCompat.getColor(requireContext(), R.color.status_red);
        for (ExpiringItem it : expiringList) {
            Contract c = it.contract;
            ItemSheetRowBinding row = ItemSheetRowBinding.inflate(getLayoutInflater(), sb.llSheetItems, false);
            row.tvRowAvatar.setVisibility(View.GONE);
            String name = c.getTenantName() == null || c.getTenantName().trim().isEmpty()
                    ? getString(R.string.dash_no_name) : c.getTenantName();
            row.tvRowTitle.setText(getString(R.string.dash_sheet_month_row, nz(c.getRoomNumber()), name));
            row.tvRowSub.setText(getString(R.string.dash_ends_on, displayDate(c.getEndDate())));
            if (it.daysLeft < 0) {
                row.tvRowAmount.setText(getString(R.string.dash_days_overdue, -it.daysLeft));
                row.tvRowAmount.setTextColor(red);
            } else if (it.daysLeft == 0) {
                row.tvRowAmount.setText(R.string.dash_days_today);
                row.tvRowAmount.setTextColor(red);
            } else {
                row.tvRowAmount.setText(getString(R.string.dash_days_left, it.daysLeft));
                row.tvRowAmount.setTextColor(warn);
            }
            makeClickable(row.getRoot(), () -> {
                dialog.dismiss();
                openRoom(c.getRoomId());
            });
            sb.llSheetItems.addView(row.getRoot());
        }
        dialog.setContentView(sb.getRoot());
        dialog.show();
    }

    // Chi tiết hóa đơn của một tháng (bấm cột biểu đồ)
    private void showMonthSheet(int key) {
        SheetListBinding sb = SheetListBinding.inflate(getLayoutInflater());
        int year = key / 100, month = key % 100;

        List<Invoice> inMonth = new ArrayList<>();
        double paid = 0, unpaid = 0;
        for (Invoice inv : invoiceList) {
            if (inv.getYear() == year && inv.getMonth() == month) {
                inMonth.add(inv);
                paid += InvoiceCalculator.collected(inv);
                unpaid += InvoiceCalculator.remaining(inv);
            }
        }
        Collections.sort(inMonth, (a, b) -> compareRoomNumber(a.getRoomNumber(), b.getRoomNumber()));

        sb.tvSheetTitle.setText(getString(R.string.dash_sheet_month_title, month, year));
        sb.tvSheetSubtitle.setText(getString(R.string.dash_sheet_month_sub, money(paid), money(unpaid)));
        setSheetEmpty(sb, inMonth.isEmpty(), R.string.dash_sheet_month_empty);

        int green = ContextCompat.getColor(requireContext(), R.color.status_green);
        int red = ContextCompat.getColor(requireContext(), R.color.status_red);
        for (Invoice inv : inMonth) {
            ItemSheetRowBinding row = ItemSheetRowBinding.inflate(getLayoutInflater(), sb.llSheetItems, false);
            row.tvRowAvatar.setVisibility(View.GONE);
            String name = inv.getTenantName() == null || inv.getTenantName().trim().isEmpty()
                    ? getString(R.string.dash_no_name) : inv.getTenantName();
            row.tvRowTitle.setText(getString(R.string.dash_sheet_month_row, nz(inv.getRoomNumber()), name));
            long rowCollected = InvoiceCalculator.collected(inv);
            long rowRemaining = InvoiceCalculator.remaining(inv);
            if (rowRemaining <= 0) {
                row.tvRowSub.setText(R.string.dash_paid);
            } else if (rowCollected > 0) {
                row.tvRowSub.setText(getString(R.string.dash_row_partial, money(rowCollected), money(rowRemaining)));
            } else {
                row.tvRowSub.setText(R.string.dash_unpaid);
            }
            row.tvRowAmount.setText(money(inv.getTotalAmount()));
            row.tvRowAmount.setTextColor(rowRemaining <= 0 ? green : red);
            sb.llSheetItems.addView(row.getRoot());
        }
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        dialog.setContentView(sb.getRoot());
        dialog.show();
    }

    // Lịch sử doanh thu mọi tháng (bấm thẻ Doanh thu)
    private void showRevenueSheet() {
        SheetListBinding sb = SheetListBinding.inflate(getLayoutInflater());

        Map<Integer, double[]> byMonth = new TreeMap<>(Collections.reverseOrder());
        byMonth.putAll(aggregateByMonth());
        double totalPaid = 0;
        for (double[] agg : byMonth.values()) totalPaid += agg[0];

        sb.tvSheetTitle.setText(R.string.dash_sheet_revenue_title);
        sb.tvSheetSubtitle.setText(getString(R.string.dash_sheet_revenue_sub, money(totalPaid)));
        setSheetEmpty(sb, byMonth.isEmpty(), R.string.dash_sheet_empty_default);

        int green = ContextCompat.getColor(requireContext(), R.color.status_green);
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        for (Map.Entry<Integer, double[]> e : byMonth.entrySet()) {
            double[] agg = e.getValue();
            ItemSheetRowBinding row = ItemSheetRowBinding.inflate(getLayoutInflater(), sb.llSheetItems, false);
            row.tvRowAvatar.setVisibility(View.GONE);
            row.tvRowTitle.setText(getString(R.string.dash_month_label, e.getKey() % 100, e.getKey() / 100));
            row.tvRowSub.setText(agg[1] > 0
                    ? getString(R.string.dash_sheet_revenue_row_unpaid, (int) agg[2], money(agg[1]))
                    : getString(R.string.dash_sheet_revenue_row, (int) agg[2]));
            row.tvRowAmount.setText(money(agg[0]));
            row.tvRowAmount.setTextColor(green);
            final int key = e.getKey();
            makeClickable(row.getRoot(), () -> {
                dialog.dismiss();
                showMonthSheet(key);
            });
            sb.llSheetItems.addView(row.getRoot());
        }
        dialog.setContentView(sb.getRoot());
        dialog.show();
    }

    // ---------- Tiện ích ----------
    private void setSheetEmpty(SheetListBinding sb, boolean empty, int messageRes) {
        sb.tvSheetEmpty.setText(messageRes);
        sb.tvSheetEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    private void makeClickable(View v, Runnable action) {
        TypedValue tv = new TypedValue();
        requireContext().getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        v.setBackgroundResource(tv.resourceId);
        v.setMinimumHeight((int) (48 * getResources().getDisplayMetrics().density));
        v.setClickable(true);
        v.setFocusable(true);
        v.setOnClickListener(x -> action.run());
    }

    // So sánh số phòng: theo số nếu cả hai là số, ngược lại theo chữ
    private int compareRoomNumber(String a, String b) {
        a = nz(a);
        b = nz(b);
        try {
            return Integer.compare(Integer.parseInt(a.trim()), Integer.parseInt(b.trim()));
        } catch (NumberFormatException e) {
            return a.compareToIgnoreCase(b);
        }
    }

    // yyyy-MM-dd -> dd/MM/yyyy (sai định dạng thì giữ nguyên)
    private String displayDate(String iso) {
        if (iso == null) return "";
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            in.setLenient(false);
            Date d = in.parse(iso);
            return d == null ? iso : new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(d);
        } catch (Exception e) {
            return iso;
        }
    }

    private String nz(String s) {
        return s == null ? "" : s;
    }

    private int greetingRes() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (hour < 11) return R.string.dash_greeting_morning;
        if (hour < 14) return R.string.dash_greeting_noon;
        if (hour < 18) return R.string.dash_greeting_afternoon;
        return R.string.dash_greeting_evening;
    }

    // Số gọn kiểu Việt: 850k, 1,5tr, 2tỷ (dấu phẩy thập phân, bỏ ",0")
    private String formatCompact(double value) {
        if (value >= 1_000_000_000) return compactUnit(value / 1_000_000_000, "tỷ");
        if (value >= 1_000_000) return compactUnit(value / 1_000_000, "tr");
        if (value >= 1_000) return String.format(new Locale("vi", "VN"), "%.0fk", value / 1_000);
        return String.format(new Locale("vi", "VN"), "%.0f", value);
    }

    private String compactUnit(double v, String unit) {
        String s = String.format(new Locale("vi", "VN"), "%.1f", v);
        if (s.endsWith(",0")) s = s.substring(0, s.length() - 2);
        return s + unit;
    }

    private String money(double v) {
        return String.format(new Locale("vi", "VN"), "%,.0fđ", v);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
