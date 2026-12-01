# Bài làm CinemaBox – Database + Backend

Họ tên: [Điền họ tên]
Mã sinh viên: [Điền MSSV]
Lớp: [Điền lớp]

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [x] I1  - [x] I2  - [x] I3  - [x] Endpoint GET /api/movies/{id}/showtimes
- [x] F1  - [x] F2  - [x] F3  - [x] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có): Đã sửa lỗi tên bảng số ít/chính tả trong các tệp SQL và hoàn thiện phần code Java còn dở từ commit `P1`.

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

- Dùng giao dịch `@Transactional` kết hợp khoá bi quan ở tầng cơ sở dữ liệu (`@Lock(LockModeType.PESSIMISTIC_WRITE)` trên `ShowtimeRepository.findByIdForUpdate`, tương ứng `SELECT ... FOR UPDATE`) khi đọc bản ghi suất chiếu trong `BookingService.createBooking`.
- Vì sao chọn cách này: tránh Race Condition khi nhiều request đọc cùng giá trị `available_seats` trước khi trừ; đồng thời giữ khoá trong suốt quá trình kiểm tra ghế và gọi `PaymentGateway.charge(...)` để nếu một giao dịch thanh toán thất bại thì các giao dịch đến sau không bị từ chối nhầm `409 NOT_ENOUGH_SEATS` khi ghế thực tế vẫn còn. Ngoài ra còn bổ sung `CONSTRAINT ck_showtimes_available_seats CHECK (available_seats >= 0)` trong `schema.sql` để DB tự chặn số ghế âm ở tầng dữ liệu.
- Đã kiểm chứng bằng hai test đa luồng thực tế (`ExecutorService` + `CountDownLatch` gửi HTTP qua `TestRestTemplate`) trong `BookingApiTest`: 20 luồng tranh 10 ghế và 15 luồng hỗn hợp gồm cả request thanh toán lỗi (`> 1.000.000` đồng) lẫn request hợp lệ.

### Cách bạn hoàn tác khi thanh toán lỗi

- `BookingService.createBooking` chạy trong `@Transactional`. Sau khi trừ `available_seats` và `saveAndFlush`, dịch vụ mới gọi `paymentGateway.charge(customerId, totalAmount)`.
- Khi `FakePaymentGateway` từ chối giao dịch và ném `PaymentFailedException` (unchecked `RuntimeException`), Spring tự động rollback toàn bộ transaction, khôi phục lại `available_seats` về trạng thái ban đầu và không có bản ghi `Booking` nào được commit vào DB. `GlobalExceptionHandler` bắt `PaymentFailedException` và trả về HTTP `402 PAYMENT_FAILED` đúng cấu trúc `ApiError`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

1. `SqlScriptsVerificationTest` (7 test):
   - `i1_phimTuoiLon_dungCotVaThuTu`: kiểm tra câu SQL I1 trả đúng dòng, cột, sắp xếp.
   - `i2_suatPhimHanhDong_dungCotVaThuTu`: kiểm tra câu SQL I2 lọc phim ACTION trong khoảng `04/12`–`06/12/2026`.
   - `i3_veNgay05_12_dungCotVaThuTu`: kiểm tra câu SQL I3 vé `CONFIRMED` ngày `05/12/2026`.
   - `f1_refunds_taoBangVaChanDuLieuSai`: kiểm tra `CREATE TABLE refunds` tạo bảng thành công, mặc định `PENDING`, `created_at` tự có giá trị và DB tự chặn FK/UNIQUE/`amount <= 0`/`status` lạ/`NULL`/`reason > 200`.
   - `f2_doanhThuTheoNgay_dungSoLieuVaKieuDate`: kiểm tra thống kê doanh thu kiểu `DATE`, chỉ tính vé `CONFIRMED`.
   - `f3_phongNhieuSuat_dungSoLieuVaSapXep`: kiểm tra `HAVING >= 3` và tổng ghế trống.
   - `schema_chanSoGheAm`: kiểm tra ràng buộc `CHECK (available_seats >= 0)` trên bảng `showtimes`.
2. `MovieShowtimeApiTest` (3 test):
   - `getShowtimes_phimCoSuatChieu_tra200VaSapXepTangDan`: kiểm tra DTO 5 trường, định dạng `yyyy-MM-ddTHH:mm:ss`, sắp xếp tăng dần.
   - `getShowtimes_phimChuaCoSuat_tra200MangRong`: phim chưa có suất trả `200 []`.
   - `getShowtimes_phimKhongTonTai_tra404NotFound`: phim không tồn tại trả `404 NOT_FOUND`.
3. `CustomerApiTest` (6 test):
   - `createCustomer_hopLeMacDinhStandard_tra201VaDocLaiDuoc`: tạo mới thành công, mặc định `STANDARD`.
   - `createCustomer_duLieuSai_tra400ValidationFailedCoDetails`: sai các trường trả `400 VALIDATION_FAILED` kèm `details`.
   - `createCustomer_emailTrung_tra409Conflict`: trùng email trả `409 CONFLICT`.
   - `createCustomer_jsonHong_tra400BadRequest`: JSON hỏng trả `400 BAD_REQUEST`.
   - `getCustomerById_coVaKhongTonTai`: `200` khi có và `404` khi không tồn tại.
   - `listCustomers_phanTrangLocVaLoiThamSo`: phân trang mặc định, lọc `memberLevel`, trang vượt quá, tham số sai trả `400 BAD_REQUEST`.
4. `BookingApiTest` (9 test):
   - `datVeThanhCong_standardVaGoldGiam5PhanTramLamTronXuong`: kiểm tra tính tiền thường, giảm 5% làm tròn xuống cho `GOLD`, trừ ghế và `paymentRef`.
   - `datVeSaiValidation_tra400ValidationFailed`: `quantity` ngoài `[1..5]` trả `400 VALIDATION_FAILED`.
   - `datVeKhachHoacSuatKhongTonTai_tra404NotFound`: trả `404 NOT_FOUND`.
   - `datVeKhongDuGhe_tra409NotEnoughSeatsVaKhongDoiDuLieu`: trả `409 NOT_ENOUGH_SEATS`, dữ liệu không đổi.
   - `thanhToanThatBai_tra402VaHoanTacDuLieu`: giao dịch `> 1.000.000` trả `402 PAYMENT_FAILED`, hoàn tác số ghế và không tạo vé `CONFIRMED`.
   - `huyVe_confirmedChuyenCancelledVaHoanGhe`: `POST /api/bookings/{id}/cancel` chuyển `CANCELLED`, trả ghế, huỷ lần 2 trả `409 INVALID_STATE`, không tồn tại trả `404`.
   - `datVeDongThoi_khongBanVuotGheVaKhongTuChoiNham`: 20 luồng đồng thời đặt 10 ghế, đúng 10 thành công (`201`) và 10 `409`, `available_seats = 0`.
   - `datVeDongThoiLanThanhToanLoi_duLieuVaMaTraVeVanDung`: đồng thời gồm 10 request hợp lệ và 5 request lỗi thanh toán trên 20 ghế, đúng 5 `402` và 10 `201`.
   - `datVeDongThoiLanThanhToanLoiVaHetGhe_khongBanVuotVaDuLieuKhop`: đồng thời lẫn thanh toán lỗi và tranh ghế cuối (8 ghế), không bán vượt, `available_seats = 0`.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Rà soát lỗi SQL (Mục 4.1, 4.2) và lỗi biên dịch ở `movie`/`showtime` từ code Pha 1 | Sửa tên bảng sang số nhiều (`movies`, `showtimes`, `rooms`, `customers`, `bookings`), sửa typo `BiGIN`, `avaible_seats`, thêm ngoặc đóng `ck_refunds_status`, hoàn thiện `MovieService.listShowtimes` và `@JsonFormat` cho `startTime` | Giữ toàn bộ và kiểm chứng bằng `SqlScriptsVerificationTest` và `MovieShowtimeApiTest` |
| 2 | Thiết kế API khách hàng, đặt vé, huỷ vé và xử lý lỗi chuẩn `ApiError` | Bổ sung các exception (`BadRequestException`, `ConflictException`, `NotEnoughSeatsException`, `InvalidStateException`) vào `GlobalExceptionHandler`, dùng `PESSIMISTIC_WRITE` trên `Showtime` và `Booking` khi tạo/huỷ vé | Giữ thiết kế, đồng thời bổ sung `saveAndFlush(showtime)` trước khi gọi `PaymentGateway.charge` để đảm bảo kiểm tra rollback thực sự ở tầng DB |
| 3 | Viết test JUnit 5 cho đồng thời lẫn thanh toán lỗi (`BookingApiTest`) | Gợi ý kịch bản kiểm tra cố định số lượng mã `402` khi `initialSeats = 8` và hỗn hợp `qty=5` (lỗi) với `qty=1` (hợp lệ) | Sửa lại thành 2 ca kiểm thử tách biệt: ca `initialSeats = 20` để chắc chắn mọi request lỗi đều tới bước thanh toán trả `402`, và ca `initialSeats = 8` để kiểm tra bất biến không bán vượt khi vừa thiếu ghế vừa lỗi thanh toán; đã chạy kiểm chứng toàn bộ 27 test đều xanh |
