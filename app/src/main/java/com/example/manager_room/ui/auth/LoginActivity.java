package com.example.manager_room.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.manager_room.databinding.ActivityLoginBinding;
import com.example.manager_room.databinding.ItemFormFieldBinding;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.auth.FirebaseAuth;

public class LoginActivity extends AppCompatActivity {
    private ActivityLoginBinding binding;
    private AuthViewModel authViewModel;
    private SessionManager sessionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SessionManager(this);

        // Chỉ tự động đăng nhập khi đã tick "Ghi nhớ" và Firebase vẫn còn phiên
        boolean hasFirebaseUser = FirebaseAuth.getInstance().getCurrentUser() != null;
        if (sessionManager.isLoggedIn() && hasFirebaseUser && sessionManager.isRemember()) {
            navigateToMain(sessionManager.getRole());
            return;
        }
        if (sessionManager.isLoggedIn() || hasFirebaseUser) {
            sessionManager.clearSession();
        }

        authViewModel = new ViewModelProvider(this).get(AuthViewModel.class);
        observeViewModel();

        binding.btnLogin.setOnClickListener(v -> {
            String email = binding.etUsername.getText().toString().trim();
            String password = binding.etPassword.getText().toString().trim();
            binding.btnLogin.setEnabled(false);
            authViewModel.login(email, password);
        });

        binding.tvRegisterLink.setOnClickListener(v ->
                startActivity(new Intent(LoginActivity.this, RegisterActivity.class)));
        binding.tvForgotPassword.setOnClickListener(v -> showForgotPasswordDialog());
    }

    private void observeViewModel() {
        authViewModel.getAuthSuccessState().observe(this, user -> {
            sessionManager.saveSession(user.getUid(), user.getRole());
            sessionManager.setRemember(binding.cbRemember.isChecked());
            Toast.makeText(this, "Đăng nhập thành công!", Toast.LENGTH_SHORT).show();
            navigateToMain(user.getRole());
        });

        authViewModel.getErrorMessageState().observe(this, error -> {
            binding.btnLogin.setEnabled(true);
            Toast.makeText(this, error, Toast.LENGTH_SHORT).show();
        });

        authViewModel.getInfoMessageState().observe(this, info ->
                Toast.makeText(this, info, Toast.LENGTH_LONG).show());
    }

    private void showForgotPasswordDialog() {
        ItemFormFieldBinding field = ItemFormFieldBinding.inflate(getLayoutInflater());
        field.tvFieldLabel.setText("Email đã đăng ký");
        field.etFieldValue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        field.etFieldValue.setText(binding.etUsername.getText());

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setPadding(pad, 0, pad, pad);
        container.addView(field.getRoot(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        DialogUtils.showForm(new MaterialAlertDialogBuilder(this)
                .setTitle("Quên mật khẩu")
                .setMessage("Chúng tôi sẽ gửi email hướng dẫn đặt lại mật khẩu cho bạn.")
                .setView(container)
                .setPositiveButton("Gửi", (d, w) ->
                        authViewModel.resetPassword(field.etFieldValue.getText().toString().trim()))
                .setNegativeButton("Hủy", null));
    }

    private void navigateToMain(String role) {
        Intent intent;
        if ("ADMIN".equals(role)) {
            intent = new Intent(this, com.example.manager_room.ui.admin.AdminMainActivity.class);
        } else {
            intent = new Intent(this, com.example.manager_room.ui.user.UserMainActivity.class);
        }
        startActivity(intent);
        finish();
    }
}