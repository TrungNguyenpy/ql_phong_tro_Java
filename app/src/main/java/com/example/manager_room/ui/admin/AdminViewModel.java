package com.example.manager_room.ui.admin;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.example.manager_room.R;
import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.Issue;
import com.example.manager_room.data.entity.MeterReading;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.ContractRepository;
import com.example.manager_room.data.repository.FirestoreListLiveData;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.data.repository.Sorters;
import com.example.manager_room.util.BulkInvoicePlanner;
import com.example.manager_room.util.InvoiceCalculator;
import com.example.manager_room.util.IssueLogic;
import com.example.manager_room.util.MeterUsage;
import com.example.manager_room.util.ReminderMessageBuilder;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.Query;
import com.google.firebase.firestore.QuerySnapshot;
import com.google.firebase.firestore.WriteBatch;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class AdminViewModel extends AndroidViewModel {
    private final FirebaseFirestore db = FirebaseFirestore.getInstance();
    private final FirestoreListLiveData<RentalRoom> rooms;
    private final FirestoreListLiveData<Invoice> invoices;
    private final FirestoreListLiveData<UserProfile> tenants;
    private final LiveData<List<Contract>> activeContracts;
    // Sự cố (6C-2): mỗi trạng thái một listener điều kiện bằng nhau; khóa "ALL" = cả collection
    private final Map<String, FirestoreListLiveData<Issue>> issueLists = new HashMap<>();

    public interface ActionCallback {
        void onSuccess();
        void onError(String error);
    }

    public interface SaveCallback {
        void onSuccess(String message);
        void onError(String error);
    }

    public interface TenantDetailsCallback {
        void onLoaded(UserProfile tenant, Contract contract);
        void onError(String error);
    }

    public interface ContractsCallback {
        void onLoaded(List<Contract> contracts);
        void onError(String error);
    }

    public static class DeleteInfo {
        public int contractCount;
        public int invoiceCount;
    }

    public interface DeleteInfoCallback {
        void onLoaded(DeleteInfo info);
        void onError(String error);
    }

    // base64 = null nghĩa là phòng chưa có ảnh
    public interface ImageCallback {
        void onLoaded(String base64);
        void onError(String error);
    }

    public AdminViewModel(@NonNull Application application) {
        super(application);
        rooms = new FirestoreListLiveData<RentalRoom>(db.collection("rooms"),
                d -> d.toObject(RentalRoom.class), Sorters.ROOMS_BY_NUMBER);
        invoices = new FirestoreListLiveData<Invoice>(db.collection("invoices"),
                d -> d.toObject(Invoice.class), Sorters.INVOICES_NEWEST_FIRST);
        tenants = new FirestoreListLiveData<UserProfile>(db.collection("users").whereEqualTo("role", "USER"),
                UserProfile::fromDoc, (a, b) -> a.getFullName().compareToIgnoreCase(b.getFullName()));
        activeContracts = new FirestoreListLiveData<Contract>(
                db.collection("contracts").whereEqualTo("status", "ACTIVE"),
                d -> d.toObject(Contract.class), null);
    }

    // ---------- Truy vấn LiveData ----------
    public LiveData<List<RentalRoom>> getAllRooms() { return rooms; }

    public LiveData<LoadState> getRoomsState() { return rooms.getState(); }

    public void retryRooms() { rooms.retry(); }

    public LiveData<LoadState> getInvoicesState() { return invoices.getState(); }

    public void retryInvoices() { invoices.retry(); }

    public LiveData<List<Invoice>> getAllInvoices() { return invoices; }

    public LiveData<List<UserProfile>> getAllTenants() { return tenants; }

    public LiveData<LoadState> getTenantsState() { return tenants.getState(); }

    public void retryTenants() { tenants.retry(); }

    public LiveData<List<Contract>> getActiveContracts() { return activeContracts; }

    // ---------- Phòng ----------
    public void addRoom(String roomNumber, double price, double area, ActionCallback callback) {
        String number = roomNumber.trim();
        DocumentReference lockRef = db.collection("roomNumbers").document(lockKey(number));
        DocumentReference roomRef = db.collection("rooms").document();

        db.runTransaction(tx -> {
                    if (tx.get(lockRef).exists()) {
                        throw new FirebaseFirestoreException("Số phòng đã tồn tại!",
                                FirebaseFirestoreException.Code.ALREADY_EXISTS);
                    }
                    tx.set(lockRef, Collections.singletonMap("roomId", roomRef.getId()));
                    tx.set(roomRef, new RentalRoom(number, price, area, "AVAILABLE", ""));
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    public void updateRoom(String roomId, String roomNumber, double price, double area, ActionCallback callback) {
        String number = roomNumber.trim();
        DocumentReference roomRef = db.collection("rooms").document(roomId);
        DocumentReference newLock = db.collection("roomNumbers").document(lockKey(number));

        db.runTransaction(tx -> {
            DocumentSnapshot roomDoc = tx.get(roomRef);
            if (!roomDoc.exists()) {
                throw new FirebaseFirestoreException("Không tìm thấy phòng!",
                        FirebaseFirestoreException.Code.NOT_FOUND);
            }
            String oldNumber = roomDoc.getString("roomNumber");
            boolean changed = oldNumber == null || !lockKey(oldNumber).equals(lockKey(number));
            if (changed) {
                if (tx.get(newLock).exists()) {
                    throw new FirebaseFirestoreException("Số phòng đã tồn tại!",
                            FirebaseFirestoreException.Code.ALREADY_EXISTS);
                }
                if (oldNumber != null) {
                    tx.delete(db.collection("roomNumbers").document(lockKey(oldNumber)));
                }
                tx.set(newLock, Collections.singletonMap("roomId", roomId));
            }
            Map<String, Object> updates = new HashMap<>();
            updates.put("roomNumber", number);
            updates.put("price", price);
            updates.put("area", area);
            tx.update(roomRef, updates);
            return null;
        }).addOnSuccessListener(v -> {
            syncRoomNumber(roomId, number);
            callback.onSuccess();
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Cập nhật bản sao số phòng trong hợp đồng và hóa đơn
    private void syncRoomNumber(String roomId, String number) {
        for (String collection : new String[]{"contracts", "invoices", "issues"}) {
            db.collection(collection).whereEqualTo("roomId", roomId).get().addOnSuccessListener(snap -> {
                WriteBatch batch = db.batch();
                for (DocumentSnapshot d : snap.getDocuments()) {
                    batch.update(d.getReference(), "roomNumber", number);
                }
                batch.commit();
            });
        }
    }

    // ---------- Hợp đồng ----------
    public void createContract(String roomId, String roomNumber, UserProfile tenant, String startDate,
                               String endDate, double rentalPrice, double deposit, String terms,
                               ActionCallback callback) {
        // Kiểm tra lại trên máy chủ: một người thuê chỉ có một hợp đồng đang hiệu lực
        db.collection("contracts")
                .whereEqualTo("tenantId", tenant.getUid())
                .whereEqualTo("status", "ACTIVE")
                .limit(1).get().addOnSuccessListener(snap -> {
                    if (!snap.isEmpty()) {
                        callback.onError("Người thuê này đã có hợp đồng đang hiệu lực!");
                        return;
                    }
                    createContractTx(roomId, roomNumber, tenant, startDate, endDate,
                            rentalPrice, deposit, terms, callback);
                }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    private void createContractTx(String roomId, String roomNumber, UserProfile tenant, String startDate,
                                  String endDate, double rentalPrice, double deposit, String terms,
                                  ActionCallback callback) {
        DocumentReference roomRef = db.collection("rooms").document(roomId);
        DocumentReference contractRef = db.collection("contracts").document();

        db.runTransaction(tx -> {
                    DocumentSnapshot room = tx.get(roomRef);
                    if (!room.exists() || !"AVAILABLE".equals(room.getString("status"))) {
                        throw new FirebaseFirestoreException("Phòng này không còn trống!",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    Contract c = new Contract();
                    c.setRoomId(roomId);
                    c.setRoomNumber(roomNumber);
                    c.setTenantId(tenant.getUid());
                    c.setTenantName(tenant.getFullName());
                    c.setStartDate(startDate);
                    c.setEndDate(endDate);
                    c.setRentalPrice(rentalPrice);
                    c.setDeposit(deposit);
                    c.setTerms(terms);
                    c.setStatus("ACTIVE");
                    tx.set(contractRef, c);
                    tx.update(roomRef, "status", "RENTED");
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Trả phòng / chấm dứt hợp đồng ----------
    public static class MoveOutInfo {
        public boolean hasCurrentReading;   // đã ghi điện nước kỳ hiện tại (tháng/năm hôm nay)
        public boolean hasCurrentInvoice;   // đã có hóa đơn kỳ hiện tại của hợp đồng
        public int unpaidCount;
        public double unpaidTotal;
        public List<String> unpaidInvoiceIds = new ArrayList<>();   // để trừ vào cọc khi quyết toán
    }

    public interface MoveOutInfoCallback {
        void onLoaded(MoveOutInfo info);
        void onError(String error);
    }

    public void loadMoveOutInfo(String roomId, String contractId, MoveOutInfoCallback callback) {
        Calendar cal = Calendar.getInstance();
        final int month = cal.get(Calendar.MONTH) + 1;
        final int year = cal.get(Calendar.YEAR);
        db.collection("meterReadings").whereEqualTo("roomId", roomId).get().addOnSuccessListener(rs -> {
            MoveOutInfo info = new MoveOutInfo();
            for (DocumentSnapshot d : rs.getDocuments()) {
                MeterReading r = d.toObject(MeterReading.class);
                if (r != null && r.getMonth() == month && r.getYear() == year) info.hasCurrentReading = true;
            }
            db.collection("invoices").whereEqualTo("contractId", contractId).get().addOnSuccessListener(is -> {
                for (DocumentSnapshot d : is.getDocuments()) {
                    Invoice inv = d.toObject(Invoice.class);
                    if (inv == null) continue;
                    if (inv.getMonth() == month && inv.getYear() == year) info.hasCurrentInvoice = true;
                    long owed = InvoiceCalculator.remaining(inv);   // còn nợ (đã trừ phần thu một phần)
                    if (owed > 0) {
                        info.unpaidCount++;
                        info.unpaidTotal += owed;
                        info.unpaidInvoiceIds.add(d.getId());
                    }
                }
                callback.onLoaded(info);
            }).addOnFailureListener(e -> callback.onError(errorText(e)));
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Trả phòng không quyết toán thêm (giữ để tương thích): khấu trừ 0, không ghi chú, không trừ hóa đơn
    public void terminateContract(String roomId, String contractId, ActionCallback callback) {
        terminateContract(roomId, contractId, 0, "", false, null, callback);
    }

    // Trả phòng + quyết toán cọc trong MỘT transaction (Phần 3B):
    //  - hợp đồng ACTIVE -> EXPIRED (hôm nay >= endDate) hoặc TERMINATED (trả phòng trước hạn),
    //    ghi endedAt, depositRefund = cọc - (hóa đơn chưa thu đã trừ vào cọc) - khấu trừ khác,
    //    deductions, settlementNote;
    //  - nếu applyUnpaidToDeposit: các hóa đơn chưa thu trong unpaidInvoiceIds (thuộc hợp đồng này) được đánh dấu đã thu;
    //  - phòng RENTED -> AVAILABLE.
    public void terminateContract(String roomId, String contractId, double deductions, String note,
                                  boolean applyUnpaidToDeposit, List<String> unpaidInvoiceIds,
                                  ActionCallback callback) {
        DocumentReference roomRef = db.collection("rooms").document(roomId);
        DocumentReference contractRef = db.collection("contracts").document(contractId);
        final String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
        final String cleanNote = note == null ? "" : note.trim();

        db.runTransaction(tx -> {
                    // Mọi lần đọc phải đứng trước các lần ghi
                    DocumentSnapshot contract = tx.get(contractRef);
                    DocumentSnapshot room = tx.get(roomRef);
                    if (!contract.exists() || !"ACTIVE".equals(contract.getString("status"))) {
                        throw new FirebaseFirestoreException("Hợp đồng không còn hiệu lực!",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (!room.exists()) {
                        throw new FirebaseFirestoreException("Không tìm thấy phòng!",
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    double deposit = contract.getDouble("deposit") == null ? 0 : contract.getDouble("deposit");

                    double applied = 0;
                    List<DocumentReference> toPay = new ArrayList<>();
                    List<Long> toPayTotals = new ArrayList<>();
                    if (applyUnpaidToDeposit && unpaidInvoiceIds != null) {
                        for (String id : unpaidInvoiceIds) {
                            DocumentReference ref = db.collection("invoices").document(id);
                            DocumentSnapshot inv = tx.get(ref);
                            if (inv.exists() && !Boolean.TRUE.equals(inv.getBoolean("paid"))
                                    && contractId.equals(inv.getString("contractId"))) {
                                Double total = inv.getDouble("totalAmount");
                                Double paidAmt = inv.getDouble("paidAmount");
                                double tt = total == null ? 0 : total;
                                // Trừ vào cọc theo số CÒN NỢ (đã trừ phần người thuê thu một phần)
                                long owed = InvoiceCalculator.remaining(false, paidAmt == null ? 0 : paidAmt, tt);
                                if (owed > 0) {
                                    applied += owed;
                                    toPay.add(ref);
                                    toPayTotals.add(InvoiceCalculator.total(tt));
                                }
                            }
                        }
                    }

                    String endDate = contract.getString("endDate");
                    boolean reachedEnd = endDate != null && !endDate.isEmpty() && today.compareTo(endDate) >= 0;

                    Map<String, Object> updates = new HashMap<>();
                    updates.put("status", reachedEnd ? "EXPIRED" : "TERMINATED");
                    updates.put("endedAt", today);
                    updates.put("deductions", deductions);
                    updates.put("depositRefund", deposit - applied - deductions);
                    updates.put("settlementNote", cleanNote);
                    tx.update(contractRef, updates);
                    for (int i = 0; i < toPay.size(); i++) {
                        // Đã thu đủ bằng khoản trừ cọc: ghi hình thức DEPOSIT (không hoàn tác được)
                        tx.update(toPay.get(i), "paid", true,
                                "paidAmount", toPayTotals.get(i),
                                "paidAt", today,
                                "payMethod", InvoiceCalculator.METHOD_DEPOSIT);
                    }
                    tx.update(roomRef, "status", "AVAILABLE");
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Gia hạn hợp đồng (Phần 3B) ----------
    // Gia hạn ngay trên hợp đồng ACTIVE: đổi endDate (phải sau endDate hiện tại), cập nhật giá thuê, renewCount + 1
    public void renewContract(String contractId, String newEndDate, double newPrice, ActionCallback callback) {
        DocumentReference contractRef = db.collection("contracts").document(contractId);
        db.runTransaction(tx -> {
                    DocumentSnapshot contract = tx.get(contractRef);
                    if (!contract.exists() || !"ACTIVE".equals(contract.getString("status"))) {
                        throw new FirebaseFirestoreException(str(R.string.rn_err_not_active),
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    String oldEnd = contract.getString("endDate");
                    if (oldEnd != null && !oldEnd.isEmpty() && newEndDate.compareTo(oldEnd) <= 0) {
                        throw new FirebaseFirestoreException(str(R.string.rn_err_not_after_stored),
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    Long count = contract.getLong("renewCount");
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("endDate", newEndDate);
                    updates.put("rentalPrice", newPrice);
                    updates.put("renewCount", (count == null ? 0 : count) + 1);
                    tx.update(contractRef, updates);
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Lịch sử thuê của một người (mới nhất trước); chỉ truy vấn điều kiện bằng nhau, sắp xếp trong Java
    public void loadContractsByTenant(String tenantId, ContractsCallback callback) {
        db.collection("contracts").whereEqualTo("tenantId", tenantId).get().addOnSuccessListener(snap -> {
            List<Contract> list = new ArrayList<>();
            for (DocumentSnapshot d : snap.getDocuments()) {
                Contract c = d.toObject(Contract.class);
                if (c != null) list.add(c);
            }
            Collections.sort(list, (a, b) -> safe(b.getStartDate()).compareTo(safe(a.getStartDate())));
            callback.onLoaded(list);
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    public void getTenantDetailsByRoom(String roomId, TenantDetailsCallback callback) {
        ContractRepository.loadByRoom(roomId, null, new ContractRepository.LoadCallback() {
            @Override
            public void onLoaded(Contract contract, RentalRoom room, UserProfile tenant) {
                callback.onLoaded(tenant, contract);
            }

            @Override
            public void onError(String message) {
                callback.onError(message);
            }
        });
    }

    // ---------- Điện nước ----------
    // Ngữ cảnh của một kỳ (tháng/năm) trong chuỗi chỉ số của phòng
    public static class MeterContext {
        public boolean hasPrev, hasExisting, hasNext;
        public int oldElectricity, oldWater;             // số cũ áp dụng cho kỳ đang chọn
        public int existingNewElectricity, existingNewWater;
        public int nextOldElectricity, nextOldWater;     // số cũ của kỳ liền sau
        public MeterReading existing;
    }

    public interface MeterContextCallback {
        void onLoaded(MeterContext ctx);
        void onError(String error);
    }

    public void loadMeterContext(String roomId, int month, int year, MeterContextCallback callback) {
        db.collection("meterReadings").whereEqualTo("roomId", roomId).get()
                .addOnSuccessListener(snap -> callback.onLoaded(buildMeterContext(snap, month, year)))
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    private static MeterContext buildMeterContext(QuerySnapshot readings, int month, int year) {
        int key = year * 100 + month;
        MeterReading prev = null, next = null, existing = null;
        for (DocumentSnapshot d : readings.getDocuments()) {
            MeterReading r = d.toObject(MeterReading.class);
            if (r == null) continue;
            int k = r.getYear() * 100 + r.getMonth();
            if (k == key) {
                existing = r;
            } else if (k < key) {
                if (prev == null || k > prev.getYear() * 100 + prev.getMonth()) prev = r;
            } else {
                if (next == null || k < next.getYear() * 100 + next.getMonth()) next = r;
            }
        }
        MeterContext c = new MeterContext();
        c.existing = existing;
        c.hasExisting = existing != null;
        c.hasPrev = prev != null;
        if (prev != null) {
            c.oldElectricity = prev.getNewElectricity();
            c.oldWater = prev.getNewWater();
        } else if (existing != null) {
            c.oldElectricity = existing.getOldElectricity();
            c.oldWater = existing.getOldWater();
        }
        if (existing != null) {
            c.existingNewElectricity = existing.getNewElectricity();
            c.existingNewWater = existing.getNewWater();
        }
        if (next != null) {
            c.hasNext = true;
            c.nextOldElectricity = next.getOldElectricity();
            c.nextOldWater = next.getOldWater();
        }
        return c;
    }

    // initElectricity/initWater chỉ cần khi kỳ đang chọn chưa có kỳ liền trước (lần ghi đầu của phòng)
    public void saveOrUpdateMeterReading(String roomId, int month, int year, int newElectricity,
                                         int newWater, Integer initElectricity, Integer initWater,
                                         SaveCallback callback) {
        Task<QuerySnapshot> readingsTask = db.collection("meterReadings").whereEqualTo("roomId", roomId).get();
        Task<QuerySnapshot> contractTask = activeContractQuery(roomId).get();

        Tasks.whenAllSuccess(readingsTask, contractTask).addOnSuccessListener(results -> {
            QuerySnapshot readings = (QuerySnapshot) results.get(0);
            QuerySnapshot contracts = (QuerySnapshot) results.get(1);
            String currentTenantRaw = contracts.isEmpty() ? "" : contracts.getDocuments().get(0).getString("tenantId");
            final String currentTenant = currentTenantRaw == null ? "" : currentTenantRaw;

            MeterContext c = buildMeterContext(readings, month, year);
            int oldElec = c.oldElectricity;
            int oldWater = c.oldWater;
            if (!c.hasPrev) {
                if (initElectricity == null || initWater == null) {
                    callback.onError(str(R.string.meter_err_need_initial));
                    return;
                }
                oldElec = initElectricity;
                oldWater = initWater;
            }

            if (newElectricity < oldElec) {
                callback.onError(str(R.string.meter_err_elec_below, newElectricity, oldElec));
                return;
            }
            if (newWater < oldWater) {
                callback.onError(str(R.string.meter_err_water_below, newWater, oldWater));
                return;
            }
            if (c.hasNext && newElectricity > c.nextOldElectricity) {
                callback.onError(str(R.string.meter_err_elec_above, newElectricity, c.nextOldElectricity));
                return;
            }
            if (c.hasNext && newWater > c.nextOldWater) {
                callback.onError(str(R.string.meter_err_water_above, newWater, c.nextOldWater));
                return;
            }

            if (c.existing != null) {
                // Giữ nguyên người thuê đã gắn với số liệu cũ, tránh gán kỳ cũ cho người thuê mới
                String oldTid = c.existing.getTenantId();
                String tid = (oldTid != null && !oldTid.isEmpty()) ? oldTid : currentTenant;
                Map<String, Object> updates = new HashMap<>();
                updates.put("oldElectricity", oldElec);
                updates.put("newElectricity", newElectricity);
                updates.put("oldWater", oldWater);
                updates.put("newWater", newWater);
                updates.put("tenantId", tid);
                db.collection("meterReadings").document(c.existing.getId()).update(updates)
                        .addOnSuccessListener(v -> callback.onSuccess(
                                str(R.string.meter_msg_updated, month, year)))
                        .addOnFailureListener(e -> callback.onError(errorText(e)));
            } else {
                db.collection("meterReadings")
                        .add(new MeterReading(roomId, currentTenant, month, year,
                                oldElec, newElectricity, oldWater, newWater))
                        .addOnSuccessListener(ref -> callback.onSuccess(
                                str(R.string.meter_msg_saved, month, year)))
                        .addOnFailureListener(e -> callback.onError(errorText(e)));
            }
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Hóa đơn ----------
    // Lập hóa đơn cho đúng kỳ (month/year) đã chọn, dùng chỉ số điện nước của chính kỳ đó.
    // Tiền tính bằng InvoiceCalculator (làm tròn từng khoản đến đồng). Hóa đơn đã có tiền thu
    // (đã thu đủ hoặc thu một phần) bị khóa: phải hoàn tác thu trước khi lập lại.
    public void createOrUpdateInvoice(String roomId, int month, int year, double electricRate,
                                      double waterRate, double serviceFee, SaveCallback callback) {
        Calendar now = Calendar.getInstance();
        final int periodKey = year * 100 + month;
        if (periodKey > now.get(Calendar.YEAR) * 100 + now.get(Calendar.MONTH) + 1) {
            callback.onError(str(R.string.inv_err_future_period));
            return;
        }
        Task<QuerySnapshot> contractTask = activeContractQuery(roomId).get();
        Task<QuerySnapshot> readingsTask = db.collection("meterReadings").whereEqualTo("roomId", roomId).get();
        Task<DocumentSnapshot> roomTask = db.collection("rooms").document(roomId).get();

        Tasks.whenAllSuccess(contractTask, readingsTask, roomTask).addOnSuccessListener(results -> {
            QuerySnapshot contractSnap = (QuerySnapshot) results.get(0);
            QuerySnapshot readingSnap = (QuerySnapshot) results.get(1);
            RentalRoom room = ((DocumentSnapshot) results.get(2)).toObject(RentalRoom.class);

            if (contractSnap.isEmpty()) {
                callback.onError(str(R.string.inv_err_no_contract));
                return;
            }
            MeterReading latest = readingForPeriod(readingSnap, month, year);
            if (latest == null) {
                callback.onError(str(R.string.inv_err_no_reading, month, year));
                return;
            }
            if (room == null) {
                callback.onError(str(R.string.inv_err_room_missing));
                return;
            }

            final Contract contract = contractSnap.getDocuments().get(0).toObject(Contract.class);
            if (contract == null) {
                callback.onError(str(R.string.inv_err_contract_unreadable));
                return;
            }
            // Kỳ phải nằm sau tháng bắt đầu hợp đồng
            int startKey = periodKeyOf(contract.getStartDate());
            if (startKey > 0 && periodKey < startKey) {
                callback.onError(str(R.string.inv_err_before_contract, month, year, contract.getStartDate()));
                return;
            }
            // Số liệu của kỳ phải thuộc đúng người thuê của hợp đồng này
            String readingTenant = latest.getTenantId();
            if (readingTenant != null && !readingTenant.isEmpty()
                    && !readingTenant.equals(contract.getTenantId())) {
                callback.onError(str(R.string.inv_err_other_tenant, month, year));
                return;
            }
            // Tiền phòng theo giá hợp đồng; hợp đồng lỗi (giá <= 0) thì dùng giá phòng
            final double roomPrice = contract.getRentalPrice() > 0 ? contract.getRentalPrice() : room.getPrice();
            final InvoiceCalculator.Amounts amounts = InvoiceCalculator.compute(roomPrice,
                    MeterUsage.electric(latest), electricRate,
                    MeterUsage.water(latest), waterRate, serviceFee);
            final String createdDate = InvoiceCalculator.today();
            final String readingId = latest.getId();
            final String roomNumber = room.getRoomNumber();

            db.collection("invoices")
                    .whereEqualTo("contractId", contract.getId())
                    .whereEqualTo("month", month)
                    .whereEqualTo("year", year)
                    .limit(1).get().addOnSuccessListener(existing -> {
                        if (!existing.isEmpty()) {
                            DocumentSnapshot oldInvoice = existing.getDocuments().get(0);
                            Double oldPaidAmount = oldInvoice.getDouble("paidAmount");
                            if (Boolean.TRUE.equals(oldInvoice.getBoolean("paid"))
                                    || (oldPaidAmount != null && oldPaidAmount > 0)) {
                                callback.onError(str(R.string.inv_err_has_payment, month, year));
                                return;
                            }
                            Map<String, Object> updates = new HashMap<>();
                            updates.put("meterReadingId", readingId);
                            updates.put("roomNumber", roomNumber);
                            updates.put("roomAmount", (double) amounts.room);
                            updates.put("electricityAmount", (double) amounts.electricity);
                            updates.put("waterAmount", (double) amounts.water);
                            updates.put("serviceAmount", (double) amounts.service);
                            updates.put("totalAmount", (double) amounts.total);
                            updates.put("createdDate", createdDate);
                            existing.getDocuments().get(0).getReference().update(updates)
                                    .addOnSuccessListener(v -> callback.onSuccess(
                                            str(R.string.inv_msg_updated, month, year)))
                                    .addOnFailureListener(e -> callback.onError(errorText(e)));
                        } else {
                            Invoice inv = new Invoice();
                            inv.setContractId(contract.getId());
                            inv.setRoomId(roomId);
                            inv.setRoomNumber(roomNumber);
                            inv.setTenantId(contract.getTenantId());
                            inv.setTenantName(contract.getTenantName());
                            inv.setMeterReadingId(readingId);
                            inv.setMonth(month);
                            inv.setYear(year);
                            inv.setRoomAmount(amounts.room);
                            inv.setElectricityAmount(amounts.electricity);
                            inv.setWaterAmount(amounts.water);
                            inv.setServiceAmount(amounts.service);
                            inv.setTotalAmount(amounts.total);
                            inv.setPaid(false);
                            inv.setPaidAmount(0);
                            inv.setPaidAt("");
                            inv.setPayMethod("");
                            inv.setCreatedDate(createdDate);
                            db.collection("invoices").add(inv)
                                    .addOnSuccessListener(ref -> callback.onSuccess(str(R.string.inv_msg_created)))
                                    .addOnFailureListener(e -> callback.onError(errorText(e)));
                        }
                    }).addOnFailureListener(e -> callback.onError(errorText(e)));
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Tạo hóa đơn hàng loạt theo kỳ (Phần 5B) ----------
    public static class BulkItem {
        public String roomId;
        public String roomNumber;
        public String tenantName = "";
        public BulkInvoicePlanner.Action action;
        public long roomPrice;      // giá thuê dùng để tạm tính (giá hợp đồng; lỗi thì giá phòng)
        public int electricUsage;
        public int waterUsage;
    }

    public interface BulkPlanCallback {
        void onLoaded(List<BulkItem> items);
        void onError(String error);
    }

    public static class BulkResult {
        public int created;
        public int updated;
        public List<String> failures = new ArrayList<>();   // "Phòng X: lý do"
    }

    public interface BulkRunCallback {
        void onProgress(int done, int total);
        void onDone(BulkResult result);
    }

    // Lập kế hoạch: mỗi phòng đang thuê được phân loại bằng BulkInvoicePlanner (cùng thứ tự kiểm tra
    // với createOrUpdateInvoice). Chỉ đọc, không ghi gì. Sắp xếp theo số phòng trong Java.
    public void loadBulkPlan(int month, int year, BulkPlanCallback callback) {
        Task<QuerySnapshot> roomsTask = db.collection("rooms").get();
        Task<QuerySnapshot> contractsTask = db.collection("contracts").whereEqualTo("status", "ACTIVE").get();
        Task<QuerySnapshot> readingsTask = db.collection("meterReadings").get();
        Task<QuerySnapshot> invoicesTask = db.collection("invoices").get();

        Tasks.whenAllSuccess(roomsTask, contractsTask, readingsTask, invoicesTask).addOnSuccessListener(results -> {
            Calendar now = Calendar.getInstance();
            final int nowKey = now.get(Calendar.YEAR) * 100 + now.get(Calendar.MONTH) + 1;

            Map<String, Contract> contractByRoom = new HashMap<>();
            for (DocumentSnapshot d : ((QuerySnapshot) results.get(1)).getDocuments()) {
                Contract c = d.toObject(Contract.class);
                if (c != null && c.getRoomId() != null) contractByRoom.put(c.getRoomId(), c);
            }
            Map<String, MeterReading> readingByRoom = new HashMap<>();
            for (DocumentSnapshot d : ((QuerySnapshot) results.get(2)).getDocuments()) {
                MeterReading r = d.toObject(MeterReading.class);
                if (r != null && r.getMonth() == month && r.getYear() == year && r.getRoomId() != null) {
                    readingByRoom.put(r.getRoomId(), r);
                }
            }
            // contractId -> trạng thái hóa đơn của đúng kỳ (có tiền thu thì ưu tiên)
            Map<String, BulkInvoicePlanner.Existing> existingByContract = new HashMap<>();
            for (DocumentSnapshot d : ((QuerySnapshot) results.get(3)).getDocuments()) {
                Invoice inv = d.toObject(Invoice.class);
                if (inv == null || inv.getContractId() == null
                        || inv.getMonth() != month || inv.getYear() != year) continue;
                boolean hasPayment = inv.isPaid() || InvoiceCalculator.collected(inv) > 0;
                BulkInvoicePlanner.Existing prev = existingByContract.get(inv.getContractId());
                if (hasPayment || prev == null) {
                    existingByContract.put(inv.getContractId(), hasPayment
                            ? BulkInvoicePlanner.Existing.HAS_PAYMENT : BulkInvoicePlanner.Existing.UNPAID);
                }
            }

            List<RentalRoom> roomList = new ArrayList<>();
            for (DocumentSnapshot d : ((QuerySnapshot) results.get(0)).getDocuments()) {
                RentalRoom r = d.toObject(RentalRoom.class);
                if (r != null && "RENTED".equals(r.getStatus())) roomList.add(r);
            }
            Collections.sort(roomList, Sorters.ROOMS_BY_NUMBER);

            List<BulkItem> items = new ArrayList<>();
            for (RentalRoom room : roomList) {
                Contract c = contractByRoom.get(room.getId());
                MeterReading reading = readingByRoom.get(room.getId());
                BulkInvoicePlanner.Existing existing = c == null ? BulkInvoicePlanner.Existing.NONE
                        : existingByContract.getOrDefault(c.getId(), BulkInvoicePlanner.Existing.NONE);
                BulkItem item = new BulkItem();
                item.roomId = room.getId();
                item.roomNumber = room.getRoomNumber();
                item.tenantName = c == null ? "" : safe(c.getTenantName());
                item.action = BulkInvoicePlanner.decide(month, year, nowKey,
                        c != null, c == null ? "" : c.getStartDate(), c == null ? "" : c.getTenantId(),
                        reading != null, reading == null ? "" : reading.getTenantId(), existing);
                if (c != null) {
                    item.roomPrice = Math.round(c.getRentalPrice() > 0 ? c.getRentalPrice() : room.getPrice());
                }
                if (reading != null) {
                    item.electricUsage = MeterUsage.electric(reading);
                    item.waterUsage = MeterUsage.water(reading);
                }
                items.add(item);
            }
            callback.onLoaded(items);
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Ghi lần lượt từng phòng (KHÔNG dùng batch: mỗi hóa đơn mới tốn thêm lượt kiểm tra hợp đồng trong
    // Security Rules, batch bị giới hạn 20 lượt). Mỗi phòng đi qua createOrUpdateInvoice nên mọi kiểm tra
    // (kỳ, hợp đồng, số liệu, khóa hóa đơn đã thu) giữ nguyên. Chạy lại không tạo trùng.
    public void createInvoicesBulk(List<BulkItem> items, int month, int year, double electricRate,
                                   double waterRate, double serviceFee, BulkRunCallback callback) {
        List<BulkItem> todo = new ArrayList<>();
        for (BulkItem it : items) {
            if (BulkInvoicePlanner.writes(it.action)) todo.add(it);
        }
        BulkResult result = new BulkResult();
        runBulkStep(todo, 0, month, year, electricRate, waterRate, serviceFee, result, callback);
    }

    private void runBulkStep(List<BulkItem> todo, int index, int month, int year, double electricRate,
                             double waterRate, double serviceFee, BulkResult result, BulkRunCallback callback) {
        callback.onProgress(index, todo.size());
        if (index >= todo.size()) {
            callback.onDone(result);
            return;
        }
        BulkItem item = todo.get(index);
        createOrUpdateInvoice(item.roomId, month, year, electricRate, waterRate, serviceFee, new SaveCallback() {
            @Override
            public void onSuccess(String message) {
                if (item.action == BulkInvoicePlanner.Action.UPDATE) result.updated++;
                else result.created++;
                runBulkStep(todo, index + 1, month, year, electricRate, waterRate, serviceFee, result, callback);
            }

            @Override
            public void onError(String error) {
                result.failures.add(str(R.string.bulk_failure_line, item.roomNumber, error));
                runBulkStep(todo, index + 1, month, year, electricRate, waterRate, serviceFee, result, callback);
            }
        });
    }

    // Hóa đơn đã có tiền thu không được xóa (Rules chặn thêm ở máy chủ): hoàn tác thu trước
    public void deleteInvoice(Invoice invoice, ActionCallback callback) {
        if (InvoiceCalculator.collected(invoice) > 0) {
            callback.onError(str(R.string.inv_err_delete_paid));
            return;
        }
        db.collection("invoices").document(invoice.getId()).delete()
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Ghi nhận một khoản thu (tiền mặt hoặc chuyển khoản) vào hóa đơn, trong một transaction để không
    // ghi đè trạng thái cũ. amount: đồng, 1..số còn nợ. paidAt: "yyyy-MM-dd". Thu đủ thì paid = true.
    public void recordPayment(String invoiceId, long amount, String paidAt, String method,
                              ActionCallback callback) {
        if (!InvoiceCalculator.METHOD_CASH.equals(method) && !InvoiceCalculator.METHOD_TRANSFER.equals(method)) {
            callback.onError(str(R.string.inv_err_pay_method));
            return;
        }
        if (paidAt == null || !paidAt.matches("\\d{4}-\\d{2}-\\d{2}")) {
            callback.onError(str(R.string.inv_err_pay_date));
            return;
        }
        DocumentReference ref = db.collection("invoices").document(invoiceId);
        db.runTransaction(tx -> {
                    DocumentSnapshot d = tx.get(ref);
                    if (!d.exists()) {
                        throw new FirebaseFirestoreException(str(R.string.inv_err_gone),
                                FirebaseFirestoreException.Code.NOT_FOUND);
                    }
                    boolean paid = Boolean.TRUE.equals(d.getBoolean("paid"));
                    Double paidAmt = d.getDouble("paidAmount");
                    Double total = d.getDouble("totalAmount");
                    double pa = paidAmt == null ? 0 : paidAmt;
                    double tt = total == null ? 0 : total;
                    InvoiceCalculator.Payment p = InvoiceCalculator.applyPayment(paid, pa, tt, amount);
                    if (!p.ok()) {
                        String msg;
                        switch (p.error) {
                            case ALREADY_PAID:
                                msg = str(R.string.inv_err_pay_already);
                                break;
                            case NOT_POSITIVE:
                                msg = str(R.string.inv_err_pay_nonpositive);
                                break;
                            default:
                                msg = str(R.string.inv_err_pay_exceeds,
                                        moneyText(InvoiceCalculator.remaining(paid, pa, tt)));
                        }
                        throw new FirebaseFirestoreException(msg,
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("paid", p.fullyPaid);
                    updates.put("paidAmount", p.newPaidAmount);
                    updates.put("paidAt", paidAt);
                    updates.put("payMethod", method);
                    // Đã ghi nhận tiền thu thì báo chuyển khoản của người thuê coi như đã được xử lý
                    updates.put("transferReportedAt", "");
                    updates.put("transferNote", "");
                    tx.update(ref, updates);
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Báo chuyển khoản / nhắc thu tiền (Phần 6A) ----------
    // Chủ trọ xóa báo chuyển khoản của người thuê (báo nhầm, chưa thấy tiền về...). Không đổi tiền.
    public void clearTransferReport(String invoiceId, ActionCallback callback) {
        Map<String, Object> updates = new HashMap<>();
        updates.put("transferReportedAt", "");
        updates.put("transferNote", "");
        db.collection("invoices").document(invoiceId).update(updates)
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    public interface PhoneCallback {
        /** phone là chuỗi rỗng nếu người thuê chưa có SĐT hợp lệ. */
        void onLoaded(String phone);
        void onError(String error);
    }

    // Đọc SĐT người thuê (1 lượt đọc khi bấm "Nhắc thu tiền"). Lỗi quyền/mạng -> onError, hộp thoại
    // vẫn mở được và chỉ còn nút Chia sẻ.
    public void loadTenantPhone(String tenantId, PhoneCallback callback) {
        if (tenantId == null || tenantId.isEmpty()) {
            callback.onLoaded("");
            return;
        }
        db.collection("users").document(tenantId).get()
                .addOnSuccessListener(d -> callback.onLoaded(
                        ReminderMessageBuilder.cleanPhone(d.exists() ? d.getString("phone") : "")))
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Sự cố / yêu cầu sửa chữa (Phần 6C-2) ----------
    /** status = null: toàn bộ sự cố. Mỗi trạng thái một listener, dùng lại giữa các lần gọi. */
    public FirestoreListLiveData<Issue> getIssues(String status) {
        String key = status == null ? "ALL" : status;
        FirestoreListLiveData<Issue> live = issueLists.get(key);
        if (live == null) {
            com.google.firebase.firestore.Query q = db.collection("issues");
            if (status != null) q = q.whereEqualTo("status", status);
            live = new FirestoreListLiveData<Issue>(q, d -> d.toObject(Issue.class), Sorters.ISSUES_NEWEST_FIRST);
            issueLists.put(key, live);
        }
        return live;
    }

    /** Sự cố mới (OPEN): đếm ở Tổng quan và chip "Mới". */
    public LiveData<List<Issue>> getOpenIssues() { return getIssues(Issue.STATUS_OPEN); }

    /**
     * Chủ trọ đổi trạng thái và/hoặc ghi phản hồi. Kiểm lại bản mới nhất trong transaction (người thuê có thể
     * vừa hủy); Rules chặn thêm ở máy chủ. resolvedAt: có giá trị khi DONE/REJECTED, giữ mốc cũ nếu không đổi.
     */
    public void updateIssue(String issueId, String newStatus, String rawNote, ActionCallback callback) {
        String note = IssueLogic.normalize(rawNote);
        if (!IssueLogic.isValidNote(note)) {
            callback.onError(getApplication().getString(R.string.issue_err_note_long, IssueLogic.NOTE_MAX));
            return;
        }
        DocumentReference ref = db.collection("issues").document(issueId);
        String now = IssueLogic.stampNow();
        db.runTransaction(tx -> {
            DocumentSnapshot d = tx.get(ref);
            if (!d.exists()) {
                throw new FirebaseFirestoreException(getApplication().getString(R.string.issue_err_gone),
                        FirebaseFirestoreException.Code.NOT_FOUND);
            }
            String before = d.getString("status") == null ? "" : d.getString("status");
            if (!IssueLogic.canAdminChange(before, newStatus)) {
                throw new FirebaseFirestoreException(getApplication().getString(
                        Issue.STATUS_CANCELLED.equals(before) ? R.string.issue_err_admin_cancelled
                                : R.string.issue_err_admin_transition),
                        FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            String oldNote = d.getString("adminNote") == null ? "" : d.getString("adminNote");
            String oldResolved = d.getString("resolvedAt") == null ? "" : d.getString("resolvedAt");
            if (before.equals(newStatus) && oldNote.equals(note)) return null;   // không có gì đổi
            String resolved = !IssueLogic.needsResolvedAt(newStatus) ? ""
                    : (before.equals(newStatus) && IssueLogic.isValidStamp(oldResolved) ? oldResolved : now);
            tx.update(ref, "status", newStatus, "adminNote", note, "updatedAt", now, "resolvedAt", resolved);
            return null;
        }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(issueErrorText(e)));
    }

    /** Chỉ xóa sự cố đã đóng (Rules chặn thêm). */
    public void deleteIssue(String issueId, ActionCallback callback) {
        DocumentReference ref = db.collection("issues").document(issueId);
        db.runTransaction(tx -> {
            DocumentSnapshot d = tx.get(ref);
            if (!d.exists()) return null;   // đã bị xóa: coi như xong
            if (!IssueLogic.isClosedStatus(d.getString("status"))) {
                throw new FirebaseFirestoreException(getApplication().getString(R.string.issue_err_delete_open),
                        FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }
            tx.delete(ref);
            return null;
        }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(issueErrorText(e)));
    }

    private String issueErrorText(Exception e) {
        if (e instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
            if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                return getApplication().getString(R.string.state_error_permission);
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

    // Hoàn tác thu: đưa hóa đơn về chưa thu (paid false, paidAmount 0, xóa ngày và hình thức).
    // Không hoàn tác được khoản trừ vào cọc khi trả phòng (Rules chặn thêm ở máy chủ).
    public void undoPayment(String invoiceId, ActionCallback callback) {
        DocumentReference ref = db.collection("invoices").document(invoiceId);
        db.runTransaction(tx -> {
                    DocumentSnapshot d = tx.get(ref);
                    if (!d.exists()) {
                        throw new FirebaseFirestoreException(str(R.string.inv_err_gone),
                                FirebaseFirestoreException.Code.NOT_FOUND);
                    }
                    boolean paid = Boolean.TRUE.equals(d.getBoolean("paid"));
                    Double paidAmt = d.getDouble("paidAmount");
                    Double total = d.getDouble("totalAmount");
                    String method = d.getString("payMethod");
                    if (InvoiceCalculator.METHOD_DEPOSIT.equals(method)) {
                        throw new FirebaseFirestoreException(str(R.string.inv_err_undo_deposit),
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (InvoiceCalculator.collected(paid, paidAmt == null ? 0 : paidAmt,
                            total == null ? 0 : total) <= 0) {
                        throw new FirebaseFirestoreException(str(R.string.inv_err_undo_nothing),
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    Map<String, Object> updates = new HashMap<>();
                    updates.put("paid", false);
                    updates.put("paidAmount", 0L);
                    updates.put("paidAt", "");
                    updates.put("payMethod", "");
                    tx.update(ref, updates);
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Bảo trì / xóa phòng (Phần 3A) ----------
    // AVAILABLE <-> MAINTENANCE trong transaction. Phòng đang thuê phải trả phòng trước.
    public void setMaintenance(String roomId, boolean maintenance, ActionCallback callback) {
        DocumentReference roomRef = db.collection("rooms").document(roomId);
        db.runTransaction(tx -> {
                    DocumentSnapshot room = tx.get(roomRef);
                    if (!room.exists()) {
                        throw new FirebaseFirestoreException(str(R.string.rd_err_room_gone),
                                FirebaseFirestoreException.Code.NOT_FOUND);
                    }
                    String status = room.getString("status");
                    if (maintenance && !"AVAILABLE".equals(status)) {
                        throw new FirebaseFirestoreException(str(R.string.rd_err_maint_on_state),
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    if (!maintenance && !"MAINTENANCE".equals(status)) {
                        throw new FirebaseFirestoreException(str(R.string.rd_err_maint_off_state),
                                FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                    }
                    tx.update(roomRef, "status", maintenance ? "MAINTENANCE" : "AVAILABLE");
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Số hợp đồng và hóa đơn của phòng, để báo cho Admin biết lịch sử nào còn lại sau khi xóa phòng
    public void loadDeleteInfo(String roomId, DeleteInfoCallback callback) {
        Task<QuerySnapshot> contractsTask = db.collection("contracts").whereEqualTo("roomId", roomId).get();
        Task<QuerySnapshot> invoicesTask = db.collection("invoices").whereEqualTo("roomId", roomId).get();
        Tasks.whenAllSuccess(contractsTask, invoicesTask).addOnSuccessListener(results -> {
            DeleteInfo info = new DeleteInfo();
            info.contractCount = ((QuerySnapshot) results.get(0)).size();
            info.invoiceCount = ((QuerySnapshot) results.get(1)).size();
            callback.onLoaded(info);
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Chỉ xóa khi không có hợp đồng ACTIVE. Xóa phòng + khóa số phòng + ảnh trong một transaction.
    // Hợp đồng, hóa đơn, chỉ số điện nước cũ được giữ làm lịch sử (đã có bản sao số phòng).
    public void deleteRoom(String roomId, ActionCallback callback) {
        activeContractQuery(roomId).get().addOnSuccessListener(snap -> {
            if (!snap.isEmpty()) {
                callback.onError(str(R.string.rd_err_delete_rented));
                return;
            }
            DocumentReference roomRef = db.collection("rooms").document(roomId);
            db.runTransaction(tx -> {
                        DocumentSnapshot room = tx.get(roomRef);
                        if (!room.exists()) {
                            throw new FirebaseFirestoreException(str(R.string.rd_err_room_gone),
                                    FirebaseFirestoreException.Code.NOT_FOUND);
                        }
                        if ("RENTED".equals(room.getString("status"))) {
                            throw new FirebaseFirestoreException(str(R.string.rd_err_delete_rented),
                                    FirebaseFirestoreException.Code.FAILED_PRECONDITION);
                        }
                        String number = room.getString("roomNumber");
                        DocumentReference lockRef = number == null ? null
                                : db.collection("roomNumbers").document(lockKey(number));
                        DocumentSnapshot lock = lockRef == null ? null : tx.get(lockRef);

                        if (lock != null && lock.exists() && roomId.equals(lock.getString("roomId"))) {
                            tx.delete(lockRef);
                        }
                        tx.delete(db.collection("roomImages").document(roomId));
                        tx.delete(roomRef);
                        return null;
                    }).addOnSuccessListener(v -> callback.onSuccess())
                    .addOnFailureListener(e -> callback.onError(errorText(e)));
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Lịch sử hợp đồng của phòng (mới nhất trước); chỉ truy vấn điều kiện bằng nhau, sắp xếp trong Java
    public void loadContractsByRoom(String roomId, ContractsCallback callback) {
        db.collection("contracts").whereEqualTo("roomId", roomId).get().addOnSuccessListener(snap -> {
            List<Contract> list = new ArrayList<>();
            for (DocumentSnapshot d : snap.getDocuments()) {
                Contract c = d.toObject(Contract.class);
                if (c != null) list.add(c);
            }
            Collections.sort(list, (a, b) -> safe(b.getStartDate()).compareTo(safe(a.getStartDate())));
            callback.onLoaded(list);
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Ảnh phòng (Phần 3A): roomImages/{roomId} = {data, bytes, updatedAt} ----------
    // Chỉ đọc đúng 1 tài liệu, và chỉ khi mở chi tiết phòng (không nằm trong rooms nên danh sách không tải ảnh)
    public void loadRoomImage(String roomId, ImageCallback callback) {
        db.collection("roomImages").document(roomId).get().addOnSuccessListener(doc ->
                callback.onLoaded(doc.exists() ? doc.getString("data") : null)
        ).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // base64 phải có độ dài <= RoomImageUtils.MAX_BASE64_CHARS (Rules chặn thêm ở máy chủ)
    public void saveRoomImage(String roomId, String base64, int jpegBytes, ActionCallback callback) {
        Map<String, Object> data = new HashMap<>();
        data.put("data", base64);
        data.put("bytes", (long) jpegBytes);
        data.put("updatedAt", System.currentTimeMillis());
        db.collection("roomImages").document(roomId).set(data)
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    public void deleteRoomImage(String roomId, ActionCallback callback) {
        db.collection("roomImages").document(roomId).delete()
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Tiện ích ----------
    private Query activeContractQuery(String roomId) {
        return db.collection("contracts").whereEqualTo("roomId", roomId)
                .whereEqualTo("status", "ACTIVE").limit(1);
    }

    // Chỉ số điện nước của đúng kỳ (null nếu chưa ghi)
    private MeterReading readingForPeriod(QuerySnapshot snap, int month, int year) {
        for (DocumentSnapshot d : snap.getDocuments()) {
            MeterReading r = d.toObject(MeterReading.class);
            if (r != null && r.getMonth() == month && r.getYear() == year) return r;
        }
        return null;
    }

    // "yyyy-MM-dd" -> năm*100 + tháng; 0 nếu sai định dạng
    private static int periodKeyOf(String isoDate) {
        try {
            if (isoDate == null || isoDate.length() < 7) return 0;
            return Integer.parseInt(isoDate.substring(0, 4)) * 100 + Integer.parseInt(isoDate.substring(5, 7));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private String str(int resId) {
        return getApplication().getString(resId);
    }

    private String str(int resId, Object... args) {
        return getApplication().getString(resId, args);
    }

    private static String moneyText(long v) {
        return String.format(new Locale("vi", "VN"), "%,d đ", v);
    }

    private static String safe(String v) {
        return v == null ? "" : v;
    }

    private static String lockKey(String number) {
        return number.trim().toLowerCase(Locale.ROOT).replace("/", "_");
    }

    private static String errorText(Exception e) {
        if (e instanceof FirebaseFirestoreException) {
            FirebaseFirestoreException.Code code = ((FirebaseFirestoreException) e).getCode();
            if (code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                return "Bạn không có quyền thực hiện thao tác này!";
            }
            if (code == FirebaseFirestoreException.Code.UNAVAILABLE) {
                return "Không có kết nối mạng!";
            }
        }
        return e.getMessage() != null ? e.getMessage() : "Đã xảy ra lỗi!";
    }
}