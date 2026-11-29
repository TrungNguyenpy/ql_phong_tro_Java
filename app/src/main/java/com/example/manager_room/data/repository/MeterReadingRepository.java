package com.example.manager_room.data.repository;

import com.example.manager_room.data.entity.MeterReading;
import com.google.firebase.firestore.FirebaseFirestore;

/** Đọc một chỉ số điện nước theo id (Phần 6A: hiện số cũ/số mới trong chi tiết hóa đơn). */
public final class MeterReadingRepository {
    private MeterReadingRepository() { }

    public interface Callback {
        /** reading là null nếu không tìm thấy hoặc không đọc được (vd. chỉ số cũ thiếu tenantId bị Rules chặn). */
        void onResult(MeterReading reading);
    }

    // Lỗi (quyền, mạng) coi như không có dữ liệu: nơi gọi giữ nguyên dòng chữ cũ
    public static void loadById(String id, Callback cb) {
        if (id == null || id.isEmpty()) {
            cb.onResult(null);
            return;
        }
        FirebaseFirestore.getInstance().collection("meterReadings").document(id).get()
                .addOnSuccessListener(d -> cb.onResult(d.exists() ? d.toObject(MeterReading.class) : null))
                .addOnFailureListener(e -> cb.onResult(null));
    }
}
