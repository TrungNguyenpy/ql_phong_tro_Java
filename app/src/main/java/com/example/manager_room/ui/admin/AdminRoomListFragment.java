package com.example.manager_room.ui.admin;

import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.GridLayoutManager;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentAdminRoomListBinding;
import com.example.manager_room.databinding.ItemFormFieldBinding;
import com.example.manager_room.util.DialogUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.List;

public class AdminRoomListFragment extends Fragment {
    private FragmentAdminRoomListBinding binding;
    private AdminViewModel adminViewModel;
    private RoomAdapter adapter;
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
        // Dùng chung ViewModel của Activity với Chi tiết phòng để không nhân đôi listener Firestore
        adminViewModel = new ViewModelProvider(requireActivity()).get(AdminViewModel.class);

        adapter = new RoomAdapter(room -> {
            // Mọi trạng thái (trống, đang thuê, bảo trì) đều mở Chi tiết phòng
            Bundle args = new Bundle();
            args.putString("roomId", room.getId());
            NavHostFragment.findNavController(this)
                    .navigate(R.id.navigation_admin_room_detail, args);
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

    // ---------- Thêm phòng ----------
    private void showAddRoomDialog() {
        LinearLayout container = newContainer();
        ScrollView scroll = new ScrollView(requireContext());
        scroll.addView(container);

        ItemFormFieldBinding fNumber = addField(container, R.string.room_f_number,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, "");
        ItemFormFieldBinding fPrice = addField(container, R.string.room_f_price, InputType.TYPE_CLASS_NUMBER, "");
        ItemFormFieldBinding fArea = addField(container, R.string.room_f_area,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, "");

        DialogUtils.showForm(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.room_add_title)
                .setView(scroll)
                .setPositiveButton(R.string.room_add_ok, (d, w) -> {
                    String roomNum = fNumber.etFieldValue.getText().toString().trim();
                    String priceStr = fPrice.etFieldValue.getText().toString().trim();
                    String areaStr = fArea.etFieldValue.getText().toString().trim();

                    if (roomNum.isEmpty() || priceStr.isEmpty() || areaStr.isEmpty()) {
                        toast(getString(R.string.room_err_fill_all));
                        return;
                    }
                    if (RoomDialogs.isDuplicate(allRooms, roomNum, null)) {
                        toast(getString(R.string.room_err_dup));
                        return;
                    }
                    double price, area;
                    try {
                        price = Double.parseDouble(priceStr);
                        area = Double.parseDouble(areaStr);
                    } catch (NumberFormatException e) {
                        toast(getString(R.string.room_err_number_format));
                        return;
                    }
                    if (price <= 0 || area <= 0) {
                        toast(getString(R.string.room_err_positive));
                        return;
                    }

                    adminViewModel.addRoom(roomNum, price, area, new AdminViewModel.ActionCallback() {
                        @Override
                        public void onSuccess() {
                            toast(getString(R.string.room_added));
                        }

                        @Override
                        public void onError(String error) {
                            toast(error);
                        }
                    });
                })
                .setNegativeButton(R.string.action_cancel, null));
    }

    // ---------- Tiện ích ----------
    private LinearLayout newContainer() {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout c = new LinearLayout(requireContext());
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(pad, 0, pad, pad);
        return c;
    }

    private ItemFormFieldBinding addField(LinearLayout container, int labelRes, int inputType, String value) {
        ItemFormFieldBinding f = ItemFormFieldBinding.inflate(getLayoutInflater(), container, false);
        f.tvFieldLabel.setText(labelRes);
        f.etFieldValue.setInputType(inputType);
        f.etFieldValue.setText(value);
        container.addView(f.getRoot());
        return f;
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