package com.example.manager_room.ui.admin;

import android.graphics.Typeface;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.GridLayoutManager;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.databinding.FragmentAdminRoomListBinding;
import com.example.manager_room.databinding.ItemFormFieldBinding;
import com.example.manager_room.util.DialogUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class AdminRoomListFragment extends Fragment {
    private FragmentAdminRoomListBinding binding;
    private AdminViewModel adminViewModel;
    private RoomAdapter adapter;
    private List<UserProfile> tenantList = new ArrayList<>();
    private List<Contract> activeContracts = new ArrayList<>();
    private List<RentalRoom> allRooms = new ArrayList<>();
    private String query = "";
    private int tabIndex = 0;
    private boolean roomsLoaded = false;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminRoomListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adminViewModel = new ViewModelProvider(this).get(AdminViewModel.class);

        adapter = new RoomAdapter(room -> {
            if ("AVAILABLE".equals(room.getStatus())) {
                showAssignTenantDialog(room);
            } else if ("RENTED".equals(room.getStatus())) {
                Bundle args = new Bundle();
                args.putString("roomId", room.getId());
                NavHostFragment.findNavController(this)
                        .navigate(R.id.navigation_admin_room_detail, args);
            } else {
                toast(getString(R.string.room_maintenance_toast));
            }
        });
        adapter.setOnRoomLongClickListener(room ->
                RoomDialogs.showEdit(this, room, allRooms, adminViewModel));

        binding.rvAdminRooms.setLayoutManager(new GridLayoutManager(requireContext(),
                getResources().getInteger(R.integer.room_grid_span)));
        binding.stateRooms.setContentView(binding.rvAdminRooms);
        binding.rvAdminRooms.setAdapter(adapter);

        adminViewModel.getRoomsState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || roomsLoaded || st == null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateRooms.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                binding.stateRooms.showError(st, adminViewModel::retryRooms);
            }
        });

        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms != null) {
                roomsLoaded = true;
                allRooms = rooms;
                applyFilter();
            }
        });

        adminViewModel.getAllTenants().observe(getViewLifecycleOwner(), tenants -> {
            if (tenants != null) tenantList = tenants;
        });

        adminViewModel.getActiveContracts().observe(getViewLifecycleOwner(), contracts -> {
            if (contracts != null) activeContracts = contracts;
        });

        binding.tabRooms.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                tabIndex = tab.getPosition();
                applyFilter();
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });

        binding.etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                query = s.toString().trim().toLowerCase();
                applyFilter();
            }
        });

        binding.fabAddRoom.setOnClickListener(v -> showAddRoomDialog());
    }

    private void applyFilter() {
        if (binding == null) return;
        List<RentalRoom> result = new ArrayList<>();
        for (RentalRoom r : allRooms) {
            boolean okTab = tabIndex == 0
                    || (tabIndex == 1 && "RENTED".equals(r.getStatus()))
                    || (tabIndex == 2 && "AVAILABLE".equals(r.getStatus()));
            boolean okQuery = query.isEmpty()
                    || (r.getRoomNumber() != null && r.getRoomNumber().toLowerCase().contains(query));
            if (okTab && okQuery) result.add(r);
        }
        adapter.submitList(result);

        if (!roomsLoaded) return;
        if (!result.isEmpty()) {
            binding.stateRooms.showContent();
        } else if (allRooms.isEmpty()) {
            binding.stateRooms.showEmpty(R.string.rooms_empty_title, R.string.rooms_empty_msg, R.drawable.ic_door_open);
        } else {
            binding.stateRooms.showEmpty(R.string.rooms_search_empty_title, R.string.rooms_search_empty_msg, R.drawable.ic_search);
        }
    }

    // ---------- Hợp đồng cho phòng trống ----------
    private void showAssignTenantDialog(RentalRoom room) {
        if (tenantList.isEmpty()) {
            toast("Chưa có người thuê nào đăng ký tài khoản!");
            return;
        }

        // Bỏ người thuê đã có hợp đồng đang hiệu lực
        Set<String> busy = new HashSet<>();
        for (Contract c : activeContracts) busy.add(c.getTenantId());
        final List<UserProfile> candidates = new ArrayList<>();
        for (UserProfile u : tenantList) {
            if (!busy.contains(u.getUid())) candidates.add(u);
        }
        if (candidates.isEmpty()) {
            toast("Tất cả người thuê đã có hợp đồng đang hiệu lực!");
            return;
        }

        LinearLayout container = newContainer();
        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(container);

        TextView label = new TextView(requireContext());
        label.setText("Người thuê");
        label.setTypeface(label.getTypeface(), Typeface.BOLD);
        label.setPadding(0, 24, 0, 8);
        container.addView(label);

        List<String> names = new ArrayList<>();
        for (UserProfile u : candidates) {
            names.add(u.getFullName() + " (" + u.getPhone() + ")");
        }
        Spinner spinnerTenant = new Spinner(requireContext());
        ArrayAdapter<String> tenantAdapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, names);
        tenantAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerTenant.setAdapter(tenantAdapter);
        container.addView(spinnerTenant);

        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        Calendar cal = Calendar.getInstance();
        String today = f.format(cal.getTime());
        cal.add(Calendar.YEAR, 1);
        String nextYear = f.format(cal.getTime());

        ItemFormFieldBinding fStart = addField(container, "Ngày bắt đầu (yyyy-MM-dd)", InputType.TYPE_CLASS_TEXT, today);
        ItemFormFieldBinding fEnd = addField(container, "Ngày kết thúc (yyyy-MM-dd)", InputType.TYPE_CLASS_TEXT, nextYear);
        ItemFormFieldBinding fDeposit = addField(container, "Tiền cọc (VNĐ)", InputType.TYPE_CLASS_NUMBER,
                String.valueOf((long) room.getPrice()));

        DialogUtils.showForm(new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Tạo hợp đồng cho " + room.getRoomNumber())
                .setView(scroll)
                .setPositiveButton("Tạo hợp đồng", (d, w) -> {
                    int pos = spinnerTenant.getSelectedItemPosition();
                    if (pos < 0) return;
                    String start = fStart.etFieldValue.getText().toString().trim();
                    String end = fEnd.etFieldValue.getText().toString().trim();
                    String depositStr = fDeposit.etFieldValue.getText().toString().trim();

                    if (!isValidDateRange(start, end)) {
                        toast("Ngày không hợp lệ hoặc ngày kết thúc không sau ngày bắt đầu!");
                        return;
                    }
                    double deposit;
                    try {
                        deposit = depositStr.isEmpty() ? room.getPrice() : Double.parseDouble(depositStr);
                    } catch (NumberFormatException e) {
                        toast("Tiền cọc không hợp lệ!");
                        return;
                    }

                    adminViewModel.createContract(room.getId(), room.getRoomNumber(), candidates.get(pos),
                            start, end, room.getPrice(), deposit, "Thanh toán đầu tháng",
                            new AdminViewModel.ActionCallback() {
                                @Override
                                public void onSuccess() {
                                    toast("Lập hợp đồng thành công cho " + room.getRoomNumber() + "!");
                                }

                                @Override
                                public void onError(String error) {
                                    toast(error);
                                }
                            });
                })
                .setNegativeButton("Hủy", null));
    }

    // ---------- Thêm phòng ----------
    private void showAddRoomDialog() {
        LinearLayout container = newContainer();
        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(container);

        ItemFormFieldBinding fNumber = addField(container, "Số phòng (vd: P105)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, "");
        ItemFormFieldBinding fPrice = addField(container, "Giá phòng (VNĐ/tháng)", InputType.TYPE_CLASS_NUMBER, "");
        ItemFormFieldBinding fArea = addField(container, "Diện tích (m²)",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, "");

        DialogUtils.showForm(new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Thêm phòng mới")
                .setView(scroll)
                .setPositiveButton("Thêm", (d, w) -> {
                    String roomNum = fNumber.etFieldValue.getText().toString().trim();
                    String priceStr = fPrice.etFieldValue.getText().toString().trim();
                    String areaStr = fArea.etFieldValue.getText().toString().trim();

                    if (roomNum.isEmpty() || priceStr.isEmpty() || areaStr.isEmpty()) {
                        toast("Vui lòng nhập đủ thông tin!");
                        return;
                    }
                    if (RoomDialogs.isDuplicate(allRooms, roomNum, null)) {
                        toast("Số phòng đã tồn tại!");
                        return;
                    }
                    double price, area;
                    try {
                        price = Double.parseDouble(priceStr);
                        area = Double.parseDouble(areaStr);
                    } catch (NumberFormatException e) {
                        toast("Giá hoặc diện tích không hợp lệ!");
                        return;
                    }
                    if (price <= 0 || area <= 0) {
                        toast("Giá và diện tích phải lớn hơn 0!");
                        return;
                    }

                    adminViewModel.addRoom(roomNum, price, area, new AdminViewModel.ActionCallback() {
                        @Override
                        public void onSuccess() {
                            toast("Thêm phòng thành công!");
                        }

                        @Override
                        public void onError(String error) {
                            toast(error);
                        }
                    });
                })
                .setNegativeButton("Hủy", null));
    }

    // ---------- Tiện ích ----------
    private LinearLayout newContainer() {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout c = new LinearLayout(requireContext());
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(pad, 0, pad, pad);
        return c;
    }

    private ItemFormFieldBinding addField(LinearLayout container, String label, int inputType, String value) {
        ItemFormFieldBinding f = ItemFormFieldBinding.inflate(getLayoutInflater(), container, false);
        f.tvFieldLabel.setText(label);
        f.etFieldValue.setInputType(inputType);
        f.etFieldValue.setText(value);
        container.addView(f.getRoot());
        return f;
    }

    private boolean isValidDateRange(String start, String end) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setLenient(false);
            Date s = f.parse(start);
            Date e = f.parse(end);
            return s != null && e != null && e.after(s);
        } catch (Exception ex) {
            return false;
        }
    }

    private void toast(String message) {
        if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding == null) return;
        // Đi từ Tổng quan sang: chọn sẵn tab lọc (Đang thuê / Trống) rồi xóa yêu cầu
        int tab = new ViewModelProvider(requireActivity()).get(AdminNavState.class).consumeRoomTab();
        TabLayout.Tab target = tab >= 0 ? binding.tabRooms.getTabAt(tab) : null;
        if (target != null) target.select();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}