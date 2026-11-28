package com.example.manager_room.ui.auth;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.splashscreen.SplashScreen;

import com.example.manager_room.ui.admin.AdminMainActivity;
import com.example.manager_room.ui.user.UserMainActivity;
import com.example.manager_room.util.SessionManager;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;

public class SplashActivity extends AppCompatActivity {
    private boolean ready = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        SplashScreen splash = SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        splash.setKeepOnScreenCondition(() -> !ready);

        FirebaseAuth auth = FirebaseAuth.getInstance();
        auth.setLanguageCode("vi"); // thư xác thực / đặt lại mật khẩu bằng tiếng Việt

        SessionManager session = new SessionManager(this);
        FirebaseUser fu = auth.getCurrentUser();
        boolean canResume = session.isLoggedIn() && session.isRemember() && fu != null;
        if (!canResume) {
            if (session.isLoggedIn() || fu != null) session.clearSession();
            open(LoginActivity.class);
            return;
        }

        // Đọc lại vai trò từ Firestore (không tin giá trị lưu ở máy)
        FirebaseFirestore.getInstance().collection("users").document(fu.getUid()).get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) {
                        session.clearSession();
                        open(LoginActivity.class);
                        return;
                    }
                    String role = "ADMIN".equals(doc.getString("role")) ? "ADMIN" : "USER";
                    session.saveSession(fu.getUid(), role);
                    openMain(role);
                })
                .addOnFailureListener(e -> {
                    boolean offline = e instanceof FirebaseFirestoreException
                            && (((FirebaseFirestoreException) e).getCode() == FirebaseFirestoreException.Code.UNAVAILABLE
                            || ((FirebaseFirestoreException) e).getCode() == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED);
                    if (offline && !session.getRole().isEmpty()) {
                        openMain(session.getRole()); // mất mạng: dùng vai trò đã lưu, dữ liệu vẫn do Rules bảo vệ
                    } else {
                        session.clearSession();
                        open(LoginActivity.class);
                    }
                });
    }

    private void openMain(String role) {
        open("ADMIN".equals(role) ? AdminMainActivity.class : UserMainActivity.class);
    }

    private void open(Class<?> target) {
        startActivity(new Intent(this, target));
        finish();
        ready = true;
    }
}
