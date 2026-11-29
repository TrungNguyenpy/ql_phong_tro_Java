package com.example.manager_room.ui.user;

import android.content.Intent;
import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.example.manager_room.R;
import com.example.manager_room.databinding.ActivityUserMainBinding;
import com.example.manager_room.ui.auth.LoginActivity;
import com.example.manager_room.util.EmailVerifyHelper;
import com.google.firebase.auth.FirebaseAuth;

public class UserMainActivity extends AppCompatActivity {
    private ActivityUserMainBinding binding;

    // UserViewModel dùng chung theo Activity: mất phiên đăng nhập (đăng xuất, tài khoản bị xóa, token hết
    // hạn) thì đóng ngay màn hình này để không còn dữ liệu của tài khoản cũ. Đăng nhập lại luôn mở một
    // UserMainActivity mới (và một UserViewModel mới).
    private final FirebaseAuth.AuthStateListener authListener = auth -> {
        if (auth.getCurrentUser() == null) goToLogin();
    };

    private void goToLogin() {
        if (isFinishing()) return;
        Intent intent = new Intent(this, LoginActivity.class);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        startActivity(intent);
        finish();
    }

    @Override
    protected void onStart() {
        super.onStart();
        FirebaseAuth.getInstance().addAuthStateListener(authListener);
    }

    @Override
    protected void onStop() {
        FirebaseAuth.getInstance().removeAuthStateListener(authListener);
        super.onStop();
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityUserMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        EmailVerifyHelper.attachBanner(this, binding.verifyBanner.getRoot());

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment_user);
        if (navHostFragment != null) {
            NavController navController = navHostFragment.getNavController();
            NavigationUI.setupWithNavController(binding.bottomNavigationUser, navController);
        }
    }
}