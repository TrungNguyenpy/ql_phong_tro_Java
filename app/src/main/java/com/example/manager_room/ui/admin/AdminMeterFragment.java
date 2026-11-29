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

import com.example.manager_room.R;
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

    private final List<Integer> years = new ArrayList<>();
    private int curMonth, curYear;
    private int contextRequest = 0;   // bỏ qua kết quả của lần tải cũ khi người dùng đổi lựa chọn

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

        setupPeriodSpinners();

        // Chỉ liệt kê phòng đang thuê (phòng trống/bảo trì không có người thuê để ghi số)
        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms == null || binding == null) return;
            int keep = binding.spinnerRooms.getSelectedItemPosition();
            String keepId = keep >= 0 && keep < roomList.size() ? roomList.get(keep).getId() : null;

            roomList = new ArrayList<>();
            List<String> roomNames = new ArrayList<>();
            for (RentalRoom r : rooms) {
                if ("RENTED".equals(r.getStatus())) {
                    roomList.add(r);
                    roomNames.add(getString(R.string.inv_room, r.getRoomNumber()));
                }
            }

            ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                    android.R.layout.simple_spinner_item, roomNames);
            adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            binding.spinnerRooms.setAdapter(adapter);

            if (roomList.isEmpty()) {
                selectedRoomId = null;
                contextRequest++;
                binding.llInitial.setVisibility(View.GONE);
                binding.tvOldHint.setText(R.string.meter_no_rented_rooms);
                binding.btnSaveMeter.setEnabled(false);
                return;
            }
            binding.btnSaveMeter.setEnabled(true);

            // Phòng được yêu cầu từ Chi tiết phòng thắng; không thì giữ phòng đang chọn nếu còn trong danh sách
            String requested = new ViewModelProvider(requireActivity()).get(AdminNavState.class).consumeMeterRoom();
            String wantId = requested.isEmpty() ? keepId : requested;
            int index = 0;
            for (int i = 0; i < roomList.size(); i++) {
                if (roomList.get(i).getId().equals(wantId)) {
                    index = i;
                    break;
                }
            }
            binding.spinnerRooms.setSelection(index);
            selectedRoomId = roomList.get(index).getId();
            refreshContext();
        });

        AdapterView.OnItemSelectedListener refreshListener = new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                refreshContext();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        };

        binding.spinnerRooms.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View v, int position, long id) {
                if (position >= 0 && position < roomList.size()) {
                    selectedRoomId = roomList.get(position).getId();
                    refreshContext();
                }
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {
                selectedRoomId = null;
            }
        });
        binding.spinnerMonth.setOnItemSelectedListener(refreshListener);
        binding.spinnerYear.setOnItemSelectedListener(refreshListener);

        binding.btnSaveMeter.setOnClickListener(v -> saveReading());
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding == null) return;
        // Quay lại tab Điện nước từ Chi tiết phòng khi danh sách phòng đã có sẵn
        String requested = new ViewModelProvider(requireActivity()).get(AdminNavState.class).consumeMeterRoom();
        if (requested.isEmpty()) return;
        for (int i = 0; i < roomList.size(); i++) {
            if (roomList.get(i).getId().equals(requested)) {
                binding.spinnerRooms.setSelection(i);
                break;
            }
        }
    }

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

        // Năm hiện tại trước, lùi dần 3 năm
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

    // Tải số cũ của kỳ đang chọn, hiện/ẩn ô "Chỉ số đầu kỳ"
    private void refreshContext() {
        if (binding == null || selectedRoomId == null) return;
        final int request = ++contextRequest;
        adminViewModel.loadMeterContext(selectedRoomId, selectedMonth(), selectedYear(),
                new AdminViewModel.MeterContextCallback() {
                    @Override
                    public void onLoaded(AdminViewModel.MeterContext c) {
                        if (binding == null || request != contextRequest) return;

                        StringBuilder hint = new StringBuilder();
                        if (c.hasPrev || c.hasExisting) {
                            hint.append(getString(R.string.meter_hint_old, c.oldElectricity, c.oldWater));
                        }
                        if (c.hasExisting) {
                            hint.append('\n').append(getString(R.string.meter_hint_existing,
                                    c.existingNewElectricity, c.existingNewWater));
                        }
                        if (c.hasNext) {
                            hint.append('\n').append(getString(R.string.meter_hint_next,
                                    c.nextOldElectricity, c.nextOldWater));
                        }
                        binding.tvOldHint.setText(hint.length() == 0
                                ? getString(R.string.meter_hint_none) : hint.toString());

                        if (!c.hasPrev) {
                            binding.llInitial.setVisibility(View.VISIBLE);
                            if (c.hasExisting) {
                                binding.etInitElectricity.setText(String.valueOf(c.oldElectricity));
                                binding.etInitWater.setText(String.valueOf(c.oldWater));
                            } else {
                                binding.etInitElectricity.setText("");
                                binding.etInitWater.setText("");
                            }
                        } else {
                            binding.llInitial.setVisibility(View.GONE);
                        }
                    }

                    @Override
                    public void onError(String error) {
                        if (binding == null || request != contextRequest) return;
                        binding.tvOldHint.setText(error);
                    }
                });
    }

    private void saveReading() {
        if (selectedRoomId == null) {
            toast(getString(R.string.meter_err_pick_room));
            return;
        }

        String elecStr = binding.etNewElectricity.getText().toString().trim();
        String waterStr = binding.etNewWater.getText().toString().trim();
        if (elecStr.isEmpty() || waterStr.isEmpty()) {
            toast(getString(R.string.meter_err_fill_all));
            return;
        }

        int newElec, newWater;
        try {
            newElec = Integer.parseInt(elecStr);
            newWater = Integer.parseInt(waterStr);
        } catch (NumberFormatException e) {
            toast(getString(R.string.meter_err_invalid));
            return;
        }

        Integer initElec = null, initWater = null;
        if (binding.llInitial.getVisibility() == View.VISIBLE) {
            String ie = binding.etInitElectricity.getText().toString().trim();
            String iw = binding.etInitWater.getText().toString().trim();
            if (ie.isEmpty() || iw.isEmpty()) {
                toast(getString(R.string.meter_err_need_initial));
                return;
            }
            try {
                initElec = Integer.parseInt(ie);
                initWater = Integer.parseInt(iw);
            } catch (NumberFormatException e) {
                toast(getString(R.string.meter_err_initial_invalid));
                return;
            }
        }

        int month = selectedMonth();
        int year = selectedYear();
        if (year * 100 + month > curYear * 100 + curMonth) {
            toast(getString(R.string.meter_err_future));
            return;
        }

        binding.btnSaveMeter.setEnabled(false);
        adminViewModel.saveOrUpdateMeterReading(selectedRoomId, month, year, newElec, newWater,
                initElec, initWater, new AdminViewModel.SaveCallback() {
                    @Override
                    public void onSuccess(String message) {
                        if (binding == null) return;
                        binding.btnSaveMeter.setEnabled(true);
                        toast(message);
                        binding.etNewElectricity.setText("");
                        binding.etNewWater.setText("");
                        refreshContext();
                    }

                    @Override
                    public void onError(String error) {
                        if (binding == null) return;
                        binding.btnSaveMeter.setEnabled(true);
                        toast(error);
                    }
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
