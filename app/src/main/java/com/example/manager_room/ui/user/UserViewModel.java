package com.example.manager_room.ui.user;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Transformations;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.MeterReading;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.FirestoreDocLiveData;
import com.example.manager_room.data.repository.FirestoreListLiveData;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.data.repository.Sorters;
import com.example.manager_room.data.repository.UserRepository;
import com.google.firebase.auth.AuthCredential;
import com.google.firebase.auth.EmailAuthProvider;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;

import java.util.List;

public class UserViewModel extends AndroidViewModel {
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final String uid;

    private final FirestoreDocLiveData<UserProfile> currentUser;
    private final LiveData<Contract> activeContract;
    private final FirestoreListLiveData<Invoice> myInvoices;
    private final FirestoreListLiveData<Contract> myContracts;

    public interface UpdateCallback {
        void onSuccess();
        void onError(String error);
    }

    public interface PasswordCallback {
        void onSuccess();
        void onWrongOldPassword();
        void onError(String error);
    }

    public UserViewModel(@NonNull Application application) {
        super(application);
        FirebaseUser fu = auth.getCurrentUser();
        uid = fu != null ? fu.getUid() : "";
        String docId = uid.isEmpty() ? "_none_" : uid;

        currentUser = new FirestoreDocLiveData<UserProfile>(db.collection("users").document(docId), UserProfile::fromDoc);

        myContracts = new FirestoreListLiveData<Contract>(
                db.collection("contracts").whereEqualTo("tenantId", uid),
                d -> d.toObject(Contract.class), Sorters.CONTRACTS_NEWEST_FIRST);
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

    public LiveData<LoadState> getCurrentUserState() { return currentUser.getState(); }

    public void retryCurrentUser() { currentUser.retry(); }

    public LiveData<Contract> getActiveContract() { return activeContract; }

    // Mọi hợp đồng của người thuê (đang hiệu lực, hết hạn, đã chấm dứt), mới nhất trước
    public LiveData<List<Contract>> getMyContracts() { return myContracts; }

    public LiveData<LoadState> getMyContractsState() { return myContracts.getState(); }

    public void retryMyContracts() { myContracts.retry(); }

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
                              UpdateCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null) {
            callback.onError(getApplication().getString(R.string.err_not_logged_in));
            return;
        }
        db.collection("users").document(user.getUid())
                .update("fullName", fullName, "phone", phone,
                        "identityCard", identityCard, "address", address)
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> {
                    int msg = R.string.err_profile_update;
                    if (e instanceof FirebaseFirestoreException) {
                        FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
                        if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) msg = R.string.state_error_permission;
                        else if (code == FirebaseFirestoreException.Code.UNAVAILABLE) msg = R.string.err_network;
                    }
                    callback.onError(getApplication().getString(msg));
                });
    }

    public void changePassword(String oldPass, String newPass, PasswordCallback callback) {
        FirebaseUser user = auth.getCurrentUser();
        if (user == null || user.getEmail() == null) {
            callback.onError(getApplication().getString(R.string.err_not_logged_in));
            return;
        }
        AuthCredential credential = EmailAuthProvider.getCredential(user.getEmail(), oldPass);
        user.reauthenticate(credential)
                .addOnSuccessListener(v -> user.updatePassword(newPass)
                        .addOnSuccessListener(v2 -> callback.onSuccess())
                        .addOnFailureListener(e -> callback.onError(UserRepository.mapError(getApplication(), e))))
                .addOnFailureListener(e -> {
                    if (e instanceof FirebaseAuthInvalidCredentialsException
                            || e instanceof FirebaseAuthInvalidUserException) callback.onWrongOldPassword();
                    else callback.onError(UserRepository.mapError(getApplication(), e));
                });
    }
}
