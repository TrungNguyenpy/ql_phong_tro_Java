package com.example.manager_room.util;

import android.content.Context;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.example.manager_room.R;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.FirebaseTooManyRequestsException;
import com.google.firebase.auth.FirebaseUser;

// Xác thực email kiểu "mềm": chỉ nhắc, không chặn đăng nhập
public final class EmailVerifyHelper {
    private static String dismissedUid = ""; // ẩn banner đến khi mở lại ứng dụng
    private EmailVerifyHelper() { }

    public static void resend(Context ctx, Runnable onDone) {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        if (u == null) return;
        Context app = ctx.getApplicationContext();
        u.sendEmailVerification().addOnCompleteListener(t -> {
            int msg;
            if (t.isSuccessful()) msg = R.string.verify_sent;
            else if (t.getException() instanceof FirebaseTooManyRequestsException) msg = R.string.verify_too_many;
            else if (t.getException() instanceof FirebaseNetworkException) msg = R.string.err_network;
            else msg = R.string.err_generic;
            Toast.makeText(app, msg, Toast.LENGTH_LONG).show();
            if (onDone != null) onDone.run();
        });
    }

    // Gắn banner vào Activity; tự kiểm tra lại mỗi khi quay lại màn hình (sau khi bấm link trong thư)
    public static void attachBanner(AppCompatActivity activity, View banner) {
        Runnable render = () -> {
            FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
            boolean show = u != null && !u.isEmailVerified() && !u.getUid().equals(dismissedUid);
            banner.setVisibility(show ? View.VISIBLE : View.GONE);
        };
        banner.findViewById(R.id.btnVerifyResend).setOnClickListener(v -> resend(activity, null));
        banner.findViewById(R.id.btnVerifyDismiss).setOnClickListener(v -> {
            FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
            if (u != null) dismissedUid = u.getUid();
            render.run();
        });
        activity.getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override
            public void onResume(@NonNull LifecycleOwner owner) {
                render.run();
                FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
                if (u != null && !u.isEmailVerified()) u.reload().addOnCompleteListener(t -> render.run());
            }
        });
    }
}
