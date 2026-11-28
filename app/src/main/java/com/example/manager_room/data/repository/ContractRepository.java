package com.example.manager_room.data.repository;

import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Query;

import java.util.HashMap;
import java.util.Map;

public class ContractRepository {

    public interface LoadCallback {
        void onLoaded(Contract contract, RentalRoom room, UserProfile tenant);
        void onError(String message);
    }

    public interface ResultCallback {
        void onSuccess();
        void onError(String message);
    }

    // Hợp đồng ACTIVE của phòng.
    // tenantIdOrNull: người thuê phải truyền UID của mình (để khớp Security Rules); Admin truyền null
    public static void loadByRoom(String roomId, String tenantIdOrNull, LoadCallback cb) {
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        Query q = db.collection("contracts").whereEqualTo("roomId", roomId).whereEqualTo("status", "ACTIVE");
        if (tenantIdOrNull != null) q = q.whereEqualTo("tenantId", tenantIdOrNull);

        q.limit(1).get().addOnSuccessListener(cs -> {
            if (cs.isEmpty()) {
                cb.onError("Phòng này chưa có hợp đồng thuê đang hiệu lực!");
                return;
            }
            Contract contract = cs.getDocuments().get(0).toObject(Contract.class);
            loadParts(db, contract, cb);
        }).addOnFailureListener(e -> cb.onError(msg(e)));
    }

    // Một hợp đồng bất kỳ theo id (kể cả đã hết hạn hoặc đã chấm dứt) - Phần 4A.
    // tenantIdOrNull: như loadByRoom (người thuê truyền UID của mình)
    public static void loadById(String contractId, String tenantIdOrNull, LoadCallback cb) {
        if (contractId == null || contractId.isEmpty()) {
            cb.onError("Dữ liệu hợp đồng không hợp lệ!");
            return;
        }
        FirebaseFirestore db = FirebaseFirestore.getInstance();
        db.collection("contracts").document(contractId).get().addOnSuccessListener(doc -> {
            if (!doc.exists()) {
                cb.onError("Hợp đồng không còn tồn tại!");
                return;
            }
            Contract contract = doc.toObject(Contract.class);
            if (contract != null && tenantIdOrNull != null && !tenantIdOrNull.equals(contract.getTenantId())) {
                cb.onError("Bạn không có quyền xem hợp đồng này!");
                return;
            }
            loadParts(db, contract, cb);
        }).addOnFailureListener(e -> cb.onError(msg(e)));
    }

    // Nạp phòng và người thuê của hợp đồng.
    // Phòng đã bị xóa (3A giữ lại hợp đồng cũ): dùng bản sao số phòng trong hợp đồng, diện tích để trống.
    private static void loadParts(FirebaseFirestore db, Contract contract, LoadCallback cb) {
        if (contract == null || contract.getRoomId() == null || contract.getTenantId() == null) {
            cb.onError("Dữ liệu hợp đồng không hợp lệ!");
            return;
        }
        Task<DocumentSnapshot> roomTask = db.collection("rooms").document(contract.getRoomId()).get();
        Task<DocumentSnapshot> userTask = db.collection("users").document(contract.getTenantId()).get();
        Tasks.whenAllComplete(roomTask, userTask).addOnSuccessListener(done -> {
            if (!roomTask.isSuccessful()) {
                cb.onError(msg(roomTask.getException()));
                return;
            }
            if (!userTask.isSuccessful()) {
                cb.onError(msg(userTask.getException()));
                return;
            }
            DocumentSnapshot roomDoc = roomTask.getResult();
            RentalRoom room = roomDoc.exists() ? roomDoc.toObject(RentalRoom.class) : null;
            if (room == null) {
                room = new RentalRoom(contract.getRoomNumber() == null ? "" : contract.getRoomNumber(),
                        contract.getRentalPrice(), 0, "", "");
                room.setId(contract.getRoomId());
            }
            DocumentSnapshot userDoc = userTask.getResult();
            UserProfile tenant = userDoc.exists() ? UserProfile.fromDoc(userDoc)
                    : new UserProfile(contract.getTenantId(), "",
                    contract.getTenantName() == null ? "" : contract.getTenantName(), "", "USER", "", "");
            cb.onLoaded(contract, room, tenant);
        });
    }

    public static void update(String contractId, double price, double deposit, String endDate,
                              String terms, ResultCallback cb) {
        Map<String, Object> data = new HashMap<>();
        data.put("rentalPrice", price);
        data.put("deposit", deposit);
        data.put("endDate", endDate);
        data.put("terms", terms);
        FirebaseFirestore.getInstance().collection("contracts").document(contractId).update(data)
                .addOnSuccessListener(v -> cb.onSuccess())
                .addOnFailureListener(e -> cb.onError(msg(e)));
    }

    private static String msg(Exception e) {
        if (e instanceof FirebaseFirestoreException) {
            switch (((FirebaseFirestoreException) e).getCode()) {
                case PERMISSION_DENIED:
                case UNAUTHENTICATED:
                    return "Bạn không có quyền xem dữ liệu này!";
                case UNAVAILABLE:
                case DEADLINE_EXCEEDED:
                    return "Không có kết nối mạng hoặc máy chủ không phản hồi. Hãy kiểm tra mạng rồi thử lại.";
                default:
                    break;
            }
        }
        return e != null && e.getMessage() != null ? e.getMessage() : "Đã xảy ra lỗi!";
    }
}
