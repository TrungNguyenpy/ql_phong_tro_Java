package com.example.manager_room.ui.user;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Transformations;

import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.MeterReading;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.FirestoreDocLiveData;
import com.example.manager_room.data.repository.FirestoreListLiveData;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.data.repository.Sorters;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;

import java.util.List;

public class UserViewModel extends AndroidViewModel {
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final String uid;

    private final LiveData<UserProfile> currentUser;
    private final LiveData<Contract> activeContract;
    private final FirestoreListLiveData<Invoice> myInvoices;

    public interface UpdateCallback {
        void onSuccess();
        void onError(String error);
    }

    public UserViewModel(@NonNull Application application) {
        super(application);
        FirebaseUser fu = auth.getCurrentUser();
        uid = fu != null ? fu.getUid() : "";
        String docId = uid.isEmpty() ? "_none_" : uid;

        currentUser = new FirestoreDocLiveData<UserProfile>(db.collection("users").document(docId), UserProfile::fromDoc);

        LiveData<List<Contract>> myContracts = new FirestoreListLiveData<Contract>(
                db.collection("contracts").whereEqualTo("tenantId", uid),
                d -> d.toObject(Contract.class), null);
        activeContract = Transformations.map(myContracts, list -> {
            for (Contract c : list) if ("ACTIVE".equals(c.getStatus())) return c;
            return null;
        });

        myInvoices = new FirestoreListLiveData<Invoice>(
                db.collection("invoices").whereEqualTo("tenantId", uid),
                d -> d.toObject(Invoice.class), Sorters.INVOICES_NEWEST_FIRST);
    }

    public String getUid() { return uid; }

    public LiveData<UserProfile> getCurrentUser() { return currentUser; }

    public LiveData<Contract> getActiveContract() { return activeContract; }

    public LiveData<List<Invoice>> getMyInvoices() { return myInvoices; }

    public LiveData<LoadState> getMyInvoicesState() { return myInvoices.getState(); }

    public void retryMyInvoices() { myInvoices.retry(); }

    public LiveData<RentalRoom> getRoomById(String roomId) {
        return new FirestoreDocLiveData<RentalRoom>(db.collection("rooms").document(roomId),
                d -> d.toObject(RentalRoom.class));
    }

    public LiveData<Invoice> getLatestInvoice(String contractId) {
        return Transformations.map(myInvoices, list -> {
            for (Invoice i : list) if (contractId.equals(i.getContractId())) return i;
            return null;
        });
    }

    public FirestoreListLiveData<MeterReading> getMeterReadingsByRoom(String roomId) {
        return new FirestoreListLiveData<MeterReading>(
                db.collection("meterReadings").whereEqualTo("roomId", roomId).whereEqualTo("tenantId", uid),
                d -> d.toObject(MeterReading.class), Sorters.READINGS_NEWEST_FIRST);
    }

    public void updateProfile(String fullName, String phone, String identityCard, String address,
                              String oldPass, String newPass, UpdateCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError("Chưa đăng nhập!");
            return;
        }
        if (oldPass.isEmpty() != newPass.isEmpty()) {
            callback.onError("Hãy nhập đủ cả mật khẩu cũ và mật khẩu mới!");
            return;
        }

        Runnable saveProfile = () -> db.collection("users").document(user.getUid())
                .update("fullName", fullName, "phone", phone,
                        "identityCard", identityCard, "address", address)
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(
                        e.getMessage() != null ? e.getMessage() : "Không cập nhật được hồ sơ!"));

        if (!oldPass.isEmpty()) {
            if (newPass.length() < 6) {
                callback.onError("Mật khẩu mới tối thiểu 6 ký tự!");
                return;
            }
            AuthCredential credential = EmailAuthProvider.getCredential(user.getEmail(), oldPass);
            user.reauthenticate(credential)
                    .addOnSuccessListener(v -> user.updatePassword(newPass)
                            .addOnSuccessListener(v2 -> saveProfile.run())
                            .addOnFailureListener(e -> callback.onError("Không đổi được mật khẩu: " + e.getMessage())))
                    .addOnFailureListener(e -> callback.onError("Mật khẩu cũ không chính xác!"));
        } else {
            saveProfile.run();
        }
    }
}