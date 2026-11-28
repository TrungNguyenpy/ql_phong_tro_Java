package com.example.manager_room.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.util.Patterns;
import android.view.View;
import android.widget.LinearLayout;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.ViewModelProvider;

import com.example.manager_room.R;
import com.example.manager_room.databinding.ActivityLoginBinding;
import com.example.manager_room.databinding.ItemFormFieldBinding;
import com.example.manager_room.ui.admin.AdminMainActivity;
import com.example.manager_room.ui.user.UserMainActivity;
import com.example.manager_room.util.DialogUtils;
import com.example.manager_room.util.FormUtils;
import com.example.manager_room.util.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

public class LoginActivity extends AppCompatActivity {
    private ActivityLoginBinding binding;
    private AuthViewModel authViewModel;
    private SessionManager sessionManager;

    // Đăng ký xong thì điền sẵn email và hiện thông báo thành công
    private final ActivityResultLauncher<Intent> registerLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    binding.etUsername.setText(result.getData().getStringExtra(RegisterActivity.EXTRA_EMAIL));
                    binding.etPassword.setText("");
                    FormUtils.showBanner(binding.tvAuthBanner, getString(R.string.register_success), false);
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sessionManager = new SessionManager(this);
        authViewModel = new ViewModelProvider(this).get(AuthViewModel.class);
        observeViewModel();
        FormUtils.clearErrorOnType(binding.tilEmail, binding.tilPassword);

        binding.btnLogin.setOnClickListener(v -> attemptLogin());
        binding.tvRegisterLink.setOnClickListener(v ->
                registerLauncher.launch(new Intent(this, RegisterActivity.class)));
        binding.tvForgotPassword.setOnClickListener(v -> showForgotPasswordDialog());
    }

    private void attemptLogin() {
        String email = FormUtils.text(binding.tilEmail);
        String password = FormUtils.text(binding.tilPassword);
        boolean ok = true;
        if (email.isEmpty()) {
            binding.tilEmail.setError(getString(R.string.err_email_required));
            ok = false;
        } else if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            binding.tilEmail.setError(getString(R.string.err_email_invalid));
            ok = false;
        }
        if (password.isEmpty()) {
            binding.tilPassword.setError(getString(R.string.err_password_required));
            ok = false;
        }
        if (!ok) return;

        binding.tvAuthBanner.setVisibility(View.GONE);
        setLoading(true);
        authViewModel.login(email, password);
    }

    private void setLoading(boolean loading) {
        binding.progressAuth.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnLogin.setEnabled(!loading);
        binding.tilEmail.setEnabled(!loading);
        binding.tilPassword.setEnabled(!loading);
    }

    private void observeViewModel() {
        authViewModel.getAuthSuccessState().observe(this, user -> {
            sessionManager.saveSession(user.getUid(), user.getRole());
            sessionManager.setRemember(binding.cbRemember.isChecked());
            navigateToMain(user.getRole());
        });
        authViewModel.getErrorMessageState().observe(this, error -> {
            setLoading(false);
            FormUtils.showBanner(binding.tvAuthBanner, error, true);
        });
        authViewModel.getInfoMessageState().observe(this, info ->
                FormUtils.showBanner(binding.tvAuthBanner, info, false));
    }

    private void showForgotPasswordDialog() {
        ItemFormFieldBinding field = ItemFormFieldBinding.inflate(getLayoutInflater());
        field.tvFieldLabel.setText(R.string.forgot_email_label);
        field.etFieldValue.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        field.etFieldValue.setText(binding.etUsername.getText());

        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout container = new LinearLayout(this);
        container.setPadding(pad, 0, pad, pad);
        container.addView(field.getRoot(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        DialogUtils.showForm(new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.forgot_title)
                .setMessage(R.string.forgot_message)
                .setView(container)
                .setPositiveButton(R.string.action_send, (d, w) ->
                        authViewModel.resetPassword(field.etFieldValue.getText().toString().trim()))
                .setNegativeButton(R.string.action_cancel, null));
    }

    private void navigateToMain(String role) {
        Class<?> target = "ADMIN".equals(role) ? AdminMainActivity.class : UserMainActivity.class;
        startActivity(new Intent(this, target));
        finish();
    }
}
