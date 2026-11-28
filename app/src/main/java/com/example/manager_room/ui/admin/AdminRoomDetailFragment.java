package com.example.manager_room.ui.admin;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.databinding.FragmentAdminRoomDetailBinding;
import com.example.manager_room.ui.contract.ContractActivity;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.text.NumberFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

public class AdminRoomDetailFragment extends Fragment {

    private FragmentAdminRoomDetailBinding binding;
    private AdminViewModel adminViewModel;
    private String roomId = "";
    private Contract currentContract;
    private List<RentalRoom> roomsCache = new ArrayList<>();
    private RentalRoom currentRoom;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            roomId = getArguments().getString("roomId", "");
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminRoomDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        // Scope ViewModel theo Activity để dùng chung dữ liệu với các màn hình khác
        adminViewModel = new ViewModelProvider(requireActivity()).get(AdminViewModel.class);

        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms == null) return;
            roomsCache = rooms;
            for (RentalRoom r : rooms) {
                if (roomId.equals(r.getId())) {
                    currentRoom = r;
                    bindRoom(r);
                    break;
                }
            }
        });

        setupMenu();
        loadTenant();
        setupClickListeners();
    }

    private void setupMenu() {
        MenuHost menuHost = requireActivity();
        menuHost.addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                menuInflater.inflate(R.menu.room_detail_menu, menu);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                if (menuItem.getItemId() == R.id.action_edit_room) {
                    showEditRoomDialog();
                    return true;
                }
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    private void setupClickListeners() {
        BottomNavigationView bottomNav = requireActivity().findViewById(R.id.bottomNavigationAdmin);

        binding.rowContract.setOnClickListener(v -> {
            Intent intent = new Intent(requireContext(), ContractActivity.class);
            intent.putExtra(ContractActivity.EXTRA_ROOM_ID, roomId);
            startActivity(intent);
        });

        binding.rowInvoices.setOnClickListener(v -> {
            if (bottomNav != null) {
                bottomNav.setSelectedItemId(R.id.navigation_admin_invoices);
            }
        });

        binding.rowMeter.setOnClickListener(v -> {
            if (bottomNav != null) {
                bottomNav.setSelectedItemId(R.id.navigation_admin_meter);
            }
        });

        binding.btnTerminateContract.setOnClickListener(v -> startMoveOut(bottomNav));
    }

    private void bindRoom(RentalRoom room) {
        if (binding == null || !isAdded()) return;

        AppCompatActivity activity = (AppCompatActivity) requireActivity();
        if (activity.getSupportActionBar() != null) {
            activity.getSupportActionBar().setTitle("Phòng " + room.getRoomNumber());
        }

        String status = room.getStatus();
        boolean rented = "RENTED".equals(status);
        String label = rented ? "Đang thuê" : ("AVAILABLE".equals(status) ? "Còn trống" : "Bảo trì");

        int color = ContextCompat.getColor(requireContext(), rented ? R.color.status_green : R.color.status_red);
        int bg = ContextCompat.getColor(requireContext(), rented ? R.color.status_green_bg : R.color.status_red_bg);

        binding.tvDetailStatus.setText("Trạng thái: " + label);
        binding.tvDetailStatus.setTextColor(color);
        binding.cardStatus.setCardBackgroundColor(bg);
        binding.imgStatusIcon.setBackgroundTintList(ColorStateList.valueOf(color));
        binding.imgStatusIcon.setImageResource(rented ? R.drawable.ic_check : R.drawable.ic_door_open);
        binding.btnTerminateContract.setVisibility(rented ? View.VISIBLE : View.GONE);
    }

    private void loadTenant() {
        adminViewModel.getTenantDetailsByRoom(roomId, new AdminViewModel.TenantDetailsCallback() {
            @Override
            public void onLoaded(UserProfile tenant, Contract contract) {
                if (!isAdded() || binding == null) return;
                currentContract = contract;
                String name = tenant.getFullName();
                String phone = tenant.getPhone();
                binding.tvTenantName.setText(name.isEmpty() ? "Chưa cập nhật" : name);
                binding.tvTenantPhone.setText("SĐT: " + (phone.isEmpty() ? "Chưa cập nhật" : phone));
                binding.tvAvatar.setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase());
                binding.tvDetailSince.setText("Kể từ ngày " + formatDate(contract.getStartDate()));
                binding.tvContractSub.setText(remainingText(contract.getEndDate()));
            }

            @Override
            public void onError(String error) {
                if (!isAdded() || binding == null) return;
                currentContract = null;
                binding.tvAvatar.setText("?");
                binding.tvContractSub.setText("Chi tiết điều khoản và thời hạn");
                binding.tvTenantName.setText("Chưa có người thuê");
                binding.tvTenantPhone.setText("");
                binding.tvDetailSince.setText(error);
            }
        });
    }

    // ---------- Trả phòng ----------
    private void startMoveOut(BottomNavigationView bottomNav) {
        if (currentContract == null || currentContract.getId() == null) {
            Toast.makeText(requireContext(), R.string.move_out_no_contract, Toast.LENGTH_SHORT).show();
            return;
        }
        final Contract contract = currentContract;
        binding.btnTerminateContract.setEnabled(false);
        adminViewModel.loadMoveOutInfo(roomId, contract.getId(), new AdminViewModel.MoveOutInfoCallback() {
            @Override
            public void onLoaded(AdminViewModel.MoveOutInfo info) {
                if (!isAdded() || binding == null) return;
                binding.btnTerminateContract.setEnabled(true);

                if (!info.hasCurrentReading) {
                    Calendar cal = Calendar.getInstance();
                    new MaterialAlertDialogBuilder(requireContext())
                            .setTitle(R.string.move_out_need_meter_title)
                            .setMessage(getString(R.string.move_out_need_meter_msg,
                                    cal.get(Calendar.MONTH) + 1, cal.get(Calendar.YEAR)))
                            .setPositiveButton(R.string.move_out_go_meter, (d, w) -> {
                                if (bottomNav != null) {
                                    bottomNav.setSelectedItemId(R.id.navigation_admin_meter);
                                }
                            })
                            .setNegativeButton("Đóng", null)
                            .show();
                    return;
                }
                showMoveOutConfirm(contract, info);
            }

            @Override
            public void onError(String error) {
                if (!isAdded() || binding == null) return;
                binding.btnTerminateContract.setEnabled(true);
                Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
            }
        });
    }

    private void showMoveOutConfirm(Contract contract, AdminViewModel.MoveOutInfo info) {
        NumberFormat money = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));
        double diff = contract.getDeposit() - info.unpaidTotal;

        StringBuilder sb = new StringBuilder();
        sb.append("Người thuê: ").append(contract.getTenantName()).append('\n');
        sb.append("Tiền cọc: ").append(money.format(contract.getDeposit())).append('\n');
        sb.append("Hóa đơn chưa thu: ").append(info.unpaidCount)
                .append(" (").append(money.format(info.unpaidTotal)).append(")\n\n");
        if (diff >= 0) {
            sb.append("Hoàn lại cho người thuê: ").append(money.format(diff));
        } else {
            sb.append("Người thuê còn thiếu: ").append(money.format(-diff));
        }
        if (!info.hasCurrentInvoice) {
            sb.append("\n\nLưu ý: chưa có hóa đơn kỳ hiện tại, tiền điện nước kỳ này chưa được tính vào số trên.");
        }
        sb.append("\n\nHợp đồng sẽ chuyển sang đã chấm dứt và phòng về trạng thái trống.");

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.move_out_title, contract.getRoomNumber()))
                .setMessage(sb.toString())
                .setPositiveButton(R.string.move_out_confirm, (d, w) -> {
                    binding.btnTerminateContract.setEnabled(false);
                    adminViewModel.terminateContract(roomId, contract.getId(), new AdminViewModel.ActionCallback() {
                        @Override
                        public void onSuccess() {
                            if (!isAdded() || binding == null) return;
                            binding.btnTerminateContract.setEnabled(true);
                            Toast.makeText(requireContext(), R.string.move_out_done, Toast.LENGTH_LONG).show();
                            loadTenant();
                        }

                        @Override
                        public void onError(String error) {
                            if (!isAdded() || binding == null) return;
                            binding.btnTerminateContract.setEnabled(true);
                            Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Hủy", null)
                .show();
    }

    private String formatDate(String iso) {
        if (iso == null) return "";
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso);
            return d != null ? new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(d) : iso;
        } catch (Exception e) {
            return iso;
        }
    }

    private String remainingText(String endIso) {
        if (endIso == null) return "Chi tiết điều khoản và thời hạn";
        try {
            Date end = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(endIso);
            if (end == null) return "Chi tiết điều khoản và thời hạn";

            long days = (end.getTime() - System.currentTimeMillis()) / TimeUnit.DAYS.toMillis(1);
            if (days < 0) return "Đã hết hạn";
            if (days >= 30) return "Còn hạn " + (days / 30) + " tháng";

            return "Còn " + days + " ngày";
        } catch (Exception e) {
            return "Chi tiết điều khoản và thời hạn";
        }
    }

    private void showEditRoomDialog() {
        if (currentRoom == null) return;
        RoomDialogs.showEdit(this, currentRoom, roomsCache, adminViewModel);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null; // Tránh leak memory khi Fragment bị destroy view
    }
}