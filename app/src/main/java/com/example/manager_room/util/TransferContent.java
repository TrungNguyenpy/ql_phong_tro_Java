package com.example.manager_room.util;

import java.text.Normalizer;

/**
 * Gợi ý "nội dung chuyển khoản" (không lưu vào dữ liệu): không dấu, chỉ chữ số/chữ cái/dấu cách vì
 * nhiều ngân hàng từ chối ký tự đặc biệt. Ví dụ "P104 T11 2026 Nguyen Van A". Thuần Java.
 */
public final class TransferContent {
    private TransferContent() { }

    /** Độ dài tối đa của gợi ý (an toàn cho đa số ngân hàng). */
    public static final int MAX_LENGTH = 50;

    public static String stripAccents(String s) {
        if (s == null) return "";
        String d = Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd').replace('Đ', 'D');
        return d;
    }

    /** Số phòng không dấu, chỉ chữ và số; bắt đầu bằng số thì thêm "P" ("104" -> "P104"). */
    public static String roomCode(String roomNumber) {
        String r = stripAccents(roomNumber).replaceAll("[^A-Za-z0-9]", "");
        if (r.isEmpty()) return "";
        return Character.isDigit(r.charAt(0)) ? "P" + r : r;
    }

    public static String suggest(String roomNumber, int month, int year, String tenantName) {
        StringBuilder sb = new StringBuilder();
        String room = roomCode(roomNumber);
        if (!room.isEmpty()) sb.append(room).append(' ');
        sb.append('T').append(month).append(' ').append(year);

        String name = stripAccents(tenantName).replaceAll("[^A-Za-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (name.isEmpty()) return sb.toString();
        // Thêm từng từ của tên cho tới khi chạm giới hạn độ dài, không cắt giữa từ
        for (String w : name.split(" ")) {
            if (sb.length() + 1 + w.length() > MAX_LENGTH) break;
            sb.append(' ').append(w);
        }
        return sb.toString();
    }
}
