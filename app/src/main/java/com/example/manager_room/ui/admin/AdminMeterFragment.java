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

import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.databinding.FragmentAdminMeterBinding;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

public class AdminMeterFragment extends Fragment {
    private FragmentAdminMeterBinding binding;
    private AdminViewModel adminViewModel;
    private List<RentalRoom> roomList = new ArrayList<>();
    private String selectedRoomId = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminMeterBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adminViewModel = new ViewModelProvider(this).get(AdminViewModel.class);

        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms == null || rooms.isEmpty() || binding == null) return;
            int keep = binding.spinnerRooms.getSelectedItemPosition();
            roomList = rooms;

            List<String> roomNames = new ArrayList<>();
            for (RentalRoom r : rooms) roomNames.add("Phòng " + r.getRoomNumber());

            ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                    android.R.layout.simple_spinner_item, roomNames);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            binding.spinnerRooms.setAdapter(adapter);

            int index = keep >= 0 && keep < roomList.size() ? keep : 0;
            binding.spinnerRooms.setSelection(index);
            selectedRoomId = roomList.get(index).getId();
        });

        binding.spinnerRooms.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (position >= 0 && position < roomList.size()) {
                    selectedRoomId = roomList.get(position).getId();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                selectedRoomId = null;
            }
        });

        binding.btnSaveMeter.setOnClickListener(v -> {
            if (selectedRoomId == null) {
                toast("Vui lòng chọn phòng trọ trước!");
                return;
            }

            String elecStr = binding.etNewElectricity.getText().toString().trim();
            String waterStr = binding.etNewWater.getText().toString().trim();
            if (elecStr.isEmpty() || waterStr.isEmpty()) {
                toast("Vui lòng nhập đầy đủ chỉ số!");
                return;
            }

            int newElec, newWater;
            try {
                newElec = Integer.parseInt(elecStr);
                newWater = Integer.parseInt(waterStr);
            } catch (NumberFormatException e) {
                toast("Chỉ số không hợp lệ!");
                return;
            }

            Calendar calendar = Calendar.getInstance();
            int month = calendar.get(Calendar.MONTH) + 1;
            int year = calendar.get(Calendar.YEAR);

            adminViewModel.saveOrUpdateMeterReading(selectedRoomId, month, year, newElec, newWater,
                    new AdminViewModel.SaveCallback() {
                        @Override
                        public void onSuccess(String message) {
                            if (binding == null) return;
                            toast(message);
                            binding.etNewElectricity.setText("");
                            binding.etNewWater.setText("");
                        }

                        @Override
                        public void onError(String error) {
                            toast(error);
                        }
                    });
        });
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