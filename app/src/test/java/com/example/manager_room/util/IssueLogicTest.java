package com.example.manager_room.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.example.manager_room.data.entity.Issue;
import com.example.manager_room.util.IssueLogic.FormError;
import com.example.manager_room.util.IssueLogic.SubmitCheck;
import com.example.manager_room.util.IssueLogic.TenantFilter;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Gọi trực tiếp IssueLogic (code thật dùng trong ứng dụng). */
public class IssueLogicTest {

    private static Issue issue(String status) {
        Issue i = new Issue();
        i.setStatus(status);
        return i;
    }

    private static String repeat(String s, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(s);
        return b.toString();
    }

    // ---------- Chuyển trạng thái: người thuê ----------
    @Test
    public void tenant_onlyOpenToCancelled() {
        assertTrue(IssueLogic.canTenantChange("OPEN", "CANCELLED"));
        String[] others = {"OPEN", "IN_PROGRESS", "DONE", "REJECTED"};
        for (String to : others) assertFalse("OPEN->" + to, IssueLogic.canTenantChange("OPEN", to));
        String[] froms = {"IN_PROGRESS", "DONE", "REJECTED", "CANCELLED"};
        for (String from : froms) {
            assertFalse(from + "->CANCELLED", IssueLogic.canTenantChange(from, "CANCELLED"));
            assertFalse(from + "->OPEN", IssueLogic.canTenantChange(from, "OPEN"));
        }
    }

    @Test
    public void tenant_cancelOnlyWhileOpen() {
        assertTrue(IssueLogic.canTenantCancel(issue("OPEN")));
        assertFalse(IssueLogic.canTenantCancel(issue("IN_PROGRESS")));
        assertFalse(IssueLogic.canTenantCancel(issue("DONE")));
        assertFalse(IssueLogic.canTenantCancel(issue("REJECTED")));
        assertFalse(IssueLogic.canTenantCancel(issue("CANCELLED")));
        assertFalse(IssueLogic.canTenantCancel(null));
    }

    // ---------- Chuyển trạng thái: chủ trọ ----------
    @Test
    public void admin_validForwardAndReopen() {
        assertTrue(IssueLogic.canAdminChange("OPEN", "IN_PROGRESS"));
        assertTrue(IssueLogic.canAdminChange("OPEN", "DONE"));
        assertTrue(IssueLogic.canAdminChange("OPEN", "REJECTED"));
        assertTrue(IssueLogic.canAdminChange("IN_PROGRESS", "DONE"));
        assertTrue(IssueLogic.canAdminChange("IN_PROGRESS", "REJECTED"));
        assertTrue(IssueLogic.canAdminChange("DONE", "IN_PROGRESS"));      // mở lại
        assertTrue(IssueLogic.canAdminChange("REJECTED", "IN_PROGRESS"));
    }

    @Test
    public void admin_sameStatusAllowedForNoteOnlyEdit() {
        assertTrue(IssueLogic.canAdminChange("OPEN", "OPEN"));
        assertTrue(IssueLogic.canAdminChange("IN_PROGRESS", "IN_PROGRESS"));
        assertTrue(IssueLogic.canAdminChange("DONE", "DONE"));
        assertTrue(IssueLogic.canAdminChange("REJECTED", "REJECTED"));
    }

    @Test
    public void admin_invalidTransitions() {
        // đã CANCELLED: không sửa gì nữa, kể cả giữ nguyên
        String[] all = {"OPEN", "IN_PROGRESS", "DONE", "REJECTED", "CANCELLED"};
        for (String to : all) assertFalse("CANCELLED->" + to, IssueLogic.canAdminChange("CANCELLED", to));
        // không tự đặt CANCELLED (chỉ người thuê hủy)
        assertFalse(IssueLogic.canAdminChange("OPEN", "CANCELLED"));
        assertFalse(IssueLogic.canAdminChange("IN_PROGRESS", "CANCELLED"));
        // không đưa về OPEN từ trạng thái khác
        assertFalse(IssueLogic.canAdminChange("IN_PROGRESS", "OPEN"));
        assertFalse(IssueLogic.canAdminChange("DONE", "OPEN"));
        assertFalse(IssueLogic.canAdminChange("REJECTED", "OPEN"));
        // giá trị lạ
        assertFalse(IssueLogic.canAdminChange("OPEN", "WHATEVER"));
        assertFalse(IssueLogic.canAdminChange("", "DONE"));
        assertFalse(IssueLogic.canAdminChange(null, "DONE"));
        assertFalse(IssueLogic.canAdminChange("OPEN", null));
    }

