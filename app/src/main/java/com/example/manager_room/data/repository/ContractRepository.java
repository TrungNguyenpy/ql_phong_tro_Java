package com.example.manager_room.data.repository;

import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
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
            if (contract == null) {
                cb.onError("Dữ liệu hợp đồng không hợp lệ!");
                return;
            }
            Task<DocumentSnapshot> roomTask = db.collection("rooms").document(roomId).get();
            Task<DocumentSnapshot> userTask = db.collection("users").document(contract.getTenantId()).get();
            Tasks.whenAllSuccess(roomTask, userTask).addOnSuccessListener(results -> {
                RentalRoom room = ((DocumentSnapshot) results.get(0)).toObject(RentalRoom.class);
                DocumentSnapshot userDoc = (DocumentSnapshot) results.get(1);
                UserProfile tenant = userDoc.exists() ? UserProfile.fromDoc(userDoc) : null;
                if (room == null || tenant == null) {
                    cb.onError("Không tìm thấy dữ liệu phòng hoặc người thuê!");
                    return;
                }
                cb.onLoaded(contract, room, tenant);
            }).addOnFailureListener(e -> cb.onError(msg(e)));
        }).addOnFailureListener(e -> cb.onError(msg(e)));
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
        return e.getMessage() != null ? e.getMessage() : "Đã xảy ra lỗi!";
    }
}