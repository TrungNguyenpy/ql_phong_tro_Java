package com.example.manager_room.ui.user;

import android.app.Application;
import android.graphics.Bitmap;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModelProvider;
import androidx.lifecycle.Transformations;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.Issue;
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
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.IssueLogic;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;

import com.example.manager_room.util.RoomImageUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public class UserViewModel extends AndroidViewModel {
    /**
     * Lấy UserViewModel dùng chung cho cả 5 tab (phạm vi Activity). KHÓA theo UID đang đăng nhập: tài khoản
     * khác sẽ nhận một instance MỚI, không bao giờ dùng lại dữ liệu, ảnh phòng hay trạng thái "đã tải" của
     * tài khoản trước. (Xem thêm UserMainActivity: mất phiên đăng nhập thì đóng màn hình; Activity đóng
     * thì ViewModel bị xóa và onCleared dọn bộ nhớ.)
     */
    public static UserViewModel of(Fragment fragment) {
        FirebaseUser u = FirebaseAuth.getInstance().getCurrentUser();
        String key = "UserViewModel:" + (u != null ? u.getUid() : "none");
        return new ViewModelProvider(fragment.requireActivity()).get(key, UserViewModel.class);
    }

    /** Trạng thái ảnh phòng (Phần 6B). */
    public static final class PhotoState {
        public enum Status { LOADING, LOADED, NONE, ERROR }

        public final Status status;
        public final Bitmap bitmap;   // chỉ khác null khi LOADED

        private PhotoState(Status status, Bitmap bitmap) {
            this.status = status;
            this.bitmap = bitmap;
        }
    }

    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirebaseAuth auth = FirebaseAuth.getInstance();
    private final String uid;

    private final FirestoreDocLiveData<UserProfile> currentUser;
    private final LiveData<Contract> activeContract;
    private final FirestoreListLiveData<Invoice> myInvoices;
    private final FirestoreListLiveData<Contract> myContracts;
    private final FirestoreListLiveData<Issue> myIssues;
    private final LiveData<Integer> openIssueCount;
    private long lastIssueSubmitMs = 0;   // chống gửi dồn (60 giây), chỉ trong phiên này

    private final Map<String, MutableLiveData<PhotoState>> photos = new HashMap<>();
    private final Map<String, FirestoreDocLiveData<RentalRoom>> rooms = new HashMap<>();
    private final ExecutorService imageExecutor = Executors.newSingleThreadExecutor();
    private final LiveData<RentalRoom> activeRoom;
    private final LiveData<PhotoState> activeRoomPhoto;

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

        // Sự cố của chính mình (Phần 6C): một listener dùng chung cho tab Báo sự cố và thẻ ở trang chính
        myIssues = new FirestoreListLiveData<Issue>(
                db.collection("issues").whereEqualTo("tenantId", uid),
                d -> d.toObject(Issue.class), Sorters.ISSUES_NEWEST_FIRST);
        openIssueCount = Transformations.map(myIssues, IssueLogic::countOpen);

        // Phòng và ảnh phòng của hợp đồng đang hiệu lực (đổi hợp đồng thì tự chuyển nguồn, không chồng listener)
        activeRoom = Transformations.switchMap(activeContract, c ->
                c == null || c.getRoomId() == null ? new MutableLiveData<RentalRoom>(null) : getRoomById(c.getRoomId()));
        activeRoomPhoto = Transformations.switchMap(activeContract, c ->
                c == null || c.getRoomId() == null ? new MutableLiveData<PhotoState>(null) : getRoomPhoto(c.getRoomId()));
    }

    @Override
    protected void onCleared() {
        // Activity đóng (đăng xuất, thoát): hủy giải mã ảnh đang chạy và thả ảnh khỏi bộ nhớ
        imageExecutor.shutdownNow();
        photos.clear();
        rooms.clear();
        super.onCleared();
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

    // Mỗi phòng chỉ một listener, dùng lại giữa các lần gọi (trước 6B mỗi lần gọi tạo một listener mới)
    public LiveData<RentalRoom> getRoomById(String roomId) {
        FirestoreDocLiveData<RentalRoom> live = rooms.get(roomId);
        if (live == null) {
            live = new FirestoreDocLiveData<RentalRoom>(db.collection("rooms").document(roomId),
                    d -> d.toObject(RentalRoom.class));
            rooms.put(roomId, live);
        }
        return live;
    }

    public LiveData<RentalRoom> getActiveRoom() { return activeRoom; }

    public LiveData<PhotoState> getActiveRoomPhoto() { return activeRoomPhoto; }

    /**
     * Ảnh phòng: đọc ĐÚNG 1 tài liệu roomImages/{roomId} một lần, giải mã ở luồng nền một lần rồi giữ
     * Bitmap trong ViewModel (đổi tab, xoay màn hình không đọc/giải mã lại). Lỗi thì ERROR, thử lại bằng
     * retryRoomPhoto. Không có ảnh thì NONE.
     */
    public LiveData<PhotoState> getRoomPhoto(String roomId) {
        MutableLiveData<PhotoState> live = photos.get(roomId);
        if (live == null) {
            live = new MutableLiveData<>(new PhotoState(PhotoState.Status.LOADING, null));
            photos.put(roomId, live);
            loadPhoto(roomId, live);
        }
        return live;
    }

    public void retryRoomPhoto(String roomId) {
        MutableLiveData<PhotoState> live = photos.get(roomId);
        PhotoState cur = live == null ? null : live.getValue();
        if (live == null || cur == null || cur.status != PhotoState.Status.ERROR) return;
        live.setValue(new PhotoState(PhotoState.Status.LOADING, null));
        loadPhoto(roomId, live);
    }

    private void loadPhoto(String roomId, MutableLiveData<PhotoState> live) {
        db.collection("roomImages").document(roomId).get()
                .addOnSuccessListener(doc -> {
                    String data = doc.exists() ? doc.getString("data") : null;
                    if (data == null || data.isEmpty()) {
                        live.setValue(new PhotoState(PhotoState.Status.NONE, null));
                        return;
                    }
                    try {
                        imageExecutor.execute(() -> {
                            Bitmap bmp = null;
                            try {
                                bmp = RoomImageUtils.fromBase64(data);
                            } catch (RuntimeException | OutOfMemoryError ignored) {
                                // để bmp = null: báo lỗi, không làm sập ứng dụng
                            }
                            live.postValue(bmp != null
                                    ? new PhotoState(PhotoState.Status.LOADED, bmp)
                                    : new PhotoState(PhotoState.Status.ERROR, null));
                        });
                    } catch (RejectedExecutionException e) {
                        // ViewModel đã bị hủy: bỏ qua
                    }
                })
                .addOnFailureListener(e -> live.setValue(new PhotoState(PhotoState.Status.ERROR, null)));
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

    // ---------- Báo chuyển khoản (Phần 6A) ----------
    // Người thuê báo "đã chuyển khoản": chỉ ghi 2 trường transferReportedAt/transferNote (Rules chặn mọi
    // trường khác). Kiểm tra lại trên bản mới nhất trong transaction; không đổi trạng thái hóa đơn.
    public void reportTransfer(String invoiceId, String note, UpdateCallback callback) {
        String clean = InvoiceCalculator.normalizeTransferNote(note);
        if (!InvoiceCalculator.isValidTransferNote(clean)) {
            callback.onError(getApplication().getString(R.string.xfer_err_note_long, InvoiceCalculator.TRANSFER_NOTE_MAX));
            return;
        }
        writeTransfer(invoiceId, InvoiceCalculator.transferStampNow(), clean, callback);
    }

    // Hủy báo: đưa cả hai trường về rỗng (Rules cho phép với hóa đơn còn nợ của chính mình)
    public void cancelTransferReport(String invoiceId, UpdateCallback callback) {
        writeTransfer(invoiceId, "", "", callback);
    }

    private void writeTransfer(String invoiceId, String stamp, String note, UpdateCallback callback) {
        DocumentReference ref = db.collection("invoices").document(invoiceId);
        db.runTransaction(tx -> {
                    DocumentSnapshot d = tx.get(ref);
                    if (!d.exists()) {
                        throw new FirebaseFirestoreException(getApplication().getString(R.string.xfer_err_gone),
                                FirebaseFirestoreException.Code.NOT_FOUND);
                    }
                    Boolean paid = d.getBoolean("paid");
                    Double paidAmt = d.getDouble("paidAmount");
                    Double total = d.getDouble("totalAmount");
                    String method = d.getString("payMethod");
                    if (!InvoiceCalculator.canReportTransfer(Boolean.TRUE.equals(paid),
                            paidAmt == null ? 0 : paidAmt, total == null ? 0 : total, method == null ? "" : method)) {
                        throw new FirebaseFirestoreException(getApplication().getString(R.string.xfer_err_not_allowed),
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    tx.update(ref, "transferReportedAt", stamp, "transferNote", note);
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> {
                    String msg;
                    if (e instanceof FirebaseFirestoreException) {
                        FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
                        if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                            msg = getApplication().getString(R.string.state_error_permission);
                        } else if (code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                            msg = getApplication().getString(R.string.err_network);
                        } else {
                            msg = e.getMessage() != null ? e.getMessage()
                                    : getApplication().getString(R.string.xfer_err_generic);
                        }
                    } else {
                        msg = getApplication().getString(R.string.xfer_err_generic);
                    }
                    callback.onError(msg);
                });
    }

    // ---------- Báo sự cố / yêu cầu sửa chữa (Phần 6C) ----------
    public LiveData<List<Issue>> getMyIssues() { return myIssues; }

    public LiveData<LoadState> getMyIssuesState() { return myIssues.getState(); }

    public void retryMyIssues() { myIssues.retry(); }

    /** Số sự cố đang mở (OPEN + IN_PROGRESS) của mình, cho thẻ ở trang chính. */
    public LiveData<Integer> getOpenIssueCount() { return openIssueCount; }

    /**
     * Kiểm tra trước khi mở form: null nếu được gửi, ngược lại là thông báo lỗi. Giới hạn 5 sự cố mở và
     * 60 giây chỉ là giới hạn phía ứng dụng (xem CHANGES.md); Rules chỉ chặn người không có hợp đồng ACTIVE.
     */
    public String checkCanSubmitIssue() {
        if (activeContract.getValue() == null) {
            return getApplication().getString(R.string.issue_err_no_contract);
        }
        List<Issue> list = myIssues.getValue();
        if (list == null) {
            return getApplication().getString(R.string.issue_err_not_loaded);
        }
        IssueLogic.SubmitCheck check = IssueLogic.checkSubmit(IssueLogic.countOpen(list),
                lastIssueSubmitMs, System.currentTimeMillis());
        switch (check) {
            case TOO_MANY_OPEN:
                return getApplication().getString(R.string.issue_err_too_many_open, IssueLogic.MAX_OPEN);
            case COOLDOWN:
                return getApplication().getString(R.string.issue_err_cooldown,
                        IssueLogic.cooldownRemainingSeconds(lastIssueSubmitMs, System.currentTimeMillis()));
            default:
                return null;
        }
    }

    /** Gửi sự cố mới. Rules kiểm lại: hợp đồng ACTIVE của mình, đúng phòng, đúng bộ trường. */
    public void submitIssue(String rawTitle, String rawDescription, String category, String urgency,
                            UpdateCallback callback) {
        String blocked = checkCanSubmitIssue();
        if (blocked != null) {
            callback.onError(blocked);
            return;
        }
        Contract contract = activeContract.getValue();
        String title = IssueLogic.normalize(rawTitle);
        String description = IssueLogic.normalize(rawDescription);
        IssueLogic.FormError error = IssueLogic.validateForm(title, description, category, urgency);
        if (error != IssueLogic.FormError.NONE) {
            callback.onError(formErrorText(error));
            return;
        }
        UserProfile profile = currentUser.getValue();
        String name = profile != null && profile.getFullName() != null ? profile.getFullName().trim() : "";
        if (name.length() > 100) name = name.substring(0, 100);
        String now = IssueLogic.stampNow();

        Map<String, Object> data = new HashMap<>();
        data.put("roomId", contract.getRoomId() == null ? "" : contract.getRoomId());
        data.put("roomNumber", contract.getRoomNumber() == null ? "" : contract.getRoomNumber());
        data.put("tenantId", uid);
        data.put("tenantName", name);
        data.put("contractId", contract.getId() == null ? "" : contract.getId());
        data.put("title", title);
        data.put("description", description);
        data.put("category", category);
        data.put("urgency", urgency);
        data.put("status", Issue.STATUS_OPEN);
        data.put("adminNote", "");
        data.put("createdAt", now);
        data.put("updatedAt", now);
        data.put("resolvedAt", "");

        long previous = lastIssueSubmitMs;
        lastIssueSubmitMs = System.currentTimeMillis();   // chặn bấm gửi hai lần liên tiếp
        db.collection("issues").add(data)
                .addOnSuccessListener(ref -> callback.onSuccess())
                .addOnFailureListener(e -> {
                    lastIssueSubmitMs = previous;          // gửi không thành thì không phải chờ
                    callback.onError(issueErrorText(e));
                });
    }

    /** Người thuê hủy sự cố khi còn OPEN (kiểm lại bản mới nhất trong transaction; Rules chặn các trạng thái khác). */
    public void cancelIssue(String issueId, UpdateCallback callback) {
        DocumentReference ref = db.collection("issues").document(issueId);
        String now = IssueLogic.stampNow();
        db.runTransaction(tx -> {
                    DocumentSnapshot d = tx.get(ref);
                    if (!d.exists()) {
                        throw new FirebaseFirestoreException(getApplication().getString(R.string.issue_err_gone),
                                FirebaseFirestoreException.Code.NOT_FOUND);
                    }
                    String status = d.getString("status");
                    if (!IssueLogic.canTenantChange(status == null ? "" : status, Issue.STATUS_CANCELLED)) {
                        throw new FirebaseFirestoreException(getApplication().getString(R.string.issue_err_not_open),
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    tx.update(ref, "status", Issue.STATUS_CANCELLED, "updatedAt", now);
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(issueErrorText(e)));
    }

    private String formErrorText(IssueLogic.FormError e) {
        switch (e) {
            case TITLE_EMPTY: return getApplication().getString(R.string.issue_err_title_empty);
            case TITLE_TOO_LONG: return getApplication().getString(R.string.issue_err_title_long, IssueLogic.TITLE_MAX);
            case DESC_EMPTY: return getApplication().getString(R.string.issue_err_desc_empty);
            case DESC_TOO_LONG: return getApplication().getString(R.string.issue_err_desc_long, IssueLogic.DESCRIPTION_MAX);
            default: return getApplication().getString(R.string.issue_err_generic);
        }
    }

    private String issueErrorText(Exception e) {
        if (e instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
            if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                return getApplication().getString(R.string.issue_err_denied);
            }
            if (code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                return getApplication().getString(R.string.err_network);
            }
            if ((code == FirebaseFirestoreException.Code.NOT_FOUND
                    || code == FirebaseFirestoreException.Code.FAILED_PRECONDITION) && e.getMessage() != null) {
                return e.getMessage();
            }
        }
        return getApplication().getString(R.string.issue_err_generic);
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
