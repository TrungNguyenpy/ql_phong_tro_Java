package com.example.manager_room.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TransferContentTest {

    @Test
    public void accentedName_isStripped() {
        assertEquals("P104 T11 2026 Nguyen Van A",
                TransferContent.suggest("104", 11, 2026, "Nguyễn Văn A"));
        assertEquals("Dang Thi Huyen", TransferContent.stripAccents("Đặng Thị Huyền"));
    }

    @Test
    public void roomCode_rules() {
        assertEquals("P104", TransferContent.roomCode("104"));
        assertEquals("P104", TransferContent.roomCode("P104"));
        assertEquals("A12", TransferContent.roomCode("A 12"));
        assertEquals("", TransferContent.roomCode(null));
        assertEquals("", TransferContent.roomCode("  "));
    }

    @Test
    public void missingParts_areSkipped() {
        assertEquals("T3 2027", TransferContent.suggest(null, 3, 2027, null));
        assertEquals("P5 T3 2027", TransferContent.suggest("5", 3, 2027, "  "));
    }

    @Test
    public void specialCharacters_removedFromName() {
        assertEquals("P7 T1 2027 O Brien", TransferContent.suggest("7", 1, 2027, "O'Brien"));
        assertEquals("P7 T1 2027 Le Van B", TransferContent.suggest("7", 1, 2027, "Lê  Văn\nB!!"));
    }

    @Test
    public void longName_isTrimmedAtWordBoundary() {
        String s = TransferContent.suggest("104", 11, 2026,
                "Nguyễn Thị Phương Thảo Anh Minh Quỳnh Như Hoàng Gia Bảo");
        assertTrue(s.length() <= TransferContent.MAX_LENGTH);
        assertTrue(s.startsWith("P104 T11 2026 Nguyen Thi Phuong"));
        // không cắt giữa từ: ký tự cuối là phần cuối của một từ nguyên vẹn trong tên gốc
        String last = s.substring(s.lastIndexOf(' ') + 1);
        assertTrue("Nguyen Thi Phuong Thao Anh Minh Quynh Nhu Hoang Gia Bao".contains(last));
    }
}
