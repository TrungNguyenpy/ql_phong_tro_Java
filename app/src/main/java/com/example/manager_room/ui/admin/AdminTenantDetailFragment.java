package com.example.manager_room.ui.admin;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentAdminTenantDetailBinding;
import com.example.manager_room.ui.contract.ContractActivity;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

// Chi tiết người thuê: hồ sơ, hợp đồng hiện tại, lịch sử thuê (mọi hợp đồng theo tenantId)
public class AdminTenantDetailFragment extends Fragment {
    private FragmentAdminTenantDetailBinding binding;
    private AdminViewModel adminViewModel;
    private String tenantId = "";
    private UserProfile tenant;
    private boolean historyRetry;
    private String currentRoomId;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (getArguments() != null) tenantId = getArguments().getString("tenantId", "");
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminTenantDetailBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adminViewModel = new ViewModelProvider(requireActivity()).get(AdminViewModel.class);

        binding.stateTenantDetail.setContentView(binding.scrollTenantDetail);
        binding.stateTenantDetail.showLoading();

        adminViewModel.getTenantsState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || st == null || tenant != null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateTenantDetail.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                binding.stateTenantDetail.showError(st, adminViewModel::retryTenants);
            }
        });

        adminViewModel.getAllTenants().observe(getViewLifecycleOwner(), list -> {
            if (list == null || binding == null) return;
            UserProfile found = null;
            for (UserProfile u : list) {
                if (tenantId.equals(u.getUid())) {
                    found = u;
                    break;
                }
            }
            if (found == null) {
                tenant = null;
                binding.stateTenantDetail.showEmpty(R.string.td_gone_title, R.string.td_gone_msg, R.drawable.ic_people);
                return;
            }
            tenant = found;
            binding.stateTenantDetail.showContent();
            bindProfile(found);
        });

        binding.rowTenantPhone.setOnClickListener(v -> {
            if (tenant == null || tenant.getPhone().isEmpty()) return;
            try {
                startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + tenant.getPhone())));
            } catch (ActivityNotFoundException ignored) {
                // thiết bị không có ứng dụng gọi điện
            }
        });
        binding.btnOpenRoom.setOnClickListener(v -> {
            if (currentRoomId == null) return;
            Bundle args = new Bundle();
            args.putString("roomId", currentRoomId);
            NavHostFragment.findNavController(this).navigate(R.id.navigation_admin_room_detail, args);
        });
        binding.tvTenantHistoryMsg.setOnClickListener(v -> {
            if (historyRetry) loadHistory();
        });

        loadHistory();
    }

    private boolean alive() {
        return isAdded() && binding != null;
    }

    private void bindProfile(UserProfile u) {
        String name = u.getFullName().isEmpty() ? getString(R.string.tn_no_name) : u.getFullName();
        binding.tvDetailAvatar.setText(name.substring(0, 1).toUpperCase());
        binding.tvDetailName.setText(name);
        binding.tvDetailEmail.setText(u.getEmail());
        binding.tvDetailPhone.setText(orNotUpdated(u.getPhone()));
        binding.tvDetailIdentity.setText(orNotUpdated(u.getIdentityCard()));
        binding.tvDetailAddress.setText(orNotUpdated(u.getAddress()));
        binding.rowTenantPhone.setEnabled(!u.getPhone().isEmpty());
    }

    private String orNotUpdated(String v) {
        return v == null || v.isEmpty() ? getString(R.string.td_not_updated) : v;
    }

    private void loadHistory() {
        if (!alive()) return;
        historyRetry = false;
        binding.llTenantHistory.removeAllViews();
        binding.tvTenantHistoryMsg.setVisibility(View.VISIBLE);
        binding.tvTenantHistoryMsg.setText(R.string.td_history_loading);
        adminViewModel.loadContractsByTenant(tenantId, new AdminViewModel.ContractsCallback() {
            @Override
            public void onLoaded(List<Contract> contracts) {
                if (!alive()) return;
                renderHistory(contracts);
            }

            @Override
            public void onError(String error) {
                if (!alive()) return;
                historyRetry = true;
                binding.tvCurNone.setText(R.string.td_history_error);
                binding.tvTenantHistoryMsg.setText(R.string.td_history_error);
            }
        });
    }

    private void renderHistory(List<Contract> contracts) {
        Contract active = null;
        for (Contract c : contracts) {
            if ("ACTIVE".equals(c.getStatus())) {
                active = c;
                break;
            }
        }
        bindCurrent(active);

        if (contracts.isEmpty()) {
            binding.tvTenantHistoryMsg.setVisibility(View.VISIBLE);
            binding.tvTenantHistoryMsg.setText(R.string.td_history_empty);
            binding.llTenantHistory.removeAllViews();
            return;
        }
        binding.tvTenantHistoryMsg.setVisibility(View.GONE);
        ContractHistoryBinder.render(binding.llTenantHistory, contracts, true, c -> {
            if (alive()) startActivity(ContractActivity.intentFor(requireContext(), c.getId()));
        });
    }

    private void bindCurrent(Contract c) {
        if (c == null) {
            currentRoomId = null;
            binding.llCurrent.setVisibility(View.GONE);
            binding.tvCurNone.setVisibility(View.VISIBLE);
            binding.tvCurNone.setText(R.string.td_current_none);
            return;
        }
        currentRoomId = c.getRoomId();
        binding.tvCurNone.setVisibility(View.GONE);
        binding.llCurrent.setVisibility(View.VISIBLE);
        binding.tvCurRoom.setText(getString(R.string.td_current_room, c.getRoomNumber()));
        binding.tvCurPeriod.setText(getString(R.string.rd_history_period,
                ContractHistoryBinder.formatDate(c.getStartDate()), ContractHistoryBinder.formatDate(c.getEndDate())));
        binding.tvCurMoney.setText(getString(R.string.td_current_money,
                ContractHistoryBinder.money(c.getRentalPrice()), ContractHistoryBinder.money(c.getDeposit())));
        String remain = remainingText(c.getEndDate());
        if (c.getRenewCount() > 0) {
            remain = getString(R.string.rn_contract_sub_renewed, remain, c.getRenewCount());
        }
        binding.tvCurRemain.setText(remain);
        binding.btnOpenRoom.setEnabled(currentRoomId != null);
    }

    private String remainingText(String endIso) {
        if (endIso == null) return "";
        try {
            Date end = new SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(endIso);
            if (end == null) return "";
            long days = (end.getTime() - System.currentTimeMillis()) / TimeUnit.DAYS.toMillis(1);
            if (days < 0) return getString(R.string.rd_contract_expired);
            if (days >= 30) return getString(R.string.rd_contract_months_left, (int) (days / 30));
            return getString(R.string.rd_contract_days_left, (int) days);
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
