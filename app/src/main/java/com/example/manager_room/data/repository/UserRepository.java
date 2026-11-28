package com.example.manager_room.data.repository;

import android.app.Application;
import android.content.Context;

import com.example.manager_room.R;
import com.example.manager_room.data.model.UserProfile;
import com.google.firebase.FirebaseNetworkException;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseAuthUserCollisionException;
import com.google.firebase.auth.FirebaseAuthWeakPasswordException;
import com.google.firebase.FirebaseTooManyRequestsException;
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

    private final Application app;

    public UserRepository(Application application) {
        this.app = application;
        auth.setLanguageCode("vi");
    }

    public void login(String email, String password, AuthCallback callback) {
        auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> loadProfile(result.getUser(), callback))
                .addOnFailureListener(e -> callback.onError(mapError(app, e)));
    }

    public void register(String email, String password, String fullName, String phone, AuthCallback callback) {
        auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener(result -> {
                    FirebaseUser fu = result.getUser();
                    if (fu == null) {
                        callback.onError(app.getString(R.string.err_create_account));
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
                            .addOnSuccessListener(v -> fu.sendEmailVerification().addOnCompleteListener(t ->
                                    callback.onSuccess(new UserProfile(fu.getUid(), email, fullName, phone, "USER", "", ""))))
                            .addOnFailureListener(e -> {
                                fu.delete(); // tránh tài khoản mồ côi khi ghi hồ sơ thất bại
                                callback.onError(mapError(app, e));
                            });
                })
                .addOnFailureListener(e -> {
                    if (e instanceof FirebaseAuthInvalidCredentialsException) {
                        callback.onError(app.getString(R.string.err_email_invalid));
                    } else {
                        callback.onError(mapError(app, e));
                    }
                });
    }

    public void sendPasswordReset(String email, ResultCallback callback) {
        auth.sendPasswordResetEmail(email)
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(mapError(app, e)));
    }

    private void loadProfile(FirebaseUser fu, AuthCallback callback) {
        if (fu == null) {
            callback.onError(app.getString(R.string.err_auth_failed));
            return;
        }
        db.collection("users").document(fu.getUid()).get()
                .addOnSuccessListener(doc -> {
                    if (!doc.exists()) {
                        auth.signOut();
                        callback.onError(app.getString(R.string.err_no_profile));
                        return;
                    }
                    callback.onSuccess(fromDoc(fu.getUid(), doc));
                })
                .addOnFailureListener(e -> {
                    auth.signOut();
                    callback.onError(mapError(app, e));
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

    public static String mapError(Context ctx, Exception e) {
        if (e instanceof FirebaseAuthWeakPasswordException) return ctx.getString(R.string.err_weak_password);
        if (e instanceof FirebaseAuthUserCollisionException) return ctx.getString(R.string.err_email_taken);
        if (e instanceof FirebaseAuthInvalidUserException
                && "ERROR_USER_DISABLED".equals(((FirebaseAuthInvalidUserException) e).getErrorCode()))
            return ctx.getString(R.string.err_account_disabled);
        if (e instanceof FirebaseAuthInvalidUserException
                || e instanceof FirebaseAuthInvalidCredentialsException) return ctx.getString(R.string.err_bad_credentials);
        if (e instanceof FirebaseTooManyRequestsException) return ctx.getString(R.string.err_too_many);
        if (e instanceof FirebaseNetworkException) return ctx.getString(R.string.err_network);
        return ctx.getString(R.string.err_generic);
    }
}
