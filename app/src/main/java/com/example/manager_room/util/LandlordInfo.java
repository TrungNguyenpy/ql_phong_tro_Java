package com.example.manager_room.util;

import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.SetOptions;

import java.util.HashMap;
import java.util.Map;

public class LandlordInfo {
    public static final String NAME = "name", CCCD = "cccd", PHONE = "phone",
            ADDRESS = "address", PROPERTY = "property",
            PAY_DAY = "pay_day", ELEC = "elec_rate", WATER = "water_rate",
            SERVICE = "service_fee",
            DEFAULT_TERMS = "default_terms",
            // Phần 6A: hướng dẫn chuyển khoản (văn bản tự do, <= TRANSFER_INFO_MAX ký tự); người thuê đọc được
            TRANSFER_INFO = "transfer_info";

    public static final int TRANSFER_INFO_MAX = 500;

    public interface SaveCallback {
        void onSuccess();
        void onError(String message);
    }

    private final Map<String, String> values = new HashMap<>();

    private static DocumentReference ref() {
        return FirebaseFirestore.getInstance().collection("settings").document("landlord");
    }

    public String get(String key) {
        String v = values.get(key);
        return v == null ? "" : v;
    }

    // Tải dữ liệu rồi gọi onDone (cả khi lỗi hoặc chưa có dữ liệu)
    public void load(Runnable onDone) {
        ref().get().addOnSuccessListener(doc -> {
            values.clear();
            if (doc.exists() && doc.getData() != null) {
                for (Map.Entry<String, Object> e : doc.getData().entrySet()) {
                    values.put(e.getKey(), e.getValue() == null ? "" : String.valueOf(e.getValue()));
                }
            }
            if (onDone != null) onDone.run();
        }).addOnFailureListener(e -> {
            if (onDone != null) onDone.run();
        });
    }

    public void save(Map<String, String> newValues, SaveCallback cb) {
        ref().set(newValues, SetOptions.merge()).addOnSuccessListener(v -> {
            values.putAll(newValues);
            cb.onSuccess();
        }).addOnFailureListener(e -> cb.onError(e.getMessage() != null ? e.getMessage() : "Lỗi lưu dữ liệu!"));
    }
}