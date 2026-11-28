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
import com.example.manager_room.databinding.FragmentUserHomeBinding;

import java.text.NumberFormat;
import java.util.Locale;

public class UserHomeFragment extends Fragment {
    private FragmentUserHomeBinding binding;
    private UserViewModel userViewModel;
    private final NumberFormat formatter = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));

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
                        binding.tvRoomName.setText("Phòng: " + room.getRoomNumber());
                        binding.tvRoomPrice.setText("Giá thuê: " + formatter.format(room.getPrice()));
                    }
                });

                // Lấy thông tin hóa đơn tháng mới nhất
                userViewModel.getLatestInvoice(contract.getId()).observe(getViewLifecycleOwner(), invoice -> {
                    if (invoice != null) {
                        binding.tvInvoiceMonth.setText("Tháng: " + invoice.getMonth() + "/" + invoice.getYear());
                        binding.tvInvoiceTotal.setText("Tổng tiền: " + formatter.format(invoice.getTotalAmount()));
                        if (invoice.isPaid()) {
                            binding.tvInvoiceStatus.setText("Trạng thái: Đã thanh toán");
                            binding.tvInvoiceStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_green));
                        } else {
                            binding.tvInvoiceStatus.setText("Trạng thái: Chưa thanh toán");
                            binding.tvInvoiceStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.status_red));
                        }
                    }
                });
            } else {
                // Không có hợp đồng ACTIVE (chưa thuê hoặc đã trả phòng)
                binding.tvRoomName.setText(R.string.user_no_contract_room);
                binding.tvRoomPrice.setText("Giá thuê: --");
                binding.tvInvoiceMonth.setText("Tháng: --/----");
                binding.tvInvoiceTotal.setText("Tổng tiền: --");
                binding.tvInvoiceStatus.setText(R.string.user_no_contract_hint);
                binding.tvInvoiceStatus.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_secondary));
            }
        });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}