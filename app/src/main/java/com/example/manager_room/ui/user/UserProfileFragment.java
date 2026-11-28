package com.example.manager_room.ui.user;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.example.manager_room.databinding.FragmentUserProfileBinding;
import com.example.manager_room.ui.auth.LoginActivity;
import com.example.manager_room.util.SessionManager;

public class UserProfileFragment extends Fragment {
    private FragmentUserProfileBinding binding;
    private UserViewModel userViewModel;
    private SessionManager sessionManager;
    private boolean filled = false; // chỉ điền dữ liệu một lần để không ghi đè khi đang gõ

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentUserProfileBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        sessionManager = new SessionManager(requireContext());
        userViewModel = new ViewModelProvider(this).get(UserViewModel.class);

        userViewModel.getCurrentUser().observe(getViewLifecycleOwner(), user -> {
            if (user != null && !filled) {
                filled = true;
                binding.etFullName.setText(user.getFullName());
                binding.etPhone.setText(user.getPhone());
                binding.etIdentityCard.setText(user.getIdentityCard());
                binding.etAddress.setText(user.getAddress());
            }
        });

        binding.btnUpdateProfile.setOnClickListener(v -> {
            String fullName = binding.etFullName.getText().toString().trim();
            String phone = binding.etPhone.getText().toString().trim();
            String idCard = binding.etIdentityCard.getText().toString().trim();
            String address = binding.etAddress.getText().toString().trim();
            String oldPass = binding.etOldPassword.getText().toString().trim();
            String newPass = binding.etNewPassword.getText().toString().trim();

            if (fullName.isEmpty() || phone.isEmpty()) {
                toast("Họ tên và số điện thoại không được để trống!");
                return;
            }
            if (!idCard.isEmpty() && !idCard.matches("\\d{9}|\\d{12}")) {
                toast("CCCD phải gồm 12 số (hoặc CMND 9 số)!");
                return;
            }

            binding.btnUpdateProfile.setEnabled(false);
            userViewModel.updateProfile(fullName, phone, idCard, address, oldPass, newPass,
                    new UserViewModel.UpdateCallback() {
                        @Override
                        public void onSuccess() {
                            if (binding == null) return;
                            binding.btnUpdateProfile.setEnabled(true);
                            binding.etOldPassword.setText("");
                            binding.etNewPassword.setText("");
                            toast("Cập nhật thành công!");
                        }

                        @Override
                        public void onError(String error) {
                            if (binding == null) return;
                            binding.btnUpdateProfile.setEnabled(true);
                            toast(error);
                        }
                    });
        });

        binding.btnLogout.setOnClickListener(v -> {
            sessionManager.clearSession();
            startActivity(new Intent(requireActivity(), LoginActivity.class));
            requireActivity().finish();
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