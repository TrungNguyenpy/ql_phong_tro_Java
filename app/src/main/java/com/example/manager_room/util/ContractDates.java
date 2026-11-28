package com.example.manager_room.util;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

// Tính số ngày còn lại của hợp đồng (theo ngày, không theo giờ)
public final class ContractDates {
    // Ngưỡng cảnh báo sắp hết hạn (ngày)
    public static final int EXPIRING_DAYS = 30;

    private ContractDates() { }

    // Số ngày từ hôm nay đến endIso (yyyy-MM-dd): dương = còn, 0 = hôm nay, âm = quá hạn; null nếu không đọc được
    public static Integer daysLeft(String endIso) {
        if (endIso == null || endIso.isEmpty()) return null;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            f.setLenient(false);
            Date end = f.parse(endIso);
            if (end == null) return null;
            Calendar today = Calendar.getInstance();
            today.set(Calendar.HOUR_OF_DAY, 0);
            today.set(Calendar.MINUTE, 0);
            today.set(Calendar.SECOND, 0);
            today.set(Calendar.MILLISECOND, 0);
            double diff = (end.getTime() - today.getTimeInMillis()) / 86400000.0;
            return (int) Math.round(diff);
        } catch (Exception e) {
            return null;
        }
    }
}
