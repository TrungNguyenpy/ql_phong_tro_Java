package com.example.manager_room.ui.user;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentUserHomeBinding;
import com.example.manager_room.ui.common.InvoiceStatusUi;
import com.example.manager_room.ui.admin.ContractHistoryBinder;
import com.example.manager_room.util.ContractDates;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.LandlordInfo;
import com.example.manager_room.util.RentPrice;
import com.google.android.material.bottomnavigation.BottomNavigationView;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

/**
 * Trang chính người thuê (Phần 6B): ảnh phòng, phòng và giá hợp đồng, hóa đơn mới nhất, số ngày hợp đồng.
 * Dùng UserViewModel chung theo Activity (dữ liệu giữ khi đổi tab, khóa theo UID nên không lẫn tài khoản).
 */
public class UserHomeFragment extends Fragment {
    private FragmentUserHomeBinding binding;
    private UserViewModel userViewModel;
    private final NumberFormat formatter = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));
    private final LandlordInfo landlordInfo = new LandlordInfo();

    private boolean loaded = false;          // đã có dữ liệu hợp đồng lần đầu
    private Contract contract;               // hợp đồng ACTIVE (null nếu chưa thuê hoặc đã trả phòng)
    private RentalRoom room;
    private UserViewModel.PhotoState photo;
    private List<Invoice> invoices;          // null = chưa tải xong
    private LoadState invoiceState;
    private Integer openIssues;              // null = chưa tải xong
    private LoadState issueState;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentUserHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        userViewModel = UserViewModel.of(this);

        binding.stateHome.setContentView(binding.llHomeContent);
        binding.stateHome.showLoading();

        // Ngày thanh toán hằng tháng của chủ trọ (để tính "Quá hạn"); tải xong thì vẽ lại hóa đơn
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

        // Đang tải / lỗi khi chưa có dữ liệu hợp đồng lần đầu
        userViewModel.getMyContractsState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || loaded || st == null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateHome.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                binding.stateHome.showError(st, userViewModel::retryMyContracts);
            }
        });

        userViewModel.getActiveContract().observe(getViewLifecycleOwner(), c -> {
            if (binding == null) return;
            loaded = true;
            contract = c;
            // Thẻ Báo sự cố luôn hiện sau khi biết hợp đồng (kể cả đã trả phòng, để xem sự cố cũ)
            binding.homeIssuePart.getRoot().setVisibility(View.VISIBLE);
            if (c == null) {
                // Không có hợp đồng ACTIVE (chưa thuê hoặc đã trả phòng)
                binding.stateHome.showEmpty(R.string.user_no_contract_title,
                        R.string.user_no_contract_hint, R.drawable.ic_contract);
                return;
            }
            binding.stateHome.showContent();
            renderRoom();
            renderPhoto();
            renderContract();
            renderInvoice();
        });

        userViewModel.getActiveRoom().observe(getViewLifecycleOwner(), r -> {
            room = r;
            renderRoom();
            renderPhoto();
        });

        userViewModel.getActiveRoomPhoto().observe(getViewLifecycleOwner(), p -> {
            photo = p;
            renderPhoto();
        });

        userViewModel.getMyInvoices().observe(getViewLifecycleOwner(), list -> {
            invoices = list;
            renderInvoice();
        });

        userViewModel.getMyInvoicesState().observe(getViewLifecycleOwner(), st -> {
            invoiceState = st;
            renderInvoice();
        });

        // Thẻ Báo sự cố (Phần 6C): số sự cố đang mở; chạm để mở danh sách sự cố
        userViewModel.getOpenIssueCount().observe(getViewLifecycleOwner(), n -> {
            openIssues = n;
            renderIssueCard();
        });
        userViewModel.getMyIssuesState().observe(getViewLifecycleOwner(), st -> {
            issueState = st;
            renderIssueCard();
        });
        binding.homeIssuePart.cardHomeIssues.setContentDescription(getString(R.string.home_issue_open_cd));
        binding.homeIssuePart.cardHomeIssues.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(R.id.navigation_user_issues));

        // Chạm khung ảnh khi lỗi: thử tải lại
        binding.homeRoomPart.llPhotoPlaceholder.setOnClickListener(v -> {
            if (photo != null && photo.status == UserViewModel.PhotoState.Status.ERROR && contract != null) {
                userViewModel.retryRoomPhoto(contract.getRoomId());
            }
        });
        // Chạm thẻ hóa đơn khi lỗi: thử tải lại
        binding.homeInvoicePart.getRoot().setOnClickListener(v -> {
            if (invoices == null && invoiceState != null && invoiceState.status == LoadState.Status.ERROR) {
                userViewModel.retryMyInvoices();
            }
        });
        binding.homeInvoicePart.btnHomeInvoices.setOnClickListener(v -> openTab(R.id.navigation_user_invoices));
        binding.homeContractPart.cardHomeContract.setContentDescription(getString(R.string.home_contract_open_cd));
        binding.homeContractPart.cardHomeContract.setOnClickListener(v -> openTab(R.id.navigation_user_contract));
    }

    private void renderIssueCard() {
        if (binding == null) return;
        String text;
        if (openIssues != null) {
            text = openIssues == 0 ? getString(R.string.home_issue_none)
                    : getString(R.string.home_issue_open_count, openIssues);
        } else if (issueState != null && issueState.status == LoadState.Status.ERROR) {
            text = getString(issueState.errorKind == LoadState.ErrorKind.PERMISSION
                    ? R.string.home_issue_error_permission : R.string.home_issue_error);
        } else {
            text = getString(R.string.home_issue_loading);
        }
        binding.homeIssuePart.tvHomeIssueSummary.setText(text);
    }

    // Chuyển tab bằng BottomNavigationView (không dùng navigate() trực tiếp sang tab)
    private void openTab(int itemId) {
        BottomNavigationView nav = requireActivity().findViewById(R.id.bottom_navigation_user);
        if (nav != null) nav.setSelectedItemId(itemId);
    }

    // Tên phòng và GIÁ HỢP ĐỒNG (chỉ lùi về giá phòng khi giá hợp đồng <= 0)
    private void renderRoom() {
        if (binding == null || contract == null) return;
        String number = room != null && room.getRoomNumber() != null ? room.getRoomNumber() : contract.getRoomNumber();
        binding.homeRoomPart.tvRoomName.setText(number == null || number.isEmpty()
                ? getString(R.string.user_no_contract_room) : getString(R.string.user_room_name, number));
        double price = RentPrice.effective(contract.getRentalPrice(), room == null ? 0 : room.getPrice());
        binding.homeRoomPart.tvRoomPrice.setText(price > 0
                ? getString(R.string.user_room_price, formatter.format(price))
                : getString(R.string.user_room_price_none));
    }

    // Ảnh phòng: đang tải / có ảnh / chưa có ảnh / lỗi (chạm để thử lại). Khung mặc định luôn có sẵn.
    private void renderPhoto() {
        if (binding == null) return;
        UserViewModel.PhotoState.Status st = photo == null ? UserViewModel.PhotoState.Status.NONE : photo.status;
        boolean loadedImage = st == UserViewModel.PhotoState.Status.LOADED && photo.bitmap != null;
        binding.homeRoomPart.imgRoomPhoto.setVisibility(loadedImage ? View.VISIBLE : View.GONE);
        binding.homeRoomPart.llPhotoPlaceholder.setVisibility(loadedImage ? View.GONE : View.VISIBLE);
        if (loadedImage) {
            String number = room != null && room.getRoomNumber() != null ? room.getRoomNumber() : "";
            binding.homeRoomPart.imgRoomPhoto.setImageBitmap(photo.bitmap);
            binding.homeRoomPart.imgRoomPhoto.setContentDescription(getString(R.string.rd_photo_cd, number));
            return;
        }
        boolean loading = st == UserViewModel.PhotoState.Status.LOADING;
        binding.homeRoomPart.progressPhoto.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.homeRoomPart.imgPhotoPlaceholder.setVisibility(loading ? View.GONE : View.VISIBLE);
        binding.homeRoomPart.llPhotoPlaceholder.setClickable(st == UserViewModel.PhotoState.Status.ERROR);
        binding.homeRoomPart.tvPhotoMsg.setText(loading ? R.string.rd_photo_loading
                : st == UserViewModel.PhotoState.Status.ERROR ? R.string.rd_photo_error : R.string.rd_photo_none);
    }

    // Số ngày còn lại của hợp đồng; cảnh báo khi còn <= 30 ngày hoặc đã quá hạn
    private void renderContract() {
        if (binding == null || contract == null) return;
        Integer days = ContractDates.daysLeft(contract.getEndDate());
        boolean warning;
        if (days == null) {
            binding.homeContractPart.tvContractDays.setText(R.string.uc_none);
            warning = false;
        } else if (days < 0) {
            binding.homeContractPart.tvContractDays.setText(getString(R.string.uc_days_overdue, -days));
            warning = true;
        } else if (days == 0) {
            binding.homeContractPart.tvContractDays.setText(R.string.uc_days_today);
            warning = true;
        } else {
            binding.homeContractPart.tvContractDays.setText(getString(R.string.home_contract_days, days));
            warning = days <= ContractDates.EXPIRING_DAYS;
        }
        binding.homeContractPart.tvContractEnd.setText(getString(R.string.home_contract_end,
                ContractHistoryBinder.formatDate(contract.getEndDate())));
        binding.homeContractPart.cardHomeContract.setCardBackgroundColor(ContextCompat.getColor(requireContext(),
                warning ? R.color.status_warning_bg : R.color.stat_blue_bg));
        binding.homeContractPart.tvContractDays.setTextColor(ContextCompat.getColor(requireContext(),
                warning ? R.color.status_warning : R.color.primary_slate_blue));
    }

    // Hóa đơn mới nhất của hợp đồng đang thuê: tháng, tổng tiền, trạng thái 4 mức (kèm số còn nợ)
    private void renderInvoice() {
        if (binding == null || contract == null) return;
        int secondary = ContextCompat.getColor(requireContext(), R.color.text_secondary);
        Invoice latest = null;
        if (invoices != null) {
            for (Invoice i : invoices) {
                if (contract.getId() != null && contract.getId().equals(i.getContractId())) {
                    latest = i;   // danh sách đã sắp mới nhất trước
                    break;
                }
            }
        }
        binding.homeInvoicePart.btnHomeInvoices.setVisibility(View.GONE);
        if (latest == null) {
            binding.homeInvoicePart.tvInvoiceMonth.setText(R.string.user_inv_month_none);
            binding.homeInvoicePart.tvInvoiceTotal.setText(R.string.user_inv_total_none);
            int msg;
            if (invoices != null) {
                msg = R.string.home_inv_none;
            } else if (invoiceState != null && invoiceState.status == LoadState.Status.ERROR) {
                msg = invoiceState.errorKind == LoadState.ErrorKind.PERMISSION
                        ? R.string.home_inv_error_permission : R.string.home_inv_error;
            } else {
                msg = R.string.home_inv_loading;
            }
            binding.homeInvoicePart.tvInvoiceStatus.setText(msg);
            binding.homeInvoicePart.tvInvoiceStatus.setTextColor(secondary);
            return;
        }

        InvoiceCalculator.Status status = InvoiceCalculator.status(latest,
                landlordInfo.get(LandlordInfo.PAY_DAY), InvoiceCalculator.today());
        long collected = InvoiceCalculator.collected(latest);
        long remaining = InvoiceCalculator.remaining(latest);
        binding.homeInvoicePart.tvInvoiceMonth.setText(getString(R.string.user_inv_month, latest.getMonth(), latest.getYear()));
        binding.homeInvoicePart.tvInvoiceTotal.setText(getString(R.string.user_inv_total, formatter.format(latest.getTotalAmount())));
        String label = getString(InvoiceStatusUi.labelRes(status));
        binding.homeInvoicePart.tvInvoiceStatus.setText(collected > 0 && remaining > 0
                ? getString(R.string.user_inv_status_remaining, label, InvoiceStatusUi.money(remaining))
                : getString(R.string.user_inv_status, label));
        binding.homeInvoicePart.tvInvoiceStatus.setTextColor(ContextCompat.getColor(requireContext(),
                status == InvoiceCalculator.Status.UNPAID ? R.color.status_red : InvoiceStatusUi.colorRes(status)));
        binding.homeInvoicePart.btnHomeInvoices.setVisibility(View.VISIBLE);
        binding.homeInvoicePart.btnHomeInvoices.setText(InvoiceCalculator.canReportTransfer(latest)
                ? R.string.home_btn_invoices_report : R.string.home_btn_invoices);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
