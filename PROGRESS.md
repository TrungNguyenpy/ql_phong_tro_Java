# Trạng Thái Dự Án - Quản Lý Phòng Trọ

Cập nhật: 28/11/2026
Bối cảnh: Android Java, ViewBinding, Material 3, UI theo 5 ảnh mẫu (light M3, primary slate blue #3B5B8C). Đã CHUYỂN từ Room (cục bộ) sang Firebase Authentication + Firestore để nhiều máy dùng chung dữ liệu. Quy trình: Claude liệt kê file cần xem, user gửi code, Claude trả snippet/diff (file đổi cấu trúc hoặc đổi kiểu ID thì thay cả file).

## Quy trình làm việc với GitHub
- Repo `TrungNguyenpy/ql_phong_tro_Java`, nhánh `main`, đã liên kết vào Claude Project "QL_Tro" (Context). File này (`PROGRESS.md`) và `firestore.rules` nằm ở thư mục GỐC repo (cùng cấp `settings.gradle`, `app/`).
- Sau mỗi phần: sửa code, commit, push lên `main`, bấm "Sync now" trong Context của project, rồi mới nhờ Claude phần tiếp theo. Claude chỉ thấy bản đã sync.
- "Lưu trạng thái": Claude xuất lại file này, user ghi đè ở gốc repo, commit, push, Sync now.
- Quy ước chọn file khi sync: lấy `app/src/main` (java, res, AndroidManifest), `app/build.gradle`, `settings.gradle`, `PROGRESS.md`, `firestore.rules`; bỏ `build/`, `.gradle/`, `.idea/`, ảnh, `local.properties`, keystore, và cân nhắc bỏ `google-services.json`.
- Nhận xét từ lần kiểm tra Context (28/11/2026): `strings.xml` mới chỉ có `app_name` (nên chuyển chuỗi cứng sang strings.xml ở Phần 0); có cả `values/` và `values-night/` (chú ý theme sáng/tối); repo chưa có `firestore.rules` (đã bổ sung cùng lượt này).

## Trạng thái hiện tại (quan trọng)
- Đợt 1 (Firebase Auth), đợt 2 (tầng dữ liệu Firestore), đợt 3 (giao diện theo ID String, bỏ Room), đợt 4 (Security Rules, CCCD/địa chỉ người thuê, dọn SessionManager): XONG. User xác nhận build chạy ổn và đã chạy thử các luồng sau mỗi đợt.
- Security Rules: đã gửi bản đầy đủ cho user publish ở Firebase Console > Firestore > Rules, user báo chạy ổn sau đợt 4. CẦN XÁC NHẬN lại rằng rules đã được publish (không còn test mode); test mode tự hết hạn khoảng đầu tháng 12/2026.
- Chưa xác nhận các việc dọn dẹp nhỏ ở mục 3 (alias màu tạm, theme sáng, file thừa).

## 1. Công việc đã hoàn thành
UI: theme (`colors.xml`, `themes.xml`), đăng nhập/đăng ký (email), khung Admin và người thuê (bottom nav), Tổng quan (bảng trượt Đang thuê/Doanh thu, tên chủ trọ từ `settings/landlord`), danh sách phòng (lưới, tab lọc, tìm kiếm, nhấn giữ để sửa), Chi tiết phòng (bút chì sửa phòng), Điện nước, Hóa đơn tách màn (danh sách + FAB, form tạo ở màn riêng), thẻ hóa đơn dùng chung, Hợp đồng chuẩn pháp luật VN (`ContractActivity`, `ContractTextBuilder`, xuất PDF nhiều trang, sửa hợp đồng, thông tin chủ trọ), biểu đồ điện nước người thuê, Ghi nhớ đăng nhập, `DialogUtils.showForm`.
Firebase:
- Gradle: plugin `google-services`, BoM (Auth, Firestore, Analytics) trong `app/build.gradle`; manifest có INTERNET; đã bỏ Room khỏi Gradle, đã xóa DAO, `AppDatabase`, `Tenant`, `TenantWithUser`, `User`, `InvoiceWithContractAndRoom`, `PasswordHasher` (file `*_Impl` sinh tự động xử lý bằng Clean Project hoặc xóa `app/build`).
- Auth: `data/model/UserProfile` (có `fromDoc`), `data/repository/UserRepository` (login/register/sendPasswordReset), `AuthViewModel`, `LoginActivity`, `RegisterActivity` (đăng nhập bằng EMAIL, `etUsername` giữ ID nhưng là email). Quên mật khẩu = email đặt lại thật của Firebase.
- Dữ liệu: entity POJO Firestore (`RentalRoom`, `Contract`, `MeterReading`, `Invoice`, `@DocumentId`, ID String); `data/repository/`: `FirestoreListLiveData`, `FirestoreDocLiveData` (đã ghi log `Firestore` khi lỗi, ví dụ PERMISSION_DENIED), `Sorters`, `ContractRepository` (`loadByRoom`, `update`); `util/LandlordInfo` (Firestore, `load(Runnable)`, `save(map, cb)`); `AdminViewModel`, `UserViewModel`.
- Giao diện theo ID String: `RoomAdapter`, `RoomDialogs.isDuplicate(rooms, number, String excludeId)`, `AdminRoomListFragment`, `AdminRoomDetailFragment`, `AdminDashboardFragment`, `AdminMeterFragment`, `AdminInvoiceFragment`, `InvoiceAdapter`, `UserInvoiceListFragment`, `ContractTextBuilder`, `ContractActivity`, `nav_graph_admin.xml` (`roomId` argType string).
- Đợt 4: Security Rules; màn Cá nhân người thuê có `etIdentityCard`, `etAddress` (kiểm tra CCCD 12 số hoặc CMND 9 số), `UserViewModel.updateProfile(fullName, phone, identityCard, address, oldPass, newPass, cb)`, `UserProfileFragment` viết lại (điền dữ liệu một lần); `SessionManager` chỉ còn `saveSession(String uid, role)`, `getUid`, `getRole`, `isLoggedIn`, `setRemember/isRemember`, `clearSession()` (tự `FirebaseAuth.signOut()`).

## 2. Các thay đổi quan trọng trong Code / UI
Kiến trúc Firebase:
- Một chủ trọ duy nhất: tài khoản ADMIN tạo thủ công trong Authentication, hồ sơ ở `users/{uid}` với `role = ADMIN` (KHÔNG xóa/đổi tài liệu này, mất quyền quản trị). Người thuê tự đăng ký (`role = USER`).
- Collections: `users/{uid}` (email, fullName, phone, role, identityCard, address, createdAt), `rooms/{id}` (roomNumber, price, area, status, imagePath), `roomNumbers/{số phòng chữ thường}` (tài liệu khóa để số phòng duy nhất, giao dịch trong `AdminViewModel.addRoom/updateRoom`), `contracts/{id}` (roomId, roomNumber, tenantId=UID, tenantName, startDate, endDate, rentalPrice, deposit, terms, status), `meterReadings/{id}` (roomId, tenantId, month, year, old/new điện nước), `invoices/{id}` (contractId, roomId, roomNumber, tenantId, tenantName, meterReadingId, month, year, các khoản tiền, `paid`, createdDate), `settings/landlord` (name, cccd, phone, address, property, pay_day, elec_rate, water_rate).
- Security Rules (tóm tắt): ADMIN (dựa vào `users/{uid}.role == 'ADMIN'`) toàn quyền; `users`: chủ hồ sơ đọc được, tự tạo với `role = USER` và đúng bộ trường cho phép, chỉ được sửa `fullName`, `phone`, `identityCard`, `address` (không đổi `role`), admin đọc tất cả, không ai xóa; `rooms` và `settings`: mọi người đã đăng nhập đọc, chỉ admin ghi; `contracts`, `meterReadings`, `invoices`: người thuê chỉ đọc bản ghi có `tenantId == uid`; `roomNumbers`: chỉ admin. Rules không tự lọc kết quả: truy vấn của người thuê phải kèm điều kiện `tenantId == uid` (app đã viết như vậy). Thêm trường mới vào hồ sơ người thuê thì phải thêm vào danh sách `hasOnly` của rules (tạo và sửa).
- Mọi truy vấn chỉ dùng điều kiện bằng nhau, sắp xếp trong Java, để KHÔNG cần composite index. Nếu thêm truy vấn kết hợp so sánh hoặc sắp xếp phía máy chủ thì có thể phải tạo index (Firestore in link tạo trong logcat).
- Hợp đồng/hóa đơn lưu kèm bản sao số phòng, tên người thuê; khi đổi số phòng thì `syncRoomNumber` cập nhật lại. Tiền phòng trên hóa đơn vẫn lấy theo GIÁ PHÒNG (`room.getPrice()` trong `createOrUpdateInvoice`), không theo giá hợp đồng.
- Chỉ số điện nước lưu `tenantId` của hợp đồng đang hiệu lực lúc nhập (để rules cho người thuê đọc đúng số liệu). Dữ liệu Room cũ không được chuyển sang.
- Hồ sơ người thuê khi đăng ký có `identityCard`, `address` rỗng; hợp đồng hiện `………` cho đến khi người thuê tự nhập ở màn Cá nhân.
UI/quy ước:
- Màu: bg_light, primary_slate_blue, primary_container, surface_card, stroke_light, input_bg, tonal_btn_bg, text_primary/secondary, status_green/red(+_bg), stat_blue/orange/indigo(+_bg). Style: `Widget.Custom.CardStat/CardRoom`, `Widget.App.FieldLabel/TextInputLayout/Button/SectionTitle/StatValue/StatLabel`.
- `tools:text` chỉ hiện trong preview, chữ tĩnh phải dùng `android:text`. Hộp thoại có ô nhập mở bằng `DialogUtils.showForm(builder)` (bỏ `.show()`). Binding không sinh ra khi thiếu/sai tên file layout -> kiểm tra tên, Sync + Rebuild.
- Điều hướng: Chi tiết phòng sang tab Hóa đơn / Điện nước dùng `BottomNavigationView.setSelectedItemId(...)` (id `bottomNavigationAdmin`), KHÔNG dùng `navigate()` trực tiếp. Màn Tạo hóa đơn mở bằng `navigate(R.id.navigation_admin_invoice_create)`. Bấm phòng thuê mở Chi tiết phòng với Bundle `roomId` (String).
- Theme app là Material3.DayNight; máy bật chế độ tối làm hộp thoại bị tối trong khi màu app thiết kế cho nền sáng. Cách sửa đã đề xuất (chưa xác nhận đã áp dụng): đổi parent thành `Theme.Material3.Light.NoActionBar` và xóa `values-night/themes.xml`.
- Hợp đồng dựa trên Điều 163, 170-172 Luật Nhà ở 2023 (đối chiếu qua bài tổng hợp, chưa đọc văn bản gốc, nên nhờ luật sư rà soát). Mốc mặc định tự chọn: 30 ngày (gia hạn, báo trước, điều chỉnh giá), 07 ngày (quyết toán). Ngày lập = ngày bắt đầu thuê.

## 3. Công việc tồn đọng / Bước tiếp theo
Cần xác nhận / dọn nhỏ (chưa xác nhận đã làm):
- Rules đã publish trên Firebase Console (không còn test mode).
- Xóa alias màu tạm trong `colors.xml` (`md_theme_*`, `card_*`, `status_error`) sau khi Find in Files `md_theme_` và `card_` trong `res` ra 0 kết quả.
- Xóa `bottom_menu.xml`, `ic_homework_1.xml`; đổi theme sang Light và xóa `values-night/themes.xml`; kiểm tra `nav_graph_admin.xml` đã đổi label tab và `AdminMainActivity` có dùng `AppBarConfiguration` hay chưa.
- `PaymentReminderWorker` (không dùng Room): kiểm tra có được lên lịch ở đâu không (Find Usages), nếu không thì là code thừa hoặc để làm nhắc thanh toán sau. Cân nhắc bỏ `firebase-analytics` nếu không cần.
Quyết định chưa chốt:
- Hóa đơn lấy tiền phòng theo giá hợp đồng (đổi 1 dòng `roomAmount = contract.getRentalPrice()` trong `createOrUpdateInvoice`) hay giữ theo giá phòng (mặc định hiện tại).
Việc tùy chọn:
- Đổi Spinner sang dropdown Material (màn Điện nước, Tạo hóa đơn); đổi bố cục `dialog_invoice_detail.xml`; "Doanh thu tháng này"; lọc Lịch sử hóa đơn / Chỉ số điện nước theo phòng từ Chi tiết phòng; bảng "Đang thuê" chỉ hiện người có hợp đồng kèm tên phòng; hỗ trợ chế độ tối thật.
- Nhắc thanh toán định kỳ (có thể dùng `PaymentReminderWorker` + WorkManager) và thông báo đẩy (FCM) khi có hóa đơn mới (cần Cloud Functions hoặc gửi từ máy Admin, Cloud Functions cần gói trả phí).
- Hợp đồng kết thúc/chấm dứt: hiện chưa có chức năng trả phòng (chuyển hợp đồng sang EXPIRED/TERMINATED và đặt phòng về AVAILABLE).
- Nếu muốn đăng nhập bằng tên đăng nhập thay email: chỉ sửa `UserRepository`, mất tính năng quên mật khẩu qua email.
