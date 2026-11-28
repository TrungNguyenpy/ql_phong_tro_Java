package com.example.manager_room.util;

import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.widget.TextViewCompat;

import com.example.manager_room.R;
import com.google.android.material.textfield.TextInputLayout;

public final class FormUtils {
    private FormUtils() { }

    public static String text(TextInputLayout til) {
        return til.getEditText() == null ? "" : til.getEditText().getText().toString().trim();
    }

    // Tự xóa lỗi của ô khi người dùng bắt đầu gõ lại
    public static void clearErrorOnType(TextInputLayout... layouts) {
        for (TextInputLayout til : layouts) {
            if (til.getEditText() == null) continue;
            til.getEditText().addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { til.setError(null); }
                @Override public void afterTextChanged(Editable s) { }
            });
        }
    }

    // Banner lỗi (error = true) hoặc thành công (error = false)
    public static void showBanner(TextView banner, String message, boolean error) {
        int bg = ContextCompat.getColor(banner.getContext(), error ? R.color.status_red_bg : R.color.status_green_bg);
        int fg = ContextCompat.getColor(banner.getContext(), error ? R.color.status_red : R.color.status_green);
        banner.setBackgroundTintList(ColorStateList.valueOf(bg));
        banner.setTextColor(ContextCompat.getColor(banner.getContext(), R.color.text_primary));
        banner.setCompoundDrawablesRelativeWithIntrinsicBounds(
                error ? R.drawable.ic_alert_triangle : R.drawable.ic_check_circle, 0, 0, 0);
        TextViewCompat.setCompoundDrawableTintList(banner, ColorStateList.valueOf(fg));
        banner.setText(message);
        banner.setVisibility(View.VISIBLE);
    }

    public static String normalizePhone(String phone) {
        return phone.replaceAll("[\\s.\\-]", "");
    }

    public static boolean isValidPhone(String phone) {
        return normalizePhone(phone).matches("(0|\\+84)\\d{9}");
    }
}
