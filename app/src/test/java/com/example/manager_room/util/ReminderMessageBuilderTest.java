package com.example.manager_room.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.BeforeClass;
import org.junit.Test;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import java.io.File;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * Dùng chính các mẫu câu trong strings.xml (đọc file thật) nên test hỏng nếu mẫu bị sửa sai
 * (thiếu tham số, sai thứ tự...). Gradle chạy test với thư mục làm việc là app/.
 */
public class ReminderMessageBuilderTest {

    private static ReminderMessageBuilder.Templates T;

    @BeforeClass
    public static void loadTemplates() throws Exception {
        File f = new File("src/main/res/values/strings.xml");
        if (!f.exists()) f = new File("app/src/main/res/values/strings.xml");
        Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(f);
        NodeList list = doc.getElementsByTagName("string");
        java.util.Map<String, String> m = new java.util.HashMap<>();
        for (int i = 0; i < list.getLength(); i++) {
            org.w3c.dom.Element e = (org.w3c.dom.Element) list.item(i);
            m.put(e.getAttribute("name"), unescape(e.getTextContent()));
        }
        T = new ReminderMessageBuilder.Templates(
                m.get("remind_msg_normal"), m.get("remind_msg_overdue"), m.get("remind_msg_nodue"),
                m.get("remind_msg_sign"), m.get("remind_default_name"));
        assertTrue("thiếu remind_msg_normal", T.normal != null && !T.normal.isEmpty());
        assertTrue("thiếu remind_msg_overdue", T.overdue != null && !T.overdue.isEmpty());
        assertTrue("thiếu remind_msg_nodue", T.noDue != null && !T.noDue.isEmpty());
        assertTrue("thiếu remind_msg_sign", T.sign != null && !T.sign.isEmpty());
        assertTrue("thiếu remind_default_name", T.defaultName != null && !T.defaultName.isEmpty());
    }

    // Bỏ dấu escape kiểu Android trong strings.xml
    private static String unescape(String s) {
        return s.replace("\\n", "\n").replace("\\'", "'").replace("\\\"", "\"").replace("\\@", "@");
    }

    // ---------- Soạn nội dung ----------
    @Test
    public void accentedName_andAmount_appearInMessage() {
        String msg = ReminderMessageBuilder.build(T, "Nguyễn Thị Phương Thảo", "P104", 11, 2026,
                3_550_000L, "2026-12-05", false, null);
        assertTrue(msg, msg.contains("Nguyễn Thị Phương Thảo"));
        assertTrue(msg, msg.contains("11/2026"));
        assertTrue(msg, msg.contains("P104"));
        assertTrue(msg, msg.contains("3.550.000đ"));
        assertTrue(msg, msg.contains("05/12/2026"));
        assertFalse(msg, msg.contains("%"));     // không sót tham số chưa thay
        assertFalse(msg, msg.contains("null"));
    }

    @Test
    public void overdue_usesOverdueTemplateAndMentionsDueDate() {
        String normal = ReminderMessageBuilder.build(T, "An", "P1", 10, 2026, 1_000_000L, "2026-11-05", false, null);
        String overdue = ReminderMessageBuilder.build(T, "An", "P1", 10, 2026, 1_000_000L, "2026-11-05", true, null);
        assertFalse(normal.equals(overdue));
        assertTrue(overdue, overdue.contains("05/11/2026"));
        assertTrue(overdue, overdue.contains("quá hạn"));
        assertFalse(normal, normal.contains("quá hạn"));
    }

    @Test
    public void noDueDate_usesTemplateWithoutDue() {
        String a = ReminderMessageBuilder.build(T, "An", "P1", 10, 2026, 500_000L, null, false, null);
        String b = ReminderMessageBuilder.build(T, "An", "P1", 10, 2026, 500_000L, "", true, null);
        assertEquals(a, b);                      // không có hạn thì không thể "quá hạn"
        assertFalse(a, a.contains("/") && a.contains("Hạn"));
        assertTrue(a, a.contains("500.000đ"));
    }

    @Test
    public void largeAmounts_areFormattedWithDots() {
        assertEquals("1.234.567.890đ", ReminderMessageBuilder.formatMoney(1_234_567_890L));
        assertEquals("9.000.000.000đ", ReminderMessageBuilder.formatMoney(9_000_000_000L));
        assertEquals("999đ", ReminderMessageBuilder.formatMoney(999));
        assertEquals("1.000đ", ReminderMessageBuilder.formatMoney(1000));
        assertEquals("0đ", ReminderMessageBuilder.formatMoney(0));
        assertEquals("0đ", ReminderMessageBuilder.formatMoney(-5));
        assertEquals("9.223.372.036.854.775.807đ", ReminderMessageBuilder.formatMoney(Long.MAX_VALUE));
        String msg = ReminderMessageBuilder.build(T, "An", "P1", 1, 2027, 12_345_678_900L, "2027-02-05", false, null);
        assertTrue(msg, msg.contains("12.345.678.900đ"));
    }

    @Test
    public void emptyName_usesDefaultName_andRoomFallback() {
        String msg = ReminderMessageBuilder.build(T, "   ", "", 3, 2027, 1_000_000L, null, false, null);
        assertTrue(msg, msg.contains(T.defaultName));
        assertTrue(msg, msg.contains("—"));
        String msg2 = ReminderMessageBuilder.build(T, null, null, 3, 2027, 1_000_000L, null, false, null);
        assertTrue(msg2, msg2.contains(T.defaultName));
    }

    @Test
    public void multilineName_isFlattened() {
        String msg = ReminderMessageBuilder.build(T, "  Lê   Văn\nB \t", "P2", 2, 2027, 100_000L, null, false, null);
        assertTrue(msg, msg.contains("Lê Văn B"));
        assertFalse(msg, msg.contains("\n"));
    }

    @Test
    public void landlordSignature_appendedOnlyWhenPresent() {
        String without = ReminderMessageBuilder.build(T, "An", "P1", 5, 2027, 1_000_000L, "2027-06-05", false, "  ");
        String with = ReminderMessageBuilder.build(T, "An", "P1", 5, 2027, 1_000_000L, "2027-06-05", false, "Trần Văn Chủ");
        assertTrue(with, with.startsWith(without));
        assertTrue(with, with.endsWith("Trần Văn Chủ"));
    }

    @Test
    public void typicalMessage_fitsInAFewSmsSegments() {
        String msg = ReminderMessageBuilder.build(T, "Nguyễn Văn An", "P104", 11, 2026, 3_550_000L,
                "2026-12-05", false, "Trần Chủ");
        assertTrue("Tin quá dài: " + msg.length() + " ký tự", msg.length() <= 220);
        assertTrue(ReminderMessageBuilder.smsSegments(msg) <= 4);
    }

    // ---------- Số điện thoại ----------
    @Test
    public void cleanPhone_acceptsValidFormats() {
        assertEquals("0912345678", ReminderMessageBuilder.cleanPhone("0912 345 678"));
        assertEquals("0912345678", ReminderMessageBuilder.cleanPhone("0912.345.678"));
        assertEquals("0912345678", ReminderMessageBuilder.cleanPhone(" 0912-345-678 "));
        assertEquals("+84912345678", ReminderMessageBuilder.cleanPhone("+84 912-345-678"));
        assertEquals("+84912345678", ReminderMessageBuilder.cleanPhone("+84(912)345678"));
    }

    @Test
    public void cleanPhone_missingOrInvalid_returnsEmpty() {
        assertEquals("", ReminderMessageBuilder.cleanPhone(null));
        assertEquals("", ReminderMessageBuilder.cleanPhone(""));
        assertEquals("", ReminderMessageBuilder.cleanPhone("   "));
        assertEquals("", ReminderMessageBuilder.cleanPhone("12345"));
        assertEquals("", ReminderMessageBuilder.cleanPhone("091234567"));      // thiếu số
        assertEquals("", ReminderMessageBuilder.cleanPhone("09123456789"));    // thừa số
        assertEquals("", ReminderMessageBuilder.cleanPhone("84912345678"));    // thiếu dấu +
        assertEquals("", ReminderMessageBuilder.cleanPhone("0912abc678"));
        assertEquals("", ReminderMessageBuilder.cleanPhone("smsto:0912345678"));
    }

    // ---------- Ước lượng số tin SMS ----------
    @Test
    public void smsSegments_asciiAndUnicode() {
        assertEquals(0, ReminderMessageBuilder.smsSegments(null));
        assertEquals(0, ReminderMessageBuilder.smsSegments(""));
        assertEquals(1, ReminderMessageBuilder.smsSegments(repeat('a', 160)));
        assertEquals(2, ReminderMessageBuilder.smsSegments(repeat('a', 161)));
        assertEquals(2, ReminderMessageBuilder.smsSegments(repeat('a', 306)));
        assertEquals(3, ReminderMessageBuilder.smsSegments(repeat('a', 307)));
        // có dấu tiếng Việt: Unicode
        assertEquals(1, ReminderMessageBuilder.smsSegments(repeat('ê', 70)));
        assertEquals(2, ReminderMessageBuilder.smsSegments(repeat('ê', 71)));
        assertEquals(2, ReminderMessageBuilder.smsSegments(repeat('ê', 134)));
        assertEquals(3, ReminderMessageBuilder.smsSegments(repeat('ê', 135)));
    }

    // ---------- Ngày ----------
    @Test
    public void formatDate_handlesBadInput() {
        assertEquals("05/12/2026", ReminderMessageBuilder.formatDate("2026-12-05"));
        assertEquals("", ReminderMessageBuilder.formatDate(null));
        assertEquals("", ReminderMessageBuilder.formatDate(""));
        assertEquals("", ReminderMessageBuilder.formatDate("05/12/2026"));
        assertEquals("", ReminderMessageBuilder.formatDate("2026-12-5"));
    }

    private static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(c);
        return sb.toString();
    }
}
