package com.example.manager_room.util;

import java.util.Locale;

/**
 * Soạn nội dung tin nhắn nhắc thu tiền gửi cho người thuê (Phần 6A) và xử lý số điện thoại, ước
 * lượng số tin SMS. Thuần Java (không phụ thuộc Android) nên test được bằng JUnit thường.
 * Mẫu câu nằm trong strings.xml và được truyền vào qua {@link Templates}.
 */
public final class ReminderMessageBuilder {
    private ReminderMessageBuilder() { }

    /**
     * Các mẫu câu (định dạng {@link String#format}):
     * <ul>
     * <li>normal / overdue / noDue: %1$s tên, %2$d tháng, %3$d năm, %4$s phòng, %5$s số nợ (vd "1.500.000đ"),
     *     %6$s hạn (dd/MM/yyyy; noDue không có tham số này)</li>
     * <li>sign: %1$s tên chủ trọ, được nối vào cuối nếu có tên</li>
     * <li>defaultName: cách gọi khi không có tên người thuê (vd "bạn")</li>
     * </ul>
     */
    public static final class Templates {
        public final String normal, overdue, noDue, sign, defaultName;

        public Templates(String normal, String overdue, String noDue, String sign, String defaultName) {
            this.normal = normal;
            this.overdue = overdue;
            this.noDue = noDue;
            this.sign = sign;
            this.defaultName = defaultName;
        }
    }

    /**
     * @param dueIso   hạn thanh toán "yyyy-MM-dd" hoặc null/"" nếu chưa cấu hình ngày thanh toán
     * @param overdue  true nếu đã quá hạn (dùng mẫu overdue khi có hạn)
     * @param landlordName tên chủ trọ để ký cuối tin (null/"" thì bỏ)
     */
    public static String build(Templates t, String tenantName, String roomNumber, int month, int year,
                               long remaining, String dueIso, boolean overdue, String landlordName) {
        String name = singleLine(tenantName);
        if (name.isEmpty()) name = t.defaultName;
        String room = singleLine(roomNumber);
        if (room.isEmpty()) room = "—";
        String amount = formatMoney(remaining);
        String due = formatDate(dueIso);

        String body;
        if (due.isEmpty()) {
            body = String.format(Locale.ROOT, t.noDue, name, month, year, room, amount);
        } else if (overdue) {
            body = String.format(Locale.ROOT, t.overdue, name, month, year, room, amount, due);
        } else {
            body = String.format(Locale.ROOT, t.normal, name, month, year, room, amount, due);
        }
        String ll = singleLine(landlordName);
        if (!ll.isEmpty()) body = body + " " + String.format(Locale.ROOT, t.sign, ll);
        return body;
    }

    /** Số tiền kiểu Việt Nam: 1500000 -> "1.500.000đ"; số âm coi như 0. Không phụ thuộc locale máy. */
    public static String formatMoney(long v) {
        if (v < 0) v = 0;
        String digits = Long.toString(v);
        StringBuilder sb = new StringBuilder();
        int n = digits.length();
        for (int i = 0; i < n; i++) {
            sb.append(digits.charAt(i));
            int left = n - 1 - i;
            if (left > 0 && left % 3 == 0) sb.append('.');
        }
        return sb.append('đ').toString();
    }

    /** "2026-12-05" -> "05/12/2026"; null, rỗng hoặc sai định dạng -> "". */
    public static String formatDate(String iso) {
        if (iso == null || !iso.matches("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")) return "";
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }

    /** Gộp mọi khoảng trắng và xuống dòng thành một dấu cách, cắt hai đầu; null -> "". */
    public static String singleLine(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    /**
     * Số điện thoại hợp lệ ("0xxxxxxxxx" hoặc "+84xxxxxxxxx", cùng quy tắc FormUtils.isValidPhone) sau
     * khi bỏ dấu cách, ".", "-", "(", ")"; không hợp lệ hoặc thiếu -> "".
     */
    public static String cleanPhone(String raw) {
        if (raw == null) return "";
        String p = raw.replaceAll("[\\s.\\-()]", "");
        return p.matches("(0|\\+84)[0-9]{9}") ? p : "";
    }

    /**
     * Ước lượng số tin SMS: chỉ ký tự ASCII thì 160 ký tự/tin (153 khi ghép nhiều tin); có ký tự khác
     * (tiếng Việt có dấu) thì mã Unicode, 70 ký tự/tin (67 khi ghép). Chỉ là ước lượng để báo cho chủ
     * trọ biết cước, không dùng để cắt nội dung. Chuỗi rỗng -> 0.
     */
    public static int smsSegments(String text) {
        if (text == null || text.isEmpty()) return 0;
        boolean ascii = true;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) > 127) {
                ascii = false;
                break;
            }
        }
        int len = text.length();
        int single = ascii ? 160 : 70;
        int multi = ascii ? 153 : 67;
        return len <= single ? 1 : (len + multi - 1) / multi;
    }
}
