package com.example.manager_room.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.util.Patterns;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.manager_room.R;
import com.example.manager_room.databinding.ActivityRegisterBinding;
import com.example.manager_room.util.FormUtils;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.auth.FirebaseAuth;

public class RegisterActivity extends AppCompatActivity {
    public static final String EXTRA_EMAIL = "email";

    private ActivityRegisterBinding binding;
    private AuthViewModel authViewModel;
    private String registeredEmail = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRegisterBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        authViewModel = new ViewModelProvider(this).get(AuthViewModel.class);
        FormUtils.clearErrorOnType(binding.tilFullName, binding.tilEmail, binding.tilPhone,
                binding.tilPassword, binding.tilConfirm);

        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.btnRegister.setOnClickListener(v -> registerUser());

        authViewModel.getAuthSuccessState().observe(this, user -> {
            // Firebase tự đăng nhập sau khi tạo tài khoản: đăng xuất để người dùng đăng nhập lại
            FirebaseAuth.getInstance().signOut();
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_EMAIL, registeredEmail));
            finish();
        });

        authViewModel.getErrorMessageState().observe(this, error -> {
            setLoading(false);
            FormUtils.showBanner(binding.tvAuthBanner, error, true);
        });
    }

    private void registerUser() {
        String fullName = FormUtils.text(binding.tilFullName);
        String email = FormUtils.text(binding.tilEmail);
        String phone = FormUtils.normalizePhone(FormUtils.text(binding.tilPhone));
        String password = FormUtils.text(binding.tilPassword);
        String confirm = FormUtils.text(binding.tilConfirm);

        TextInputLayout firstError = null;
        if (fullName.isEmpty()) firstError = fail(binding.tilFullName, R.string.err_name_required, null);
        if (email.isEmpty()) firstError = fail(binding.tilEmail, R.string.err_email_required, firstError);
        else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches())
            firstError = fail(binding.tilEmail, R.string.err_email_invalid, firstError);
        if (phone.isEmpty()) firstError = fail(binding.tilPhone, R.string.err_phone_required, firstError);
        else if (!FormUtils.isValidPhone(phone))
            firstError = fail(binding.tilPhone, R.string.err_phone_invalid, firstError);
        if (password.length() < 6) firstError = fail(binding.tilPassword, R.string.err_password_short, firstError);
        if (!password.equals(confirm)) firstError = fail(binding.tilConfirm, R.string.err_password_mismatch, firstError);

        if (firstError != null) {
            if (firstError.getEditText() != null) firstError.getEditText().requestFocus();
            return;
        }

        binding.tvAuthBanner.setVisibility(View.GONE);
        registeredEmail = email;
        setLoading(true);
        authViewModel.register(email, password, fullName, phone);
    }

    // Đặt lỗi cho ô, trả về ô lỗi đầu tiên để focus
    private TextInputLayout fail(TextInputLayout til, int msgRes, TextInputLayout first) {
        til.setError(getString(msgRes));
        return first != null ? first : til;
    }

    private void setLoading(boolean loading) {
        binding.progressAuth.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnRegister.setEnabled(!loading);
    }
}
