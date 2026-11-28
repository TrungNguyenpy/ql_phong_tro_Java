package com.example.manager_room.data.repository;

import android.app.Application;

import com.example.manager_room.data.model.UserProfile;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.HashMap;
import java.util.Map;

public class UserRepository {

    public interface AuthCallback {
        void onSuccess(UserProfile user);
        void onError(String message);
    }

    public interface ResultCallback {
        void onSuccess();
        void onError(String message);
    }

    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();

    public UserRepository(Application application) { }

    public void login(String email, String password, AuthCallback callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> loadProfile(result.getUser(), callback))
                .addOnFailureListener(e -> callback.onError(mapError(e)));
    }

    public void register(String email, String password, String fullName, String phone, AuthCallback callback) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser fu = result.getUser();
                    if (fu == null) {
                        callback.onError("Không tạo được tài khoản!");
                        return;
                    }
                    Map<String, Object> data = new HashMap<>();
                    data.put("email", email);
                    data.put("fullName", fullName);
                    data.put("phone", phone);
                    data.put("role", "USER");
                    data.put("identityCard", "");
                    data.put("address", "");
                    data.put("createdAt", FieldValue.serverTimestamp());

                    db.collection("users").document(fu.getUid()).set(data)
                            .addOnSuccessListener(v -> callback.onSuccess(
                                    new UserProfile(fu.getUid(), email, fullName, phone, "USER", "", "")))
                            .addOnFailureListener(e -> {
                                fu.delete(); // tránh tài khoản mồ côi khi ghi hồ sơ thất bại
                                callback.onError(mapError(e));
                            });
                })
                .addOnFailureListener(e -> {
                    if (e instanceof FirebaseAuthInvalidCredentialsException) {
                        callback.onError("Email không hợp lệ!");
                    } else {
                        callback.onError(mapError(e));
                    }
                });
    }

    public void sendPasswordReset(String email, ResultCallback callback) {
        auth.sendPasswordResetEmail(email)
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(mapError(e)));
    }

    private void loadProfile(FirebaseUser fu, AuthCallback callback) {
        if (fu == null) {
            callback.onError("Không đăng nhập được!");
            return;
        }
        db.collection("users").document(fu.getUid()).get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) {
                        auth.signOut();
                        callback.onError("Tài khoản chưa có hồ sơ. Hãy liên hệ chủ trọ!");
                        return;
                    }
                    callback.onSuccess(fromDoc(fu.getUid(), doc));
                })
                .addOnFailureListener(e -> {
                    auth.signOut();
                    callback.onError(mapError(e));
                });
    }

    private UserProfile fromDoc(String uid, DocumentSnapshot doc) {
        return new UserProfile(uid,
                str(doc.getString("email")), str(doc.getString("fullName")),
                str(doc.getString("phone")), str(doc.getString("role")).isEmpty() ? "USER" : doc.getString("role"),
                str(doc.getString("identityCard")), str(doc.getString("address")));
    }

    private String str(String s) {
        return s == null ? "" : s;
    }

    private String mapError(Exception e) {
        if (e instanceof FirebaseAuthWeakPasswordException) return "Mật khẩu quá yếu (tối thiểu 6 ký tự)!";
        if (e instanceof FirebaseAuthUserCollisionException) return "Email đã được đăng ký!";
        if (e instanceof FirebaseAuthInvalidUserException
                || e instanceof FirebaseAuthInvalidCredentialsException) return "Email hoặc mật khẩu không đúng!";
        if (e instanceof FirebaseNetworkException) return "Không có kết nối mạng!";
        return e.getMessage() != null ? e.getMessage() : "Đã xảy ra lỗi!";
    }
}