package com.example.manager_room.ui.admin;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentAdminInvoiceBinding;
import com.example.manager_room.ui.user.InvoiceAdapter;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.LandlordInfo;
import com.example.manager_room.util.PdfActions;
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
            applyFilter();
        });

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
        int tab = new ViewModelProvider(requireActivity()).get(AdminNavState.class).consumeInvoiceTab();
        TabLayout.Tab target = tab >= 0 ? binding.tabInvoices.getTabAt(tab) : null;
        if (target != null) target.select();
    }

    // "Chưa thu" = còn nợ (chưa thu, thu một phần, quá hạn); "Đã thu" = đã thu đủ
    private void applyFilter() {
        if (binding == null || !loaded) return;
        List<Invoice> result = new ArrayList<>();
        for (Invoice inv : allInvoices) {
            boolean paid = InvoiceCalculator.status(inv, "", null) == InvoiceCalculator.Status.PAID;
            boolean ok = tabIndex == 0 || (tabIndex == 1 && !paid) || (tabIndex == 2 && paid);
            if (ok) result.add(inv);
        }
        invoiceAdapter.submitList(result);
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
