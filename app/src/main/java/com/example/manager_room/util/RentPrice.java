package com.example.manager_room.util;

/** Giá thuê hiển thị cho người thuê (Phần 6B): theo GIÁ HỢP ĐỒNG, chỉ lùi về giá phòng khi giá hợp đồng không dương. */
public final class RentPrice {
    private RentPrice() { }

    /** Trả giá hợp đồng nếu > 0; ngược lại giá phòng nếu > 0; ngược lại 0 (NaN coi như không có). */
    public static double effective(double contractPrice, double roomPrice) {
        if (contractPrice > 0) return contractPrice;
        if (roomPrice > 0) return roomPrice;
        return 0;
    }

    /** true nếu có một mức giá hợp lệ để hiển thị. */
    public static boolean hasPrice(double contractPrice, double roomPrice) {
        return effective(contractPrice, roomPrice) > 0;
    }
}