    @Test
    public void admin_targets() {
        assertEquals(Arrays.asList("OPEN", "IN_PROGRESS", "DONE", "REJECTED"), IssueLogic.adminTargets("OPEN"));
        assertEquals(Arrays.asList("IN_PROGRESS", "DONE", "REJECTED"), IssueLogic.adminTargets("IN_PROGRESS"));
        assertEquals(Arrays.asList("IN_PROGRESS", "DONE", "REJECTED"), IssueLogic.adminTargets("DONE"));
        assertTrue(IssueLogic.adminTargets("CANCELLED").isEmpty());
    }

    @Test
    public void resolvedAtAndDelete() {
        assertTrue(IssueLogic.needsResolvedAt("DONE"));
        assertTrue(IssueLogic.needsResolvedAt("REJECTED"));
        assertFalse(IssueLogic.needsResolvedAt("OPEN"));
        assertFalse(IssueLogic.needsResolvedAt("IN_PROGRESS"));
        assertFalse(IssueLogic.needsResolvedAt("CANCELLED"));
        assertTrue(IssueLogic.canAdminDelete(issue("DONE")));
        assertTrue(IssueLogic.canAdminDelete(issue("REJECTED")));
        assertTrue(IssueLogic.canAdminDelete(issue("CANCELLED")));
        assertFalse(IssueLogic.canAdminDelete(issue("OPEN")));
        assertFalse(IssueLogic.canAdminDelete(issue("IN_PROGRESS")));
    }

    // ---------- Giới hạn 5 sự cố đang mở ----------
    @Test
    public void limit_fiveOpen() {
        long now = 1_000_000_000L;
        assertEquals(SubmitCheck.OK, IssueLogic.checkSubmit(0, 0, now));
        assertEquals(SubmitCheck.OK, IssueLogic.checkSubmit(4, 0, now));
        assertEquals(SubmitCheck.TOO_MANY_OPEN, IssueLogic.checkSubmit(5, 0, now));
        assertEquals(SubmitCheck.TOO_MANY_OPEN, IssueLogic.checkSubmit(9, 0, now));
    }

    @Test
    public void limit_countsOnlyOpenAndInProgress() {
        List<Issue> list = new ArrayList<>();
        list.add(issue("OPEN"));
        list.add(issue("OPEN"));
        list.add(issue("IN_PROGRESS"));
        list.add(issue("DONE"));
        list.add(issue("REJECTED"));
        list.add(issue("CANCELLED"));
        list.add(null);
        assertEquals(3, IssueLogic.countOpen(list));
        assertEquals(SubmitCheck.OK, IssueLogic.checkSubmit(IssueLogic.countOpen(list), 0, 1));
        // thêm 2 sự cố mở nữa thì chạm 5
        list.add(issue("OPEN"));
        list.add(issue("IN_PROGRESS"));
        assertEquals(5, IssueLogic.countOpen(list));
        assertEquals(SubmitCheck.TOO_MANY_OPEN, IssueLogic.checkSubmit(IssueLogic.countOpen(list), 0, 1));
    }

    @Test
    public void limit_cancelFreesASlot() {
        List<Issue> list = new ArrayList<>();
        for (int i = 0; i < 5; i++) list.add(issue("OPEN"));
        assertEquals(SubmitCheck.TOO_MANY_OPEN, IssueLogic.checkSubmit(IssueLogic.countOpen(list), 0, 1));
        list.get(0).setStatus("CANCELLED");
        assertEquals(SubmitCheck.OK, IssueLogic.checkSubmit(IssueLogic.countOpen(list), 0, 1));
    }

