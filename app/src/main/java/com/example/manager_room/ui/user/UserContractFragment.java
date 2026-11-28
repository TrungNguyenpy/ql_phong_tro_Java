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
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentUserContractBinding;
import com.example.manager_room.ui.admin.ContractHistoryBinder;
import com.example.manager_room.ui.contract.ContractActivity;
import com.example.manager_room.util.ContractDates;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class UserContractFragment extends Fragment {
    private FragmentUserContractBinding binding;
    private UserViewModel userViewModel;
    private boolean loaded = false;
    private final NumberFormat formatter = NumberFormat.getCurrencyInstance(new Locale("vi", "VN"));

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentUserContractBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        userViewModel = new ViewModelProvider(this).get(UserViewModel.class);
        loaded = false;

        binding.stateUserContract.setContentView(binding.scrollUserContract);

        // LOADED luôn gọi showContent() ở observer dữ liệu; cờ `loaded` chỉ chặn LOADING/ERROR muộn
        userViewModel.getMyContractsState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || loaded || st == null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateUserContract.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                binding.stateUserContract.showError(st, userViewModel::retryMyContracts);
            }
        });

        userViewModel.getMyContracts().observe(getViewLifecycleOwner(), contracts -> {
            if (binding == null || contracts == null) return;
            loaded = true;
            binding.stateUserContract.showContent();
            render(contracts);
        });
    }

    private void render(List<Contract> contracts) {
        Contract active = null;
        List<Contract> ended = new ArrayList<>();
        for (Contract c : contracts) { // danh sách đã sắp mới nhất trước
            if ("ACTIVE".equals(c.getStatus())) {
                if (active == null) active = c;
            } else {
                ended.add(c);
            }
        }
        bindActive(active);
        bindHistory(ended);
    }

    private void bindActive(Contract contract) {
        if (contract == null) {
            // Không có hợp đồng ACTIVE (chưa thuê hoặc đã trả phòng)
            binding.tvStartDate.setText(getString(R.string.uc_start, getString(R.string.uc_none)));
            binding.tvEndDate.setText(getString(R.string.uc_end, getString(R.string.uc_none)));
            binding.tvPrice.setText(getString(R.string.uc_price, getString(R.string.uc_none)));
            binding.tvDeposit.setText(getString(R.string.uc_deposit, getString(R.string.uc_none)));
            binding.tvDaysRemaining.setText(R.string.user_no_contract_hint);
            styleDays(false);
            binding.tvTerms.setText(R.string.uc_none);
            binding.btnViewFullContract.setVisibility(View.GONE);
            return;
        }

        binding.tvStartDate.setText(getString(R.string.uc_start, ContractHistoryBinder.formatDate(contract.getStartDate())));
        binding.tvEndDate.setText(getString(R.string.uc_end, ContractHistoryBinder.formatDate(contract.getEndDate())));
        binding.tvPrice.setText(getString(R.string.uc_price, formatter.format(contract.getRentalPrice())));
        binding.tvDeposit.setText(getString(R.string.uc_deposit, formatter.format(contract.getDeposit())));
        String terms = contract.getTerms() == null ? "" : contract.getTerms();
        binding.tvTerms.setText(terms.isEmpty() ? getString(R.string.uc_none) : getString(R.string.uc_terms, terms));

        // Số ngày còn lại; cảnh báo khi còn <= 30 ngày hoặc đã quá hạn
        Integer days = ContractDates.daysLeft(contract.getEndDate());
        if (days == null) {
            binding.tvDaysRemaining.setText(getString(R.string.uc_days_left, 0));
            styleDays(false);
        } else if (days < 0) {
            binding.tvDaysRemaining.setText(getString(R.string.uc_days_overdue, -days));
            styleDays(true);
        } else if (days == 0) {
            binding.tvDaysRemaining.setText(R.string.uc_days_today);
            styleDays(true);
        } else {
            binding.tvDaysRemaining.setText(getString(R.string.uc_days_left, days));
            styleDays(days <= ContractDates.EXPIRING_DAYS);
        }

        binding.btnViewFullContract.setVisibility(View.VISIBLE);
        binding.btnViewFullContract.setOnClickListener(v ->
                startActivity(ContractActivity.intentFor(requireContext(), contract.getId())));
    }

    private void styleDays(boolean warning) {
        int bg = warning ? R.color.status_warning_bg : R.color.stat_blue_bg;
        int fg = warning ? R.color.status_warning : R.color.primary_slate_blue;
        binding.cardDaysRemaining.setCardBackgroundColor(ContextCompat.getColor(requireContext(), bg));
        binding.tvDaysRemaining.setTextColor(ContextCompat.getColor(requireContext(), fg));
    }

    private void bindHistory(List<Contract> ended) {
        binding.tvContractHistoryEmpty.setVisibility(ended.isEmpty() ? View.VISIBLE : View.GONE);
        binding.llContractHistory.setVisibility(ended.isEmpty() ? View.GONE : View.VISIBLE);
        if (ended.isEmpty()) {
            binding.llContractHistory.removeAllViews();
            return;
        }
        ContractHistoryBinder.render(binding.llContractHistory, ended, true, c ->
                startActivity(ContractActivity.intentFor(requireContext(), c.getId())));
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
