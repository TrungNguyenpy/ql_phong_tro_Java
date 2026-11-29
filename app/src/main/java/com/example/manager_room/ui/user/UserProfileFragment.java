package com.example.manager_room.ui.user;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.manager_room.R;
import com.example.manager_room.databinding.DialogChangePasswordBinding;
import com.example.manager_room.databinding.FragmentUserProfileBinding;
import com.example.manager_room.ui.auth.LoginActivity;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.EmailVerifyHelper;
import com.example.manager_room.util.FormUtils;
import com.example.manager_room.util.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

// Dùng chung cho người thuê (tab Cá nhân) và Admin (menu 3 chấm > Hồ sơ)
public class UserProfileFragment extends Fragment {
    private FragmentUserProfileBinding binding;
    private UserViewModel userViewModel;
    private SessionManager sessionManager;
    private boolean filled = false; // chỉ điền ô nhập một lần để không ghi đè khi đang gõ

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
        userViewModel = UserViewModel.of(this);

        binding.stateProfile.setContentView(binding.svProfile);
        FormUtils.clearErrorOnType(binding.tilFullName, binding.tilPhone, binding.tilIdentityCard);

        userViewModel.getCurrentUserState().observe(getViewLifecycleOwner(), st -> {
            if (st == null) return;
            // LOADED luôn phải hiện nội dung (dữ liệu có thể đã điền trước khi trạng thái này đến);
            // sau lần tải đầu, loading/lỗi tạm thời không được che form
            switch (st.status) {
                case LOADING:
                    if (!filled) binding.stateProfile.showLoading();
                    break;
                case ERROR:
                    if (!filled) binding.stateProfile.showError(st, userViewModel::retryCurrentUser);
                    break;
                default:
                    binding.stateProfile.showContent();
            }
        });

        userViewModel.getCurrentUser().observe(getViewLifecycleOwner(), user -> {
            if (user == null) return;
            String name = user.getFullName();
            binding.tvProfileName.setText(name);
            binding.tvProfileEmail.setText(user.getEmail());
            binding.tvProfileRole.setText("ADMIN".equals(user.getRole())
                    ? R.string.profile_role_admin : R.string.profile_role_user);
            String[] parts = name.trim().split("\\s+");
            String last = parts[parts.length - 1];
            binding.tvAvatar.setText(last.isEmpty() ? "?" : last.substring(0, 1).toUpperCase());
            if (!filled) {
                filled = true;
                binding.etFullName.setText(name);
                binding.etPhone.setText(user.getPhone());
                binding.etIdentityCard.setText(user.getIdentityCard());
                binding.etAddress.setText(user.getAddress());
            }
        });

        binding.btnUpdateProfile.setOnClickListener(v -> saveProfile());
        binding.btnChangePassword.setOnClickListener(v -> showChangePasswordDialog());
        binding.btnResendVerify.setOnClickListener(v -> {
            binding.btnResendVerify.setEnabled(false);
            EmailVerifyHelper.resend(requireContext(), () -> {
                if (binding != null) binding.btnResendVerify.setEnabled(true);
            });
        });
        binding.btnLogout.setOnClickListener(v -> {
            sessionManager.clearSession();
            Intent intent = new Intent(requireActivity(), LoginActivity.class);
            // Xóa cả ngăn xếp: không thể bấm Back để quay về màn hình của tài khoản vừa đăng xuất
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(intent);
            requireActivity().finish();
        });
    }

    private void saveProfile() {
        String fullName = FormUtils.text(binding.tilFullName);
        String phone = FormUtils.normalizePhone(FormUtils.text(binding.tilPhone));
        String idCard = FormUtils.text(binding.tilIdentityCard);
        String address = binding.etAddress.getText().toString().trim();

        boolean ok = true;
        if (fullName.isEmpty()) {
            binding.tilFullName.setError(getString(R.string.err_name_required));
            ok = false;
        }
        if (phone.isEmpty()) {
            binding.tilPhone.setError(getString(R.string.err_phone_required));
            ok = false;
        } else if (!FormUtils.isValidPhone(phone)) {
            binding.tilPhone.setError(getString(R.string.err_phone_invalid));
            ok = false;
        }
        if (!idCard.isEmpty() && !idCard.matches("\\d{9}|\\d{12}")) {
            binding.tilIdentityCard.setError(getString(R.string.err_identity_invalid));
            ok = false;
        }
        if (!ok) return;

        binding.btnUpdateProfile.setEnabled(false);
        userViewModel.updateProfile(fullName, phone, idCard, address, new UserViewModel.UpdateCallback() {
            @Override public void onSuccess() {
                if (binding == null) return;
                binding.btnUpdateProfile.setEnabled(true);
                toast(getString(R.string.profile_saved));
            }
            @Override public void onError(String error) {
                if (binding == null) return;
                binding.btnUpdateProfile.setEnabled(true);
                toast(error);
            }
        });
    }

    private void showChangePasswordDialog() {
        DialogChangePasswordBinding d = DialogChangePasswordBinding.inflate(getLayoutInflater());
        FormUtils.clearErrorOnType(d.tilOldPassword, d.tilNewPassword, d.tilConfirmPassword);

        AlertDialog dialog = DialogUtils.showForm(new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.pw_change_title)
                .setView(d.getRoot())
                .setPositiveButton(R.string.action_save, null)
                .setNegativeButton(R.string.action_cancel, null));

        // Gắn listener sau show() để hộp thoại không tự đóng khi còn lỗi
        Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(v -> {
            String oldPass = FormUtils.text(d.tilOldPassword);
            String newPass = FormUtils.text(d.tilNewPassword);
            String confirm = FormUtils.text(d.tilConfirmPassword);

            boolean valid = true;
            if (oldPass.isEmpty()) {
                d.tilOldPassword.setError(getString(R.string.pw_old_required));
                valid = false;
            }
            if (newPass.length() < 6) {
                d.tilNewPassword.setError(getString(R.string.err_password_short));
                valid = false;
            } else if (newPass.equals(oldPass)) {
                d.tilNewPassword.setError(getString(R.string.pw_same));
                valid = false;
            }
            if (!newPass.equals(confirm)) {
                d.tilConfirmPassword.setError(getString(R.string.err_password_mismatch));
                valid = false;
            }
            if (!valid) return;

            ok.setEnabled(false);
            userViewModel.changePassword(oldPass, newPass, new UserViewModel.PasswordCallback() {
                @Override public void onSuccess() {
                    dialog.dismiss();
                    toast(getString(R.string.pw_changed));
                }
                @Override public void onWrongOldPassword() {
                    ok.setEnabled(true);
                    d.tilOldPassword.setError(getString(R.string.pw_old_wrong));
                }
                @Override public void onError(String error) {
                    ok.setEnabled(true);
                    d.tilNewPassword.setError(error);
                }
            });
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        renderVerify(u);
        if (u != null && !u.isEmailVerified()) {
            u.reload().addOnCompleteListener(t -> renderVerify(FirebaseAuth.getInstance().getCurrentUser()));
        }
    }

    private void renderVerify(@Nullable FirebaseUser u) {
        if (binding == null || u == null) return;
        boolean verified = u.isEmailVerified();
        binding.tvVerifyStatus.setText(verified ? R.string.verify_status_ok : R.string.verify_status_no);
        binding.tvVerifyStatus.setTextColor(ContextCompat.getColor(requireContext(),
                verified ? R.color.status_green : R.color.status_warning));
        binding.btnResendVerify.setVisibility(verified ? View.GONE : View.VISIBLE);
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
