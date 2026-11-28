package com.example.manager_room.ui.admin;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.databinding.FragmentAdminTenantListBinding;
import com.google.android.material.tabs.TabLayout;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Danh sách người thuê (mọi tài khoản role USER) kèm phòng đang thuê
public class AdminTenantListFragment extends Fragment {
    private FragmentAdminTenantListBinding binding;
    private AdminViewModel adminViewModel;
    private TenantAdapter adapter;

    private List<UserProfile> tenants = new ArrayList<>();
    private final Map<String, Contract> activeByTenant = new HashMap<>();
    private boolean tenantsLoaded;
    private boolean contractsLoaded;
    private String query = "";
    private int tabIndex = 0;   // 0 Tất cả, 1 Đang thuê, 2 Chưa thuê

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentAdminTenantListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        adminViewModel = new ViewModelProvider(requireActivity()).get(AdminViewModel.class);

        adapter = new TenantAdapter(user -> {
            Bundle args = new Bundle();
            args.putString("tenantId", user.getUid());
            NavHostFragment.findNavController(this).navigate(R.id.navigation_admin_tenant_detail, args);
        });
        binding.rvTenants.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvTenants.setAdapter(adapter);
        binding.stateTenants.setContentView(binding.rvTenants);
        binding.stateTenants.showLoading();

        adminViewModel.getTenantsState().observe(getViewLifecycleOwner(), st -> {
            if (binding == null || tenantsLoaded || st == null) return;
            if (st.status == LoadState.Status.LOADING) {
                binding.stateTenants.showLoading();
            } else if (st.status == LoadState.Status.ERROR) {
                binding.stateTenants.showError(st, adminViewModel::retryTenants);
            }
        });

        adminViewModel.getAllTenants().observe(getViewLifecycleOwner(), list -> {
            if (list == null) return;
            tenantsLoaded = true;
            tenants = list;
            applyFilter();
        });

        adminViewModel.getActiveContracts().observe(getViewLifecycleOwner(), list -> {
            if (list == null) return;
            activeByTenant.clear();
            for (Contract c : list) {
                if (c.getTenantId() != null) activeByTenant.put(c.getTenantId(), c);
            }
            contractsLoaded = true;
            applyFilter();
        });

        binding.tabTenants.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                tabIndex = tab.getPosition();
                applyFilter();
            }

            @Override public void onTabUnselected(TabLayout.Tab tab) { }
            @Override public void onTabReselected(TabLayout.Tab tab) { }
        });

        binding.etTenantSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }

            @Override
            public void afterTextChanged(Editable s) {
                query = s.toString().trim().toLowerCase(Locale.ROOT);
                applyFilter();
            }
        });
    }

    private void applyFilter() {
        // Chờ cả hai nguồn dữ liệu, tránh hiện "Chưa thuê" sai khi hợp đồng chưa tải xong
        if (binding == null || !tenantsLoaded || !contractsLoaded) return;

        List<TenantAdapter.Row> rows = new ArrayList<>();
        for (UserProfile u : tenants) {
            Contract active = activeByTenant.get(u.getUid());
            boolean okTab = tabIndex == 0 || (tabIndex == 1 && active != null) || (tabIndex == 2 && active == null);
            if (!okTab) continue;
            if (!query.isEmpty()) {
                String room = active == null || active.getRoomNumber() == null ? "" : active.getRoomNumber();
                String hay = (u.getFullName() + " " + u.getPhone() + " " + u.getEmail() + " " + room)
                        .toLowerCase(Locale.ROOT);
                if (!hay.contains(query)) continue;
            }
            rows.add(new TenantAdapter.Row(u, active));
        }
        adapter.submitList(rows);

        if (!rows.isEmpty()) {
            binding.stateTenants.showContent();
        } else if (tenants.isEmpty()) {
            binding.stateTenants.showEmpty(R.string.tn_empty_title, R.string.tn_empty_msg, R.drawable.ic_people);
        } else {
            binding.stateTenants.showEmpty(R.string.tn_search_empty_title, R.string.tn_search_empty_msg, R.drawable.ic_search);
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
