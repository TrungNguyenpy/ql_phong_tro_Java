package com.example.manager_room.util;

import java.text.Normalizer;
import java.util.Locale;

// Đặt tên file PDF có ý nghĩa, không dấu, không ký tự lạ: HopDong_P104_11-2026.pdf, HoaDon_P104_11-2026.pdf
public final class PdfFileNames {
    private PdfFileNames() { }

    // "104" -> "P104", "A101" -> "A101", "Phòng 5" -> "Phong5"
    static String roomTag(String roomNumber) {
        String s = roomNumber == null ? "" : roomNumber.trim();
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        s = s.replace('đ', 'd').replace('Đ', 'D');
        s = s.replaceAll("[^A-Za-z0-9]", "");
        if (s.isEmpty()) return "Phong";
        if (Character.isDigit(s.charAt(0))) return "P" + s;
        return s;
    }

    // startDateIso: yyyy-MM-dd (ngày bắt đầu hợp đồng); không đọc được thì bỏ phần tháng-năm
    public static String contract(String roomNumber, String startDateIso) {
        String tail = "";
        if (startDateIso != null && startDateIso.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
            tail = "_" + startDateIso.substring(5, 7) + "-" + startDateIso.substring(0, 4);
        }
        return "HopDong_" + roomTag(roomNumber) + tail + ".pdf";
    }

    public static String invoice(String roomNumber, int month, int year) {
        return "HoaDon_" + roomTag(roomNumber) + "_"
                + String.format(Locale.US, "%02d-%d", month, year) + ".pdf";
    }
}
