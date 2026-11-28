package com.example.manager_room.util;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.firebase.auth.FirebaseAuth;

public class SessionManager {
    private static final String PREF_NAME = "UserSession";
    private static final String KEY_UID = "uid";
    private static final String KEY_ROLE = "role";
    private static final String KEY_IS_LOGGED_IN = "is_logged_in";
    private static final String KEY_REMEMBER = "remember";

    private final SharedPreferences pref;

    public SessionManager(Context context) {
        pref = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    // Lưu thông tin khi đăng nhập thành công
    public void saveSession(String uid, String role) {
        pref.edit()
                .putString(KEY_UID, uid)
                .putString(KEY_ROLE, role)
                .putBoolean(KEY_IS_LOGGED_IN, true)
                .apply();
    }

    public boolean isLoggedIn() {
        return pref.getBoolean(KEY_IS_LOGGED_IN, false);
    }

    public String getUid() {
        return pref.getString(KEY_UID, "");
    }

    public String getRole() {
        return pref.getString(KEY_ROLE, "");
    }

    public void setRemember(boolean remember) {
        pref.edit().putBoolean(KEY_REMEMBER, remember).apply();
    }

    public boolean isRemember() {
        return pref.getBoolean(KEY_REMEMBER, false);
    }

    // Xóa phiên và đăng xuất khỏi Firebase
    public void clearSession() {
        pref.edit().clear().apply();
        FirebaseAuth.getInstance().signOut();
    }
}