package com.example.manager_room.ui.admin;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.example.manager_room.data.entity.Contract;
import com.example.manager_room.data.entity.Invoice;
import com.example.manager_room.data.entity.MeterReading;
import com.example.manager_room.data.entity.RentalRoom;
import com.example.manager_room.data.model.UserProfile;
import com.example.manager_room.data.repository.ContractRepository;
import com.example.manager_room.data.repository.FirestoreListLiveData;
import com.example.manager_room.data.repository.LoadState;
import com.example.manager_room.data.repository.Sorters;
import com.example.manager_room.util.MeterUsage;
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
    private final LiveData<List<UserProfile>> tenants;
    private final LiveData<List<Contract>> activeContracts;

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
        for (String collection : new String[]{"contracts", "invoices"}) {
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
                    if (!inv.isPaid()) {
                        info.unpaidCount++;
                        info.unpaidTotal += inv.getTotalAmount();
                    }
                }
                callback.onLoaded(info);
            }).addOnFailureListener(e -> callback.onError(errorText(e)));
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // Hợp đồng ACTIVE -> TERMINATED và phòng RENTED -> AVAILABLE trong cùng một transaction
    public void terminateContract(String roomId, String contractId, ActionCallback callback) {
        DocumentReference roomRef = db.collection("rooms").document(roomId);
        DocumentReference contractRef = db.collection("contracts").document(contractId);
        final String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());

        db.runTransaction(tx -> {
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
                    tx.update(contractRef, "status", "TERMINATED", "endedAt", today);
                    tx.update(roomRef, "status", "AVAILABLE");
                    return null;
                }).addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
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
                    callback.onError("Hãy nhập chỉ số điện và nước đầu kỳ!");
                    return;
                }
                oldElec = initElectricity;
                oldWater = initWater;
            }

            if (newElectricity < oldElec) {
                callback.onError("Chỉ số điện mới (" + newElectricity + ") không được nhỏ hơn số cũ (" + oldElec + ")!");
                return;
            }
            if (newWater < oldWater) {
                callback.onError("Chỉ số nước mới (" + newWater + ") không được nhỏ hơn số cũ (" + oldWater + ")!");
                return;
            }
            if (c.hasNext && newElectricity > c.nextOldElectricity) {
                callback.onError("Chỉ số điện mới (" + newElectricity + ") không được lớn hơn số cũ của kỳ sau ("
                        + c.nextOldElectricity + ")!");
                return;
            }
            if (c.hasNext && newWater > c.nextOldWater) {
                callback.onError("Chỉ số nước mới (" + newWater + ") không được lớn hơn số cũ của kỳ sau ("
                        + c.nextOldWater + ")!");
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
                                "Đã cập nhật chỉ số điện nước cho tháng " + month + "/" + year))
                        .addOnFailureListener(e -> callback.onError(errorText(e)));
            } else {
                db.collection("meterReadings")
                        .add(new MeterReading(roomId, currentTenant, month, year,
                                oldElec, newElectricity, oldWater, newWater))
                        .addOnSuccessListener(ref -> callback.onSuccess(
                                "Đã lưu chỉ số điện nước tháng " + month + "/" + year))
                        .addOnFailureListener(e -> callback.onError(errorText(e)));
            }
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Hóa đơn ----------
    // Lập hóa đơn cho đúng kỳ (month/year) đã chọn, dùng chỉ số điện nước của chính kỳ đó
    public void createOrUpdateInvoice(String roomId, int month, int year, double electricRate,
                                      double waterRate, double serviceFee, SaveCallback callback) {
        Calendar now = Calendar.getInstance();
        final int periodKey = year * 100 + month;
        if (periodKey > now.get(Calendar.YEAR) * 100 + now.get(Calendar.MONTH) + 1) {
            callback.onError("Không thể lập hóa đơn cho tháng trong tương lai!");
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
                callback.onError("Phòng này hiện chưa có hợp đồng thuê!");
                return;
            }
            MeterReading latest = readingForPeriod(readingSnap, month, year);
            if (latest == null) {
                callback.onError("Chưa ghi điện nước kỳ " + month + "/" + year
                        + "! Hãy ghi chỉ số ở tab Điện nước trước.");
                return;
            }
            if (room == null) {
                callback.onError("Không tìm thấy phòng!");
                return;
            }

            final Contract contract = contractSnap.getDocuments().get(0).toObject(Contract.class);
            if (contract == null) {
                callback.onError("Không đọc được hợp đồng của phòng!");
                return;
            }
            // Kỳ phải nằm sau tháng bắt đầu hợp đồng
            int startKey = periodKeyOf(contract.getStartDate());
            if (startKey > 0 && periodKey < startKey) {
                callback.onError("Kỳ " + month + "/" + year + " nằm trước ngày bắt đầu hợp đồng hiện tại ("
                        + contract.getStartDate() + ")!");
                return;
            }
            // Số liệu của kỳ phải thuộc đúng người thuê của hợp đồng này
            String readingTenant = latest.getTenantId();
            if (readingTenant != null && !readingTenant.isEmpty()
                    && !readingTenant.equals(contract.getTenantId())) {
                callback.onError("Chỉ số điện nước kỳ " + month + "/" + year
                        + " thuộc người thuê khác, không thể lập hóa đơn cho hợp đồng hiện tại!");
                return;
            }
            // Tiền phòng theo giá hợp đồng; hợp đồng lỗi (giá <= 0) thì dùng giá phòng
            final double roomAmount = contract.getRentalPrice() > 0 ? contract.getRentalPrice() : room.getPrice();
            final double elecAmount = MeterUsage.electric(latest) * electricRate;
            final double waterAmount = MeterUsage.water(latest) * waterRate;
            final double total = roomAmount + elecAmount + waterAmount + serviceFee;
            final String createdDate = new SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(new Date());
            final String readingId = latest.getId();
            final String roomNumber = room.getRoomNumber();

            db.collection("invoices")
                    .whereEqualTo("contractId", contract.getId())
                    .whereEqualTo("month", month)
                    .whereEqualTo("year", year)
                    .limit(1).get().addOnSuccessListener(existing -> {
                        if (!existing.isEmpty()) {
                            DocumentSnapshot oldInvoice = existing.getDocuments().get(0);
                            if (Boolean.TRUE.equals(oldInvoice.getBoolean("paid"))) {
                                callback.onError("Hóa đơn tháng " + month + "/" + year
                                        + " đã thu tiền, không thể tạo lại!");
                                return;
                            }
                            Map<String, Object> updates = new HashMap<>();
                            updates.put("meterReadingId", readingId);
                            updates.put("roomNumber", roomNumber);
                            updates.put("roomAmount", roomAmount);
                            updates.put("electricityAmount", elecAmount);
                            updates.put("waterAmount", waterAmount);
                            updates.put("serviceAmount", serviceFee);
                            updates.put("totalAmount", total);
                            updates.put("createdDate", createdDate);
                            existing.getDocuments().get(0).getReference().update(updates)
                                    .addOnSuccessListener(v -> callback.onSuccess(
                                            "Đã cập nhật lại hóa đơn Tháng " + month + "/" + year))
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
                            inv.setRoomAmount(roomAmount);
                            inv.setElectricityAmount(elecAmount);
                            inv.setWaterAmount(waterAmount);
                            inv.setServiceAmount(serviceFee);
                            inv.setTotalAmount(total);
                            inv.setPaid(false);
                            inv.setCreatedDate(createdDate);
                            db.collection("invoices").add(inv)
                                    .addOnSuccessListener(ref -> callback.onSuccess("Tạo hóa đơn mới thành công!"))
                                    .addOnFailureListener(e -> callback.onError(errorText(e)));
                        }
                    }).addOnFailureListener(e -> callback.onError(errorText(e)));
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    public void deleteInvoice(Invoice invoice, ActionCallback callback) {
        db.collection("invoices").document(invoice.getId()).delete()
                .addOnSuccessListener(v -> callback.onSuccess())
                .addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    public void markInvoiceAsPaid(String invoiceId, ActionCallback callback) {
        db.collection("invoices").document(invoiceId).update("paid", true)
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