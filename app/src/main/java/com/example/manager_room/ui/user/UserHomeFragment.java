package com.example.manager_room.ui.user;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.ui.common.InvoiceStatusUi;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.LandlordInfo;
import com.example.manager_room.databinding.FragmentUserHomeBinding;

import java.text.NumberFormat;
import java.util.Locale;

public class UserHomeFragment extends Fragment {
    private FragmentUserHomeBinding binding;
    private UserViewModel userViewModel;
    private final NumberFormat formatter = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));
    private final LandlordInfo landlordInfo = new LandlordInfo();
    private Invoice latestInvoice;   // hóa đơn mới nhất của hợp đồng đang thuê (null nếu chưa có)

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentUserHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        userViewModel = new ViewModelProvider(this).get(UserViewModel.class);

        // Ngày thanh toán hằng tháng của chủ trọ (để tính "Quá hạn"); tải xong thì vẽ lại trạng thái
        landlordInfo.load(() -> {
            if (binding != null) renderInvoice();
        });

        // Lời chào theo tên gọi (từ cuối của họ tên); chưa có tên thì giữ "Khách thuê"
        userViewModel.getCurrentUser().observe(getViewLifecycleOwner(), user -> {
            if (binding == null || user == null) return;
            String full = user.getFullName() == null ? "" : user.getFullName().trim();
            if (full.isEmpty()) return;
            String[] parts = full.split("\\s+");
            binding.tvWelcome.setText(getString(R.string.user_welcome, parts[parts.length - 1]));
        });

        userViewModel.getActiveContract().observe(getViewLifecycleOwner(), contract -> {
            if (contract != null) {
                // Lấy thông tin phòng
                userViewModel.getRoomById(contract.getRoomId()).observe(getViewLifecycleOwner(), room -> {
                    if (room != null) {
                        binding.tvRoomName.setText(getString(R.string.user_room_name, room.getRoomNumber()));
                        binding.tvRoomPrice.setText(getString(R.string.user_room_price, formatter.format(room.getPrice())));
                    }
                });

                // Lấy thông tin hóa đơn tháng mới nhất
                userViewModel.getLatestInvoice(contract.getId()).observe(getViewLifecycleOwner(), invoice -> {
                    latestInvoice = invoice;
                    renderInvoice();
                });
            } else {
                // Không có hợp đồng ACTIVE (chưa thuê hoặc đã trả phòng)
                binding.tvRoomName.setText(R.string.user_no_contract_room);
                latestInvoice = null;
                binding.tvRoomPrice.setText(R.string.user_room_price_none);
                binding.tvInvoiceMonth.setText(R.string.user_inv_month_none);
                binding.tvInvoiceTotal.setText(R.string.user_inv_total_none);
                binding.tvInvoiceStatus.setText(R.string.user_no_contract_hint);
                binding.tvInvoiceStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            }
        });
    }

    // Hóa đơn mới nhất: tháng, tổng tiền, trạng thái 4 mức (kèm số còn nợ khi đã thu một phần)
    private void renderInvoice() {
        if (binding == null || latestInvoice == null) return;
        Invoice invoice = latestInvoice;
        InvoiceCalculator.Status status = InvoiceCalculator.status(invoice,
                landlordInfo.get(LandlordInfo.PAY_DAY), InvoiceCalculator.today());
        long collected = InvoiceCalculator.collected(invoice);
        long remaining = InvoiceCalculator.remaining(invoice);

        binding.tvInvoiceMonth.setText(getString(R.string.user_inv_month, invoice.getMonth(), invoice.getYear()));
        binding.tvInvoiceTotal.setText(getString(R.string.user_inv_total, formatter.format(invoice.getTotalAmount())));
        String label = getString(InvoiceStatusUi.labelRes(status));
        binding.tvInvoiceStatus.setText(collected > 0 && remaining > 0
                ? getString(R.string.user_inv_status_remaining, label, InvoiceStatusUi.money(remaining))
                : getString(R.string.user_inv_status, label));
        binding.tvInvoiceStatus.setTextColor(ContextCompat.getColor(requireContext(),
                status == InvoiceCalculator.Status.UNPAID ? R.color.status_red : InvoiceStatusUi.colorRes(status)));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}