package com.example.manager_room.util;

import com.example.manager_room.data.entity.Issue;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Logic thuần Java cho sự cố / yêu cầu sửa chữa (Phần 6C): kiểm tra dữ liệu, chuyển trạng thái, đếm,
 * lọc, giới hạn chống spam phía ứng dụng. Các hằng và luật PHẢI khớp khối {@code match /issues} trong
 * firestore.rules.
 *
 * Độ dài chuỗi tính bằng String.length() (đơn vị UTF-16). Chữ Việt có dấu dựng sẵn (NFC, như bàn phím
 * Android gõ ra) mỗi ký tự là 1 đơn vị nên "ệ" tính là 1; chỉ emoji tính 2. Chuỗi gõ ở dạng tổ hợp
 * (NFD) được {@link #normalize} chuyển về NFC trước khi đếm và ghi.
 */
public final class IssueLogic {
    private IssueLogic() { }

    public static final int TITLE_MAX = 80;
    public static final int DESCRIPTION_MAX = 500;
    public static final int NOTE_MAX = 500;
    /** Tối đa số sự cố đang mở (OPEN hoặc IN_PROGRESS) cùng lúc của một người thuê (chỉ giới hạn ở app). */
    public static final int MAX_OPEN = 5;
    /** Giãn cách tối thiểu giữa hai lần gửi (giây), chỉ giới hạn ở app. */
    public static final int COOLDOWN_SECONDS = 60;

    public static final String STAMP_PATTERN = "yyyy-MM-dd HH:mm";

    // ---------- Chuỗi ----------

    /** Bỏ khoảng trắng hai đầu, đưa về NFC; null thành "". */
    public static String normalize(String raw) {
        if (raw == null) return "";
        String s = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFC);
        return s.trim();
    }

    public static int length(String s) {
        return s == null ? 0 : s.length();
    }

    // ---------- Giá trị cho phép ----------

    public static boolean isValidCategory(String c) {
        return Issue.CAT_ELECTRIC.equals(c) || Issue.CAT_WATER.equals(c) || Issue.CAT_DEVICE.equals(c)
                || Issue.CAT_SECURITY.equals(c) || Issue.CAT_OTHER.equals(c);
    }

    public static boolean isValidUrgency(String u) {
        return Issue.URGENCY_NORMAL.equals(u) || Issue.URGENCY_URGENT.equals(u);
    }

    public static boolean isValidStatus(String s) {
        return Issue.STATUS_OPEN.equals(s) || Issue.STATUS_IN_PROGRESS.equals(s)
                || Issue.STATUS_DONE.equals(s) || Issue.STATUS_REJECTED.equals(s)
                || Issue.STATUS_CANCELLED.equals(s);
    }

    // ---------- Kiểm tra form tạo ----------

    public enum FormError { NONE, TITLE_EMPTY, TITLE_TOO_LONG, DESC_EMPTY, DESC_TOO_LONG, BAD_CATEGORY, BAD_URGENCY }

    /** Truyền vào chuỗi ĐÃ {@link #normalize}. */
    public static FormError validateForm(String title, String description, String category, String urgency) {
        if (length(title) == 0) return FormError.TITLE_EMPTY;
        if (length(title) > TITLE_MAX) return FormError.TITLE_TOO_LONG;
        if (length(description) == 0) return FormError.DESC_EMPTY;
        if (length(description) > DESCRIPTION_MAX) return FormError.DESC_TOO_LONG;
        if (!isValidCategory(category)) return FormError.BAD_CATEGORY;
        if (!isValidUrgency(urgency)) return FormError.BAD_URGENCY;
        return FormError.NONE;
    }

    public static boolean isValidNote(String note) {
        return note != null && note.length() <= NOTE_MAX;
    }

    // ---------- Chuyển trạng thái ----------

    /** Đang mở: chưa đóng (OPEN hoặc IN_PROGRESS). */
    public static boolean isOpenStatus(String status) {
        return Issue.STATUS_OPEN.equals(status) || Issue.STATUS_IN_PROGRESS.equals(status);
    }

    /** Đã đóng: DONE, REJECTED hoặc CANCELLED. */
    public static boolean isClosedStatus(String status) {
        return Issue.STATUS_DONE.equals(status) || Issue.STATUS_REJECTED.equals(status)
                || Issue.STATUS_CANCELLED.equals(status);
    }

    /** Người thuê chỉ được OPEN -> CANCELLED. */
    public static boolean canTenantChange(String from, String to) {
        return Issue.STATUS_OPEN.equals(from) && Issue.STATUS_CANCELLED.equals(to);
    }

    public static boolean canTenantCancel(Issue issue) {
        return issue != null && Issue.STATUS_OPEN.equals(issue.getStatus());
    }

    /**
     * Chủ trọ: không sửa sự cố đã CANCELLED; không đưa về OPEN (trừ khi đang OPEN và chỉ sửa ghi chú);
     * không chuyển sang CANCELLED (chỉ người thuê hủy). Cho phép giữ nguyên trạng thái để chỉ sửa ghi chú,
     * và mở lại DONE/REJECTED thành IN_PROGRESS.
     */
    public static boolean canAdminChange(String from, String to) {
        if (!isValidStatus(from) || !isValidStatus(to)) return false;
        if (Issue.STATUS_CANCELLED.equals(from) || Issue.STATUS_CANCELLED.equals(to)) return false;
        if (from.equals(to)) return true;
        return !Issue.STATUS_OPEN.equals(to);
    }

    /** Trạng thái chủ trọ có thể chọn từ trạng thái hiện tại (gồm chính nó), theo thứ tự hiển thị. */
    public static List<String> adminTargets(String from) {
        List<String> out = new ArrayList<>();
        String[] all = {Issue.STATUS_OPEN, Issue.STATUS_IN_PROGRESS, Issue.STATUS_DONE, Issue.STATUS_REJECTED};
        for (String to : all) if (canAdminChange(from, to)) out.add(to);
        return out;
    }

    /** resolvedAt mới: có thời điểm khi DONE/REJECTED, ngược lại rỗng (khớp Rules). */
    public static boolean needsResolvedAt(String status) {
        return Issue.STATUS_DONE.equals(status) || Issue.STATUS_REJECTED.equals(status);
    }

    /** Chủ trọ chỉ xóa sự cố đã đóng. */
    public static boolean canAdminDelete(Issue issue) {
        return issue != null && isClosedStatus(issue.getStatus());
    }

    // ---------- Đếm và lọc ----------

    public static int countOpen(List<Issue> list) {
        int n = 0;
        if (list != null) for (Issue i : list) if (i != null && isOpenStatus(i.getStatus())) n++;
        return n;
    }

    public static int countByStatus(List<Issue> list, String status) {
        int n = 0;
        if (list != null) for (Issue i : list) if (i != null && status != null && status.equals(i.getStatus())) n++;
        return n;
    }

    /** Bộ lọc của người thuê: ALL | OPEN (đang mở: OPEN + IN_PROGRESS) | CLOSED (DONE, REJECTED, CANCELLED). */
    public enum TenantFilter { ALL, OPEN, CLOSED }

    public static List<Issue> filterForTenant(List<Issue> list, TenantFilter f) {
        List<Issue> out = new ArrayList<>();
        if (list == null) return out;
        for (Issue i : list) {
            if (i == null) continue;
            boolean keep = f == TenantFilter.ALL
                    || (f == TenantFilter.OPEN && isOpenStatus(i.getStatus()))
                    || (f == TenantFilter.CLOSED && isClosedStatus(i.getStatus()));
            if (keep) out.add(i);
        }
        return out;
    }

    /** Lọc theo trạng thái (null = tất cả) và số phòng (null hoặc rỗng = mọi phòng); dùng cho chủ trọ (6C-2). */
    public static List<Issue> filter(List<Issue> list, String status, String roomId) {
        List<Issue> out = new ArrayList<>();
        if (list == null) return out;
        for (Issue i : list) {
            if (i == null) continue;
            if (status != null && !status.equals(i.getStatus())) continue;
            if (roomId != null && !roomId.isEmpty() && !roomId.equals(i.getRoomId())) continue;
            out.add(i);
        }
        return out;
    }

    // ---------- Giới hạn chống spam (chỉ ở ứng dụng) ----------

    public enum SubmitCheck { OK, TOO_MANY_OPEN, COOLDOWN }

    /**
     * @param openCount      số sự cố đang mở của người thuê (từ danh sách đã tải)
     * @param lastSubmitMs   thời điểm gửi lần trước (ms); <= 0 nếu chưa gửi lần nào trong phiên
     * @param nowMs          thời điểm hiện tại (ms)
     * Nếu cả hai vi phạm, báo TOO_MANY_OPEN (lý do lâu hơn phải xử lý trước).
     */
    public static SubmitCheck checkSubmit(int openCount, long lastSubmitMs, long nowMs) {
        if (openCount >= MAX_OPEN) return SubmitCheck.TOO_MANY_OPEN;
        if (cooldownRemainingSeconds(lastSubmitMs, nowMs) > 0) return SubmitCheck.COOLDOWN;
        return SubmitCheck.OK;
    }

    /** Số giây còn phải chờ (làm tròn lên); 0 nếu được gửi. Đồng hồ máy chỉnh lùi không khóa quá 60 giây. */
    public static int cooldownRemainingSeconds(long lastSubmitMs, long nowMs) {
        if (lastSubmitMs <= 0) return 0;
        long elapsed = nowMs - lastSubmitMs;
        if (elapsed < 0) return 0;           // đồng hồ chỉnh lùi: không giữ người dùng chờ vô hạn
        long total = COOLDOWN_SECONDS * 1000L;
        if (elapsed >= total) return 0;
        return (int) ((total - elapsed + 999) / 1000);
    }

    // ---------- Thời điểm ----------

    public static boolean isValidStamp(String stamp) {
        return stamp != null && stamp.matches("^[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}$");
    }

    public static String stamp(Date when) {
        return new SimpleDateFormat(STAMP_PATTERN, Locale.US).format(when);
    }

    public static String stampNow() {
        return stamp(new Date());
    }
}