    // ---------- Chờ 60 giây ----------
    @Test
    public void cooldown_sixtySeconds() {
        long t0 = 5_000_000L;
        assertEquals(60, IssueLogic.cooldownRemainingSeconds(t0, t0));
        assertEquals(59, IssueLogic.cooldownRemainingSeconds(t0, t0 + 1_000));
        assertEquals(60, IssueLogic.cooldownRemainingSeconds(t0, t0 + 500));    // làm tròn lên
        assertEquals(1, IssueLogic.cooldownRemainingSeconds(t0, t0 + 59_000));
        assertEquals(1, IssueLogic.cooldownRemainingSeconds(t0, t0 + 59_999));
        assertEquals(0, IssueLogic.cooldownRemainingSeconds(t0, t0 + 60_000));  // đúng 60 s: được gửi
        assertEquals(0, IssueLogic.cooldownRemainingSeconds(t0, t0 + 61_000));
    }

    @Test
    public void cooldown_checkSubmit() {
        long t0 = 5_000_000L;
        assertEquals(SubmitCheck.COOLDOWN, IssueLogic.checkSubmit(1, t0, t0 + 30_000));
        assertEquals(SubmitCheck.COOLDOWN, IssueLogic.checkSubmit(0, t0, t0 + 59_999));
        assertEquals(SubmitCheck.OK, IssueLogic.checkSubmit(1, t0, t0 + 60_000));
        assertEquals(SubmitCheck.OK, IssueLogic.checkSubmit(0, 0, t0));  // chưa gửi lần nào
    }

    @Test
    public void cooldown_clockGoingBackwardsDoesNotLock() {
        assertEquals(0, IssueLogic.cooldownRemainingSeconds(10_000_000L, 9_000_000L));
        assertEquals(SubmitCheck.OK, IssueLogic.checkSubmit(0, 10_000_000L, 9_000_000L));
    }

    @Test
    public void limit_tooManyOpenWinsOverCooldown() {
        assertEquals(SubmitCheck.TOO_MANY_OPEN, IssueLogic.checkSubmit(5, 1_000L, 1_500L));
    }

    // ---------- Độ dài chuỗi tiếng Việt có dấu ----------
    @Test
    public void vietnamese_precomposedCountsOneCharEach() {
        String t = repeat("ệ", 80);          // ệ dựng sẵn U+1EC7
        assertEquals(80, t.length());
        assertEquals(FormError.NONE, IssueLogic.validateForm(t, "Mô tả", "OTHER", "NORMAL"));
        assertEquals(FormError.TITLE_TOO_LONG, IssueLogic.validateForm(t + "a", "Mô tả", "OTHER", "NORMAL"));
    }

    @Test
    public void vietnamese_decomposedIsNormalizedBeforeCounting() {
        String nfd = "ệ";       // e + chấm dưới + mũ = ệ dạng tổ hợp (3 đơn vị)
        assertEquals(3, nfd.length());
        String n = IssueLogic.normalize(nfd);
        assertEquals("ệ", n);           // ệ dựng sẵn
        assertEquals(1, n.length());
        // 80 chữ ệ gõ ở dạng tổ hợp vẫn được nhận sau chuẩn hóa
        String title = IssueLogic.normalize(repeat(nfd, 80));
        assertEquals(80, title.length());
        assertEquals(FormError.NONE, IssueLogic.validateForm(title, "Mô tả", "WATER", "URGENT"));
    }

    @Test
    public void vietnamese_fullSentenceLengths() {
        String s = "Vòi nước phòng tắm bị rò rỉ, nước chảy suốt đêm";
        assertEquals(s.length(), IssueLogic.length(s));
        assertEquals(FormError.NONE, IssueLogic.validateForm(IssueLogic.normalize(s), s, "WATER", "URGENT"));
        // mô tả đúng 500 và 501 ký tự có dấu
        String d500 = repeat("ắ", 500);
        assertEquals(FormError.NONE, IssueLogic.validateForm("Tiêu đề", d500, "DEVICE", "NORMAL"));
        assertEquals(FormError.DESC_TOO_LONG, IssueLogic.validateForm("Tiêu đề", d500 + "ắ", "DEVICE", "NORMAL"));
    }

    @Test
    public void emojiCountsTwoUnits() {
        String emoji = "🔧";      // 🔧 = 2 đơn vị UTF-16
        assertEquals(2, emoji.length());
        String t = repeat("a", 79) + emoji;  // 81 đơn vị
        assertEquals(FormError.TITLE_TOO_LONG, IssueLogic.validateForm(t, "x", "OTHER", "NORMAL"));
        assertEquals(FormError.NONE, IssueLogic.validateForm(repeat("a", 78) + emoji, "x", "OTHER", "NORMAL"));
    }

