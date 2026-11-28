package com.example.manager_room.ui.admin;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.databinding.FragmentAdminInvoiceCreateBinding;
import com.example.manager_room.util.LandlordInfo;

import java.util.ArrayList;
import java.util.List;

public class AdminInvoiceCreateFragment extends Fragment {
    private FragmentAdminInvoiceCreateBinding binding;
    private AdminViewModel adminViewModel;
    private List<RentalRoom> roomList = new ArrayList<>();
    private final LandlordInfo landlordInfo = new LandlordInfo();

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

        // Chỉ liệt kê phòng đang thuê (phòng trống chưa có hợp đồng nên không lập được hóa đơn)
        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms == null) return;
            roomList = new ArrayList<>();
            List<String> roomNames = new ArrayList<>();
            for (RentalRoom r : rooms) {
                if ("RENTED".equals(r.getStatus())) {
                    roomList.add(r);
                    roomNames.add("Phòng " + r.getRoomNumber());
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
            if (binding.etElectricRate.getText().length() == 0 && elec != null) {
                binding.etElectricRate.setText(elec);
            }
            if (binding.etWaterRate.getText().length() == 0 && water != null) {
                binding.etWaterRate.setText(water);
            }
            binding.tvRateHint.setVisibility(elec == null || water == null ? View.VISIBLE : View.GONE);
        });

        binding.btnGenerateInvoice.setOnClickListener(v -> {
            int selectedPos = binding.spinnerRooms.getSelectedItemPosition();
            if (selectedPos < 0 || roomList.isEmpty()) {
                Toast.makeText(requireContext(), "Chưa có phòng đang thuê để lập hóa đơn!", Toast.LENGTH_SHORT).show();
                return;
            }

            String elecRateStr = binding.etElectricRate.getText().toString().trim();
            String waterRateStr = binding.etWaterRate.getText().toString().trim();
            String serviceFeeStr = binding.etServiceFee.getText().toString().trim();
            if (elecRateStr.isEmpty() || waterRateStr.isEmpty() || serviceFeeStr.isEmpty()) {
                Toast.makeText(requireContext(), "Nhập đầy đủ đơn giá!", Toast.LENGTH_SHORT).show();
                return;
            }

            final double elecRate, waterRate, serviceFee;
            try {
                elecRate = Double.parseDouble(elecRateStr);
                waterRate = Double.parseDouble(waterRateStr);
                serviceFee = Double.parseDouble(serviceFeeStr);
            } catch (NumberFormatException e) {
                Toast.makeText(requireContext(), "Đơn giá hoặc phí dịch vụ không hợp lệ!", Toast.LENGTH_SHORT).show();
                return;
            }

            RentalRoom selectedRoom = roomList.get(selectedPos);
            adminViewModel.createOrUpdateInvoice(selectedRoom.getId(), elecRate, waterRate, serviceFee,
                    new AdminViewModel.SaveCallback() {
                        @Override
                        public void onSuccess(String message) {
                            if (getActivity() == null) return;
                            getActivity().runOnUiThread(() -> {
                                Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
                                NavHostFragment.findNavController(AdminInvoiceCreateFragment.this).popBackStack();
                            });
                        }

                        @Override
                        public void onError(String error) {
                            if (getActivity() == null) return;
                            getActivity().runOnUiThread(() ->
                                    Toast.makeText(requireContext(), error, Toast.LENGTH_SHORT).show());
                        }
                    });
        });
    }

    // Trả về chuỗi số hợp lệ (vd "3500") hoặc null nếu chưa cấu hình / sai định dạng
    private static String validRate(String raw) {
        if (raw == null) return null;
        String t = raw.trim();
        return t.matches("\\d+(\\.\\d+)?") ? t : null;
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}