package com.example.manager_room.ui.admin;

import android.content.ContentResolver;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentAdminRoomDetailBinding;
import com.example.manager_room.ui.contract.ContractActivity;
import com.example.manager_room.util.RoomImageUtils;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

// Chi tiết phòng cho mọi trạng thái: trống, đang thuê, bảo trì
public class AdminRoomDetailFragment extends Fragment {

    private FragmentAdminRoomDetailBinding binding;
    private AdminViewModel adminViewModel;
    private String roomId = "";
    private Contract currentContract;
    private List<RentalRoom> roomsCache = new ArrayList<>();
    private RentalRoom currentRoom;
    private String lastStatus;
    private boolean deleting;
    private boolean tenantObserversAttached;
    private List<UserProfile> tenants = new ArrayList<>();
    private List<Contract> activeContracts = new ArrayList<>();

    // Ảnh phòng
    private boolean hasPhoto;
    private boolean photoBusy;
    private boolean photoRetry;
    private ActivityResultLauncher<PickVisualMediaRequest> pickPhoto;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) {
            roomId = getArguments().getString("roomId", "");
        }
        pickPhoto = registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
            if (uri != null) handlePickedPhoto(uri);
        });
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

        binding.stateRoomDetail.setContentView(binding.scrollRoomDetail);
        binding.stateRoomDetail.showLoading();
        binding.tvPhotoNote.setText(getString(R.string.rd_photo_note, RoomImageUtils.MAX_JPEG_BYTES / 1024));

        adminViewModel.getRoomsState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || st == null || currentRoom != null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateRoomDetail.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                binding.stateRoomDetail.showError(st, adminViewModel::retryRooms);
            }
        });

        adminViewModel.getAllRooms().observe(getViewLifecycleOwner(), rooms -> {
            if (rooms == null || binding == null) return;
            roomsCache = rooms;
            RentalRoom found = null;
            for (RentalRoom r : rooms) {
                if (roomId.equals(r.getId())) {
                    found = r;
                    break;
                }
            }
            if (found != null) {
                currentRoom = found;
                binding.stateRoomDetail.showContent();
                bindRoom(found);
            } else if (!deleting) {
                // Phòng bị xóa (ở máy khác) hoặc không tồn tại
                currentRoom = null;
                binding.stateRoomDetail.showEmpty(R.string.rd_gone_title, R.string.rd_gone_msg, R.drawable.ic_door_open);
            }
        });

        setupMenu();
        setupClickListeners();
        loadPhoto();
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
            // Lịch sử hóa đơn lọc sẵn theo phòng này (AdminInvoiceFragment đọc và xóa yêu cầu)
            new ViewModelProvider(requireActivity()).get(AdminNavState.class).requestInvoiceRoom(roomId);
            if (bottomNav != null) {
                bottomNav.setSelectedItemId(R.id.navigation_admin_invoices);
            }
        });

        binding.rowMeter.setOnClickListener(v -> {
            // Màn Điện nước chọn sẵn phòng này
            new ViewModelProvider(requireActivity()).get(AdminNavState.class).requestMeterRoom(roomId);
            if (bottomNav != null) {
                bottomNav.setSelectedItemId(R.id.navigation_admin_meter);
            }
        });

        binding.btnTerminateContract.setOnClickListener(v -> startMoveOut(bottomNav));
        binding.btnRenewContract.setOnClickListener(v -> {
            if (currentContract == null) return;
            ContractDialogs.showRenew(this, currentContract, adminViewModel, () -> {
                if (!alive()) return;
                loadTenant();
                loadHistory();
            });
        });
        binding.btnCreateContract.setOnClickListener(v -> {
            if (currentRoom != null) {
                ContractDialogs.showAssign(this, currentRoom, tenants, activeContracts, adminViewModel);
            }
        });
        binding.btnToggleMaintenance.setOnClickListener(v -> confirmToggleMaintenance());
        binding.btnDeleteRoom.setOnClickListener(v -> startDelete());

        binding.btnPickPhoto.setOnClickListener(v -> {
            if (photoBusy) return;
            pickPhoto.launch(new PickVisualMediaRequest.Builder()
                    .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                    .build());
        });
        binding.btnRemovePhoto.setOnClickListener(v -> confirmRemovePhoto());
        binding.llPhotoPlaceholder.setOnClickListener(v -> {
            if (photoRetry && !photoBusy) loadPhoto();
        });
        binding.tvHistoryMsg.setOnClickListener(v -> {
            if (historyRetry) loadHistory();
        });
    }

    private boolean historyRetry;

    private boolean alive() {
        return isAdded() && binding != null;
    }

    // ---------- Hiển thị phòng ----------
    private void bindRoom(RentalRoom room) {
        if (!alive()) return;

        AppCompatActivity activity = (AppCompatActivity) requireActivity();
        if (activity.getSupportActionBar() != null) {
            activity.getSupportActionBar().setTitle(getString(R.string.rd_title, room.getRoomNumber()));
        }

        String status = room.getStatus() == null ? "" : room.getStatus();
        boolean rented = "RENTED".equals(status);
        boolean available = "AVAILABLE".equals(status);
        boolean maintenance = !rented && !available;   // MAINTENANCE hoặc giá trị lạ

        int labelRes = available ? R.string.rd_status_available
                : (rented ? R.string.rd_status_rented : R.string.rd_status_maintenance);
        int colorRes = rented ? R.color.status_green : (available ? R.color.status_red : R.color.status_warning);
        int bgRes = rented ? R.color.status_green_bg : (available ? R.color.status_red_bg : R.color.status_warning_bg);
        int color = ContextCompat.getColor(requireContext(), colorRes);
        int bg = ContextCompat.getColor(requireContext(), bgRes);

        binding.tvDetailStatus.setText(getString(R.string.rd_status_label, getString(labelRes)));
        binding.tvDetailStatus.setTextColor(color);
        binding.cardStatus.setCardBackgroundColor(bg);
        binding.imgStatusIcon.setBackgroundTintList(ColorStateList.valueOf(color));
        binding.imgStatusIcon.setImageResource(rented ? R.drawable.ic_check
                : (available ? R.drawable.ic_door_open : R.drawable.ic_alert_triangle));
        if (!rented) {
            binding.tvDetailSince.setText(available ? R.string.rd_since_available : R.string.rd_since_maintenance);
        } else if (currentContract == null) {
            binding.tvDetailSince.setText("");
        }

        double area = room.getArea();
        String areaText = area == (long) area ? String.valueOf((long) area) : String.valueOf(area);
        binding.tvRoomInfo.setText(getString(R.string.rd_info,
                String.format(new Locale("vi", "VN"), "%,.0fđ", room.getPrice()), areaText));

        binding.sectionTenant.setVisibility(rented ? View.VISIBLE : View.GONE);
        binding.rowContract.setVisibility(rented ? View.VISIBLE : View.GONE);
        binding.rowMeter.setVisibility(rented ? View.VISIBLE : View.GONE);
        binding.btnTerminateContract.setVisibility(rented ? View.VISIBLE : View.GONE);
        binding.btnRenewContract.setVisibility(rented ? View.VISIBLE : View.GONE);
        binding.btnCreateContract.setVisibility(available ? View.VISIBLE : View.GONE);
        binding.btnToggleMaintenance.setVisibility(rented ? View.GONE : View.VISIBLE);
        binding.btnToggleMaintenance.setText(maintenance ? R.string.rd_action_maint_off : R.string.rd_action_maint_on);
        binding.btnDeleteRoom.setVisibility(rented ? View.GONE : View.VISIBLE);

        if (available) attachTenantObservers();

        // Trạng thái đổi (thuê mới, trả phòng, bảo trì...) thì nạp lại người thuê và lịch sử
        if (!status.equals(lastStatus)) {
            lastStatus = status;
            if (rented) {
                loadTenant();
            } else {
                currentContract = null;
            }
            loadHistory();
        }
    }

    // Danh sách người thuê chỉ cần khi phòng trống (để tạo hợp đồng)
    private void attachTenantObservers() {
        if (tenantObserversAttached) return;
        tenantObserversAttached = true;
        adminViewModel.getAllTenants().observe(getViewLifecycleOwner(), list -> {
            if (list != null) tenants = list;
        });
        adminViewModel.getActiveContracts().observe(getViewLifecycleOwner(), list -> {
            if (list != null) activeContracts = list;
        });
    }

    private void loadTenant() {
        adminViewModel.getTenantDetailsByRoom(roomId, new AdminViewModel.TenantDetailsCallback() {
            @Override
            public void onLoaded(UserProfile tenant, Contract contract) {
                if (!alive()) return;
                currentContract = contract;
                String name = tenant.getFullName();
                String phone = tenant.getPhone();
                binding.tvTenantName.setText(name.isEmpty() ? getString(R.string.rd_tenant_unknown) : name);
                binding.tvTenantPhone.setText(getString(R.string.rd_tenant_phone,
                        phone.isEmpty() ? getString(R.string.rd_tenant_unknown) : phone));
                binding.tvAvatar.setText(name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase());
                binding.tvDetailSince.setText(getString(R.string.rd_since_rented, formatDate(contract.getStartDate())));
                String remain = remainingText(contract.getEndDate());
                binding.tvContractSub.setText(contract.getRenewCount() > 0
                        ? getString(R.string.rn_contract_sub_renewed, remain, contract.getRenewCount())
                        : remain);
            }

            @Override
            public void onError(String error) {
                if (!alive()) return;
                currentContract = null;
                binding.tvAvatar.setText("?");
                binding.tvContractSub.setText(R.string.rd_row_contract_sub);
                binding.tvTenantName.setText(R.string.rd_tenant_none);
                binding.tvTenantPhone.setText("");
                binding.tvDetailSince.setText(error);
            }
        });
    }

    // ---------- Lịch sử hợp đồng của phòng ----------
    private void loadHistory() {
        if (!alive()) return;
        historyRetry = false;
        binding.llHistory.removeAllViews();
        binding.tvHistoryMsg.setVisibility(View.VISIBLE);
        binding.tvHistoryMsg.setText(R.string.rd_history_loading);
        adminViewModel.loadContractsByRoom(roomId, new AdminViewModel.ContractsCallback() {
            @Override
            public void onLoaded(List<Contract> contracts) {
                if (!alive()) return;
                renderHistory(contracts);
            }

            @Override
            public void onError(String error) {
                if (!alive()) return;
                historyRetry = true;
                binding.tvHistoryMsg.setText(R.string.rd_history_error);
            }
        });
    }

    private void renderHistory(List<Contract> contracts) {
        binding.llHistory.removeAllViews();
        if (contracts.isEmpty()) {
            binding.tvHistoryMsg.setVisibility(View.VISIBLE);
            binding.tvHistoryMsg.setText(R.string.rd_history_empty);
            return;
        }
        binding.tvHistoryMsg.setVisibility(View.GONE);
        ContractHistoryBinder.render(binding.llHistory, contracts, false, c -> {
            if (alive()) startActivity(ContractActivity.intentFor(requireContext(), c.getId()));
        });
    }

    // ---------- Bảo trì ----------
    private void confirmToggleMaintenance() {
        if (currentRoom == null) return;
        final boolean turnOn = "AVAILABLE".equals(currentRoom.getStatus());
        final String number = currentRoom.getRoomNumber();
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(turnOn ? R.string.rd_maint_on_title : R.string.rd_maint_off_title, number))
                .setMessage(turnOn ? R.string.rd_maint_on_msg : R.string.rd_maint_off_msg)
                .setPositiveButton(turnOn ? R.string.rd_action_maint_on : R.string.rd_action_maint_off, (d, w) -> {
                    binding.btnToggleMaintenance.setEnabled(false);
                    adminViewModel.setMaintenance(roomId, turnOn, new AdminViewModel.ActionCallback() {
                        @Override
                        public void onSuccess() {
                            if (!alive()) return;
                            binding.btnToggleMaintenance.setEnabled(true);
                            toast(turnOn ? R.string.rd_maint_on_done : R.string.rd_maint_off_done);
                        }

                        @Override
                        public void onError(String error) {
                            if (!alive()) return;
                            binding.btnToggleMaintenance.setEnabled(true);
                            toast(error);
                        }
                    });
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    // ---------- Xóa phòng ----------
    private void startDelete() {
        if (currentRoom == null) return;
        final String number = currentRoom.getRoomNumber();
        binding.btnDeleteRoom.setEnabled(false);
        adminViewModel.loadDeleteInfo(roomId, new AdminViewModel.DeleteInfoCallback() {
            @Override
            public void onLoaded(AdminViewModel.DeleteInfo info) {
                if (!alive()) return;
                binding.btnDeleteRoom.setEnabled(true);
                StringBuilder msg = new StringBuilder(getString(R.string.rd_delete_msg));
                if (info.contractCount > 0 || info.invoiceCount > 0) {
                    msg.append("\n\n").append(getString(R.string.rd_delete_history,
                            info.contractCount, info.invoiceCount));
                }
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(getString(R.string.rd_delete_title, number))
                        .setMessage(msg.toString())
                        .setPositiveButton(R.string.rd_delete_confirm, (d, w) -> doDelete())
                        .setNegativeButton(R.string.action_cancel, null)
                        .show();
            }

            @Override
            public void onError(String error) {
                if (!alive()) return;
                binding.btnDeleteRoom.setEnabled(true);
                toast(error);
            }
        });
    }

    private void doDelete() {
        if (!alive()) return;
        deleting = true;
        binding.btnDeleteRoom.setEnabled(false);
        adminViewModel.deleteRoom(roomId, new AdminViewModel.ActionCallback() {
            @Override
            public void onSuccess() {
                if (!isAdded()) return;
                toast(R.string.rd_delete_done);
                NavHostFragment.findNavController(AdminRoomDetailFragment.this).popBackStack();
            }

            @Override
            public void onError(String error) {
                deleting = false;
                if (!alive()) return;
                binding.btnDeleteRoom.setEnabled(true);
                toast(error);
            }
        });
    }

    // ---------- Ảnh phòng ----------
    private void loadPhoto() {
        if (!alive()) return;
        photoRetry = false;
        binding.llPhotoPlaceholder.setClickable(false);
        showPhotoMessage(R.string.rd_photo_loading);
        adminViewModel.loadRoomImage(roomId, new AdminViewModel.ImageCallback() {
            @Override
            public void onLoaded(String base64) {
                if (!alive()) return;
                if (base64 == null) {
                    showNoPhoto();
                    return;
                }
                io.execute(() -> {
                    Bitmap bmp = RoomImageUtils.fromBase64(base64);
                    postUi(() -> {
                        if (bmp == null) {
                            showPhotoError();
                        } else {
                            showPhoto(bmp);
                        }
                    });
                });
            }

            @Override
            public void onError(String error) {
                if (!alive()) return;
                showPhotoError();
            }
        });
    }

    private void handlePickedPhoto(Uri uri) {
        if (!alive() || photoBusy) return;
        setPhotoBusy(true);
        final ContentResolver cr = requireContext().getContentResolver();
        io.execute(() -> {
            try {
                byte[] jpeg = RoomImageUtils.compress(cr, uri);
                String base64 = RoomImageUtils.toBase64(jpeg);
                if (base64.length() > RoomImageUtils.MAX_BASE64_CHARS) {
                    throw new RoomImageUtils.TooBigException();
                }
                Bitmap bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
                postUi(() -> savePhoto(base64, jpeg.length, bmp));
            } catch (RoomImageUtils.TooBigException e) {
                postUi(() -> photoFailed(getString(R.string.rd_photo_too_big, RoomImageUtils.MAX_JPEG_BYTES / 1024)));
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                postUi(() -> photoFailed(getString(R.string.rd_photo_bad)));
            }
        });
    }

    private void savePhoto(String base64, int jpegBytes, Bitmap bmp) {
        if (bmp == null) {
            photoFailed(getString(R.string.rd_photo_bad));
            return;
        }
        adminViewModel.saveRoomImage(roomId, base64, jpegBytes, new AdminViewModel.ActionCallback() {
            @Override
            public void onSuccess() {
                if (!alive()) return;
                setPhotoBusy(false);
                showPhoto(bmp);
                toast(R.string.rd_photo_saved);
            }

            @Override
            public void onError(String error) {
                if (!alive()) return;
                photoFailed(error);
            }
        });
    }

    private void confirmRemovePhoto() {
        if (photoBusy) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.rd_photo_remove_title)
                .setPositiveButton(R.string.rd_photo_remove, (d, w) -> {
                    setPhotoBusy(true);
                    adminViewModel.deleteRoomImage(roomId, new AdminViewModel.ActionCallback() {
                        @Override
                        public void onSuccess() {
                            if (!alive()) return;
                            setPhotoBusy(false);
                            showNoPhoto();
                            toast(R.string.rd_photo_removed);
                        }

                        @Override
                        public void onError(String error) {
                            if (!alive()) return;
                            photoFailed(error);
                        }
                    });
                })
                .setNegativeButton(R.string.action_cancel, null)
                .show();
    }

    private void photoFailed(String message) {
        if (!alive()) return;
        setPhotoBusy(false);
        if (!hasPhoto) showNoPhoto();
        toast(message);
    }

    private void setPhotoBusy(boolean busy) {
        photoBusy = busy;
        binding.btnPickPhoto.setEnabled(!busy);
        binding.btnRemovePhoto.setEnabled(!busy);
        if (busy && !hasPhoto) showPhotoMessage(R.string.rd_photo_processing);
    }

    private void showPhoto(Bitmap bmp) {
        hasPhoto = true;
        photoRetry = false;
        binding.imgRoomPhoto.setImageBitmap(bmp);
        binding.imgRoomPhoto.setContentDescription(getString(R.string.rd_photo_cd,
                currentRoom != null ? currentRoom.getRoomNumber() : ""));
        binding.imgRoomPhoto.setVisibility(View.VISIBLE);
        binding.llPhotoPlaceholder.setVisibility(View.GONE);
        binding.btnPickPhoto.setText(R.string.rd_photo_change);
        binding.btnRemovePhoto.setVisibility(View.VISIBLE);
    }

    private void showNoPhoto() {
        hasPhoto = false;
        photoRetry = false;
        binding.imgRoomPhoto.setImageDrawable(null);
        binding.imgRoomPhoto.setVisibility(View.GONE);
        showPhotoMessage(R.string.rd_photo_none);
        binding.btnPickPhoto.setText(R.string.rd_photo_add);
        binding.btnRemovePhoto.setVisibility(View.GONE);
    }

    private void showPhotoError() {
        showNoPhoto();
        photoRetry = true;
        binding.llPhotoPlaceholder.setClickable(true);
        binding.tvPhotoMsg.setText(R.string.rd_photo_error);
    }

    private void showPhotoMessage(@StringRes int res) {
        binding.llPhotoPlaceholder.setVisibility(View.VISIBLE);
        binding.llPhotoPlaceholder.setClickable(false);
        binding.tvPhotoMsg.setText(res);
    }

    // Chạy trên luồng chính và bỏ qua nếu màn hình đã đóng
    private void postUi(Runnable r) {
        main.post(() -> {
            if (alive()) r.run();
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
                if (!alive()) return;
                binding.btnTerminateContract.setEnabled(true);

                if (!info.hasCurrentReading) {
                    Calendar cal = Calendar.getInstance();
                    new MaterialAlertDialogBuilder(requireContext())
                            .setTitle(R.string.move_out_need_meter_title)
                            .setMessage(getString(R.string.move_out_need_meter_msg,
                                    cal.get(Calendar.MONTH) + 1, cal.get(Calendar.YEAR)))
                            .setPositiveButton(R.string.move_out_go_meter, (d, w) -> {
                                new ViewModelProvider(requireActivity()).get(AdminNavState.class).requestMeterRoom(roomId);
                                if (bottomNav != null) {
                                    bottomNav.setSelectedItemId(R.id.navigation_admin_meter);
                                }
                            })
                            .setNegativeButton(R.string.rd_close, null)
                            .show();
                    return;
                }
                ContractDialogs.showMoveOut(AdminRoomDetailFragment.this, contract, info, adminViewModel,
                        () -> NavHostFragment.findNavController(AdminRoomDetailFragment.this)
                                .navigate(R.id.navigation_admin_invoice_create),
                        () -> { /* bindRoom tự nạp lại khi trạng thái phòng đổi */ });
            }

            @Override
            public void onError(String error) {
                if (!alive()) return;
                binding.btnTerminateContract.setEnabled(true);
                Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
            }
        });
    }

    // ---------- Tiện ích ----------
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
        if (endIso == null) return getString(R.string.rd_row_contract_sub);
        try {
            Date end = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(endIso);
            if (end == null) return getString(R.string.rd_row_contract_sub);

            long days = (end.getTime() - System.currentTimeMillis()) / TimeUnit.DAYS.toMillis(1);
            if (days < 0) return getString(R.string.rd_contract_expired);
            if (days >= 30) return getString(R.string.rd_contract_months_left, (int) (days / 30));

            return getString(R.string.rd_contract_days_left, (int) days);
        } catch (Exception e) {
            return getString(R.string.rd_row_contract_sub);
        }
    }

    private void showEditRoomDialog() {
        if (currentRoom == null) return;
        RoomDialogs.showEdit(this, currentRoom, roomsCache, adminViewModel);
    }

    private void toast(@StringRes int res) {
        if (isAdded()) Toast.makeText(requireContext(), res, Toast.LENGTH_SHORT).show();
    }

    private void toast(String message) {
        if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        main.removeCallbacksAndMessages(null);
        binding = null; // Tránh leak memory khi Fragment bị destroy view
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        io.shutdownNow();
    }
}