    @Test
    public void normalize_trimAndNull() {
        assertEquals("", IssueLogic.normalize(null));
        assertEquals("", IssueLogic.normalize("   "));
        assertEquals("Hỏng khóa", IssueLogic.normalize("  Hỏng khóa \n"));
    }

    // ---------- Kiểm tra form ----------
    @Test
    public void form_requiredAndEnums() {
        assertEquals(FormError.TITLE_EMPTY, IssueLogic.validateForm("", "m", "OTHER", "NORMAL"));
        assertEquals(FormError.DESC_EMPTY, IssueLogic.validateForm("t", "", "OTHER", "NORMAL"));
        assertEquals(FormError.BAD_CATEGORY, IssueLogic.validateForm("t", "m", "FOO", "NORMAL"));
        assertEquals(FormError.BAD_CATEGORY, IssueLogic.validateForm("t", "m", null, "NORMAL"));
        assertEquals(FormError.BAD_URGENCY, IssueLogic.validateForm("t", "m", "OTHER", "HIGH"));
        for (String c : new String[]{"ELECTRIC", "WATER", "DEVICE", "SECURITY", "OTHER"}) {
            assertEquals(FormError.NONE, IssueLogic.validateForm("t", "m", c, "URGENT"));
        }
        assertTrue(IssueLogic.isValidNote(repeat("ư", 500)));
        assertFalse(IssueLogic.isValidNote(repeat("ư", 501)));
        assertFalse(IssueLogic.isValidNote(null));
    }

    // ---------- Lọc ----------
    @Test
    public void filter_tenantTabs() {
        List<Issue> list = Arrays.asList(issue("OPEN"), issue("IN_PROGRESS"), issue("DONE"),
                issue("REJECTED"), issue("CANCELLED"));
        assertEquals(5, IssueLogic.filterForTenant(list, TenantFilter.ALL).size());
        assertEquals(2, IssueLogic.filterForTenant(list, TenantFilter.OPEN).size());
        assertEquals(3, IssueLogic.filterForTenant(list, TenantFilter.CLOSED).size());
        assertEquals(0, IssueLogic.filterForTenant(null, TenantFilter.ALL).size());
    }

    @Test
    public void filter_byStatusAndRoom() {
        Issue a = issue("OPEN"); a.setRoomId("r1");
        Issue b = issue("OPEN"); b.setRoomId("r2");
        Issue c = issue("DONE"); c.setRoomId("r1");
        List<Issue> list = Arrays.asList(a, b, c);
        assertEquals(3, IssueLogic.filter(list, null, null).size());
        assertEquals(2, IssueLogic.filter(list, "OPEN", null).size());
        assertEquals(1, IssueLogic.filter(list, "OPEN", "r1").size());
        assertEquals(2, IssueLogic.filter(list, null, "r1").size());
        assertEquals(3, IssueLogic.filter(list, null, "").size());
        assertEquals(1, IssueLogic.countByStatus(list, "DONE"));
    }

    // ---------- Thời điểm ----------
    @Test
    public void stamp_matchesRulesRegex() {
        assertTrue(IssueLogic.isValidStamp(IssueLogic.stampNow()));
        assertTrue(IssueLogic.isValidStamp("2026-11-29 08:05"));
        assertFalse(IssueLogic.isValidStamp("2026-11-29"));
        assertFalse(IssueLogic.isValidStamp("29/11/2026 08:05"));
        assertFalse(IssueLogic.isValidStamp(""));
        assertFalse(IssueLogic.isValidStamp(null));
    }

    @Test
    public void entity_defaultsForOldOrPartialDocuments() {
        Issue i = new Issue();
        assertEquals("OPEN", i.getStatus());
        assertEquals("OTHER", i.getCategory());
        assertEquals("NORMAL", i.getUrgency());
        assertEquals("", i.getAdminNote());
        assertEquals("", i.getResolvedAt());
        i.setStatus(null);
        i.setAdminNote(null);
        assertEquals("OPEN", i.getStatus());
        assertEquals("", i.getAdminNote());
    }
}
