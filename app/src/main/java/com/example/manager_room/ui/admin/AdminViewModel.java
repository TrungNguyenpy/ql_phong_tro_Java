package com.example.manager_room.ui.admin;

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
import com.example.manager_room.data.repository.ContractRepository;
import com.example.manager_room.data.repository.FirestoreListLiveData;
import com.example.manager_room.data.repository.Sorters;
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
    private final LiveData<List<RentalRoom>> rooms;
    private final LiveData<List<Invoice>> invoices;
    private final LiveData<List<UserProfile>> tenants;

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
    }

    // ---------- Truy vấn LiveData ----------
    public LiveData<List<RentalRoom>> getAllRooms() { return rooms; }

    public LiveData<List<Invoice>> getAllInvoices() { return invoices; }

    public LiveData<List<UserProfile>> getAllTenants() { return tenants; }

    public LiveData<Integer> getRoomCountByStatus(String status) {
        return Transformations.map(rooms, list -> {
            int n = 0;
            for (RentalRoom r : list) if (status.equals(r.getStatus())) n++;
            return n;
        });
    }

    public LiveData<List<Invoice>> getUnpaidInvoices() {
        return Transformations.map(invoices, list -> {
            List<Invoice> result = new ArrayList<>();
            for (Invoice i : list) if (!i.isPaid()) result.add(i);
            return result;
        });
    }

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
    public void saveOrUpdateMeterReading(String roomId, int month, int year, int newElectricity,
                                         int newWater, SaveCallback callback) {
        Task<QuerySnapshot> readingsTask = db.collection("meterReadings").whereEqualTo("roomId", roomId).get();
        Task<QuerySnapshot> contractTask = activeContractQuery(roomId).get();

        Tasks.whenAllSuccess(readingsTask, contractTask).addOnSuccessListener(results -> {
            QuerySnapshot readings = (QuerySnapshot) results.get(0);
            QuerySnapshot contracts = (QuerySnapshot) results.get(1);
            String tenantId = contracts.isEmpty() ? "" : contracts.getDocuments().get(0).getString("tenantId");
            final String tid = tenantId == null ? "" : tenantId;

            MeterReading existing = null;
            for (DocumentSnapshot d : readings.getDocuments()) {
                MeterReading r = d.toObject(MeterReading.class);
                if (r != null && r.getMonth() == month && r.getYear() == year) {
                    existing = r;
                    break;
                }
            }
            MeterReading latest = latestReading(readings);

            if (existing != null) {
                db.collection("meterReadings").document(existing.getId())
                        .update("newElectricity", newElectricity, "newWater", newWater, "tenantId", tid)
                        .addOnSuccessListener(v -> callback.onSuccess(
                                "Đã cập nhật chỉ số điện nước cho tháng " + month + "/" + year))
                        .addOnFailureListener(e -> callback.onError(errorText(e)));
            } else {
                int oldElec = latest != null ? latest.getNewElectricity() : 0;
                int oldWater = latest != null ? latest.getNewWater() : 0;
                db.collection("meterReadings")
                        .add(new MeterReading(roomId, tid, month, year, oldElec, newElectricity, oldWater, newWater))
                        .addOnSuccessListener(ref -> callback.onSuccess("Đã lưu thành công chỉ số điện nước mới!"))
                        .addOnFailureListener(e -> callback.onError(errorText(e)));
            }
        }).addOnFailureListener(e -> callback.onError(errorText(e)));
    }

    // ---------- Hóa đơn ----------
    public void createOrUpdateInvoice(String roomId, double electricRate, double waterRate,
                                      double serviceFee, SaveCallback callback) {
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
            MeterReading latest = latestReading(readingSnap);
            if (latest == null) {
                callback.onError("Chưa nhập chỉ số điện nước cho tháng này!");
                return;
            }
            if (room == null) {
                callback.onError("Không tìm thấy phòng!");
                return;
            }

            final Contract contract = contractSnap.getDocuments().get(0).toObject(Contract.class);
            Calendar cal = Calendar.getInstance();
            final int month = cal.get(Calendar.MONTH) + 1;
            final int year = cal.get(Calendar.YEAR);
            final double roomAmount = room.getPrice();
            final double elecAmount = (latest.getNewElectricity() - latest.getOldElectricity()) * electricRate;
            final double waterAmount = (latest.getNewWater() - latest.getOldWater()) * waterRate;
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

    private MeterReading latestReading(QuerySnapshot snap) {
        MeterReading latest = null;
        for (DocumentSnapshot d : snap.getDocuments()) {
            MeterReading r = d.toObject(MeterReading.class);
            if (r == null) continue;
            if (latest == null || r.getYear() * 100 + r.getMonth() > latest.getYear() * 100 + latest.getMonth()) {
                latest = r;
            }
        }
        return latest;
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