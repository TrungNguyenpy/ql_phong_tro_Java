package com.example.manager_room.ui.user;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentUserInvoiceListBinding;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.LandlordInfo;
import com.example.manager_room.util.PdfActions;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;

public class UserInvoiceListFragment extends Fragment {
    private FragmentUserInvoiceListBinding binding;
    private UserViewModel userViewModel;
    private InvoiceAdapter adapter;
    private boolean loaded = false;
    private List<Invoice> allInvoices = new ArrayList<>();
    private int tabIndex = 0;   // 0 Tất cả, 1 Chưa thu (còn nợ), 2 Đã thu
    private final LandlordInfo landlordInfo = new LandlordInfo();
    // Phải khởi tạo ở field (registerForActivityResult trước khi fragment STARTED)
    private final PdfActions pdfActions = new PdfActions(this);

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentUserInvoiceListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        userViewModel = new ViewModelProvider(this).get(UserViewModel.class);

        adapter = new InvoiceAdapter(new InvoiceAdapter.OnInvoiceClickListener() {
            @Override
            public void onExportPdf(Invoice invoice) {
                pdfActions.exportInvoice(invoice,
                        invoice.getRoomNumber() != null ? invoice.getRoomNumber() : getString(R.string.pdf_default_room),
                        invoice.getTenantName() != null ? invoice.getTenantName() : getString(R.string.pdf_default_tenant));
            }

            @Override
            public void onRecordPayment(Invoice invoice) {
                // Người thuê không có quyền ghi nhận thanh toán (nút "Tôi đã chuyển khoản" để Phần 6)
            }

            @Override
            public void onUndoPayment(Invoice invoice) {
                // Người thuê không có quyền hoàn tác thanh toán
            }

            @Override
            public void onDeleteInvoice(Invoice invoice) {
                // Người thuê không có quyền xóa hóa đơn
            }

            @Override
            public void onReportTransfer(Invoice invoice) {
                TransferDialogs.showReport(requireContext(), invoice, note ->
                        userViewModel.reportTransfer(invoice.getId(), note, transferResult(R.string.xfer_reported_ok)));
            }

            @Override
            public void onCancelTransferReport(Invoice invoice) {
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.xfer_cancel_title)
                        .setMessage(R.string.xfer_cancel_msg)
                        .setPositiveButton(R.string.xfer_btn_cancel, (d, w) ->
                                userViewModel.cancelTransferReport(invoice.getId(), transferResult(R.string.xfer_cancel_ok)))
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            }

            @Override
            public void onShowTransferGuide(Invoice invoice) {
                TransferDialogs.showGuide(requireContext(), landlordInfo.get(LandlordInfo.TRANSFER_INFO));
            }
        }, false);

        binding.rvInvoices.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvInvoices.setAdapter(adapter);

        binding.stateInvoices.setContentView(binding.rvInvoices);

        // Ngày thanh toán hằng tháng của chủ trọ (người thuê được đọc settings) để tính "Quá hạn"
        landlordInfo.load(() -> {
            if (binding != null) adapter.setPayDay(landlordInfo.get(LandlordInfo.PAY_DAY));
        });

        userViewModel.getMyInvoicesState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || loaded || st == null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateInvoices.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                binding.stateInvoices.showError(st, userViewModel::retryMyInvoices);
            }
        });

        userViewModel.getMyInvoices().observe(getViewLifecycleOwner(), invoices -> {
            if (binding == null || invoices == null) return;
            loaded = true;
            allInvoices = invoices;
            applyFilter();
        });

        binding.tabUserInvoices.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                tabIndex = tab.getPosition();
                applyFilter();
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });
    }

    private UserViewModel.UpdateCallback transferResult(int okMsg) {
        return new UserViewModel.UpdateCallback() {
            @Override
            public void onSuccess() {
                if (binding != null) Toast.makeText(requireContext(), okMsg, Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onError(String error) {
                if (binding != null) Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
            }
        };
    }

    // "Chưa thu" = còn nợ (chưa thu, thu một phần, quá hạn); "Đã thu" = đã thu đủ (cùng cách tính với Admin)
    private void applyFilter() {
        if (binding == null || !loaded) return;
        List<Invoice> result = new ArrayList<>();
        for (Invoice inv : allInvoices) {
            boolean paid = InvoiceCalculator.status(inv, "", null) == InvoiceCalculator.Status.PAID;
            if (tabIndex == 0 || (tabIndex == 1 && !paid) || (tabIndex == 2 && paid)) result.add(inv);
        }
        adapter.submitList(result);
        if (allInvoices.isEmpty()) {
            binding.stateInvoices.showEmpty(R.string.invoices_empty_title,
                    R.string.invoices_empty_msg, R.drawable.ic_receipt);
        } else if (result.isEmpty()) {
            binding.stateInvoices.showEmpty(R.string.inv_filter_empty_title,
                    R.string.inv_filter_empty_msg, R.drawable.ic_receipt);
        } else {
            binding.stateInvoices.showContent();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}