package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.rikkei.cinemabox.booking.BookingResponse;
import vn.rikkei.cinemabox.booking.CreateBookingRequest;
import vn.rikkei.cinemabox.common.ApiError;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingApiTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Showtime createTestShowtime(long price, int availableSeats) {
        Showtime s = new Showtime();
        s.setMovie(movieRepository.findById(1L).orElseThrow());
        s.setRoom(roomRepository.findById(1L).orElseThrow());
        s.setStartTime(LocalDateTime.of(2026, 12, 20, 19, 0, 0));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        return showtimeRepository.saveAndFlush(s);
    }

    private void cleanupTestShowtime(Long showtimeId) {
        jdbcTemplate.update("DELETE FROM bookings WHERE showtime_id = ?", showtimeId);
        jdbcTemplate.update("DELETE FROM showtimes WHERE id = ?", showtimeId);
    }

    @Test
    void datVeThanhCong_standardVaGoldGiam5PhanTramLamTronXuong() {
        Showtime s = createTestShowtime(100_003L, 10);
        try {
            // Khách 2 là STANDARD
            ResponseEntity<BookingResponse> stdRes = restTemplate.postForEntity(
                    "/api/bookings", new CreateBookingRequest(2L, s.getId(), 2), BookingResponse.class);
            assertEquals(HttpStatus.CREATED, stdRes.getStatusCode());
            BookingResponse stdBody = stdRes.getBody();
            assertNotNull(stdBody);
            assertEquals(200_006L, stdBody.totalAmount());
            assertEquals("CONFIRMED", stdBody.status());
            assertTrue(stdBody.paymentRef().startsWith("PAY-"));

            // Khách 1 là GOLD: 100_003 * 1 * 95 / 100 = 95002.85 -> làm tròn xuống 95_002
            ResponseEntity<BookingResponse> goldRes = restTemplate.postForEntity(
                    "/api/bookings", new CreateBookingRequest(1L, s.getId(), 1), BookingResponse.class);
            assertEquals(HttpStatus.CREATED, goldRes.getStatusCode());
            BookingResponse goldBody = goldRes.getBody();
            assertNotNull(goldBody);
            assertEquals(95_002L, goldBody.totalAmount());

            Integer seatsLeft = jdbcTemplate.queryForObject(
                    "SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, s.getId());
            assertEquals(7, seatsLeft);
        } finally {
            cleanupTestShowtime(s.getId());
        }
    }

    @Test
    void datVeSaiValidation_tra400ValidationFailed() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<String> entity = new HttpEntity<>("{\"customerId\":2,\"showtimeId\":1,\"quantity\":6}", headers);

        ResponseEntity<ApiError> res = restTemplate.postForEntity("/api/bookings", entity, ApiError.class);
        assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode());
        assertNotNull(res.getBody());
        assertEquals("VALIDATION_FAILED", res.getBody().error());
        assertFalse(res.getBody().details().isEmpty());
    }

    @Test
    void datVeKhachHoacSuatKhongTonTai_tra404NotFound() {
        ResponseEntity<ApiError> missingCustomer = restTemplate.postForEntity(
                "/api/bookings", new CreateBookingRequest(9999L, 1L, 1), ApiError.class);
        assertEquals(HttpStatus.NOT_FOUND, missingCustomer.getStatusCode());
        assertEquals("NOT_FOUND", missingCustomer.getBody().error());

        ResponseEntity<ApiError> missingShowtime = restTemplate.postForEntity(
                "/api/bookings", new CreateBookingRequest(2L, 9999L, 1), ApiError.class);
        assertEquals(HttpStatus.NOT_FOUND, missingShowtime.getStatusCode());
        assertEquals("NOT_FOUND", missingShowtime.getBody().error());
    }

    @Test
    void datVeKhongDuGhe_tra409NotEnoughSeatsVaKhongDoiDuLieu() {
        Showtime s = createTestShowtime(80_000L, 3);
        try {
            ResponseEntity<ApiError> res = restTemplate.postForEntity(
                    "/api/bookings", new CreateBookingRequest(2L, s.getId(), 4), ApiError.class);
            assertEquals(HttpStatus.CONFLICT, res.getStatusCode());
            assertNotNull(res.getBody());
            assertEquals("NOT_ENOUGH_SEATS", res.getBody().error());

            Integer seatsLeft = jdbcTemplate.queryForObject(
                    "SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, s.getId());
            Integer bookingCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM bookings WHERE showtime_id = ?", Integer.class, s.getId());
            assertEquals(3, seatsLeft);
            assertEquals(0, bookingCount);
        } finally {
            cleanupTestShowtime(s.getId());
        }
    }

    @Test
    void thanhToanThatBai_tra402VaHoanTacDuLieu() {
        // Giá 250_000 * 5 = 1_250_000 > 1_000_000 -> FakePaymentGateway ném PaymentFailedException
        Showtime s = createTestShowtime(250_000L, 10);
        try {
            ResponseEntity<ApiError> res = restTemplate.postForEntity(
                    "/api/bookings", new CreateBookingRequest(2L, s.getId(), 5), ApiError.class);
            assertEquals(HttpStatus.PAYMENT_REQUIRED, res.getStatusCode());
            assertNotNull(res.getBody());
            assertEquals("PAYMENT_FAILED", res.getBody().error());

            Integer seatsLeft = jdbcTemplate.queryForObject(
                    "SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, s.getId());
            Integer confirmedCount = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                    Integer.class, s.getId());
            assertEquals(10, seatsLeft);
            assertEquals(0, confirmedCount);
        } finally {
            cleanupTestShowtime(s.getId());
        }
    }

    @Test
    void huyVe_confirmedChuyenCancelledVaHoanGhe() {
        Showtime s = createTestShowtime(90_000L, 10);
        try {
            ResponseEntity<BookingResponse> created = restTemplate.postForEntity(
                    "/api/bookings", new CreateBookingRequest(2L, s.getId(), 3), BookingResponse.class);
            assertEquals(HttpStatus.CREATED, created.getStatusCode());
            Long bookingId = created.getBody().id();

            ResponseEntity<BookingResponse> cancelled = restTemplate.postForEntity(
                    "/api/bookings/" + bookingId + "/cancel", null, BookingResponse.class);
            assertEquals(HttpStatus.OK, cancelled.getStatusCode());
            assertEquals("CANCELLED", cancelled.getBody().status());

            Integer seatsLeft = jdbcTemplate.queryForObject(
                    "SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, s.getId());
            assertEquals(10, seatsLeft);

            // Huỷ lần 2 -> 409 INVALID_STATE
            ResponseEntity<ApiError> secondCancel = restTemplate.postForEntity(
                    "/api/bookings/" + bookingId + "/cancel", null, ApiError.class);
            assertEquals(HttpStatus.CONFLICT, secondCancel.getStatusCode());
            assertEquals("INVALID_STATE", secondCancel.getBody().error());

            // Huỷ vé không tồn tại -> 404 NOT_FOUND
            ResponseEntity<ApiError> notFoundCancel = restTemplate.postForEntity(
                    "/api/bookings/999999/cancel", null, ApiError.class);
            assertEquals(HttpStatus.NOT_FOUND, notFoundCancel.getStatusCode());
            assertEquals("NOT_FOUND", notFoundCancel.getBody().error());
        } finally {
            cleanupTestShowtime(s.getId());
        }
    }

    @Test
    void datVeDongThoi_khongBanVuotGheVaKhongTuChoiNham() throws Exception {
        int initialSeats = 10;
        int totalRequests = 20;
        Showtime s = createTestShowtime(100_000L, initialSeats);
        ExecutorService pool = Executors.newFixedThreadPool(totalRequests);

        try {
            CountDownLatch ready = new CountDownLatch(totalRequests);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<ResponseEntity<String>>> futures = new ArrayList<>();

            for (int i = 0; i < totalRequests; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return restTemplate.postForEntity(
                            "/api/bookings", new CreateBookingRequest(2L, s.getId(), 1), String.class);
                }));
            }

            ready.await();
            start.countDown();

            int createdCount = 0;
            int notEnoughCount = 0;
            for (Future<ResponseEntity<String>> f : futures) {
                HttpStatus status = HttpStatus.valueOf(f.get().getStatusCode().value());
                if (status == HttpStatus.CREATED) {
                    createdCount++;
                } else if (status == HttpStatus.CONFLICT) {
                    notEnoughCount++;
                } else {
                    fail("Mã HTTP không mong đợi: " + status + " body=" + f.get().getBody());
                }
            }

            assertEquals(initialSeats, createdCount);
            assertEquals(totalRequests - initialSeats, notEnoughCount);

            Integer seatsLeft = jdbcTemplate.queryForObject(
                    "SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, s.getId());
            Integer confirmedSeats = jdbcTemplate.queryForObject(
                    "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                    Integer.class, s.getId());
            Integer missingPaymentRef = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED' AND payment_ref IS NULL",
                    Integer.class, s.getId());

            assertEquals(0, seatsLeft);
            assertEquals(initialSeats, confirmedSeats);
            assertEquals(0, missingPaymentRef);
        } finally {
            pool.shutdownNow();
            cleanupTestShowtime(s.getId());
        }
    }

    @Test
    void datVeDongThoiLanThanhToanLoi_duLieuVaMaTraVeVanDung() throws Exception {
        // Trường hợp 1: đủ ghế cho mọi request lỗi thanh toán đến cổng thanh toán -> tất cả request lỗi trả 402, hợp lệ trả 201
        int initialSeats = 20;
        int validRequests = 10;
        int failingPaymentRequests = 5;
        int totalRequests = validRequests + failingPaymentRequests;
        Showtime s = createTestShowtime(250_000L, initialSeats);
        ExecutorService pool = Executors.newFixedThreadPool(totalRequests);

        try {
            CountDownLatch ready = new CountDownLatch(totalRequests);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> futures = Collections.synchronizedList(new ArrayList<>());

            for (int i = 0; i < failingPaymentRequests; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return restTemplate.postForEntity(
                            "/api/bookings", new CreateBookingRequest(2L, s.getId(), 5), String.class)
                            .getStatusCode().value();
                }));
            }
            for (int i = 0; i < validRequests; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return restTemplate.postForEntity(
                            "/api/bookings", new CreateBookingRequest(2L, s.getId(), 1), String.class)
                            .getStatusCode().value();
                }));
            }

            ready.await();
            start.countDown();

            int createdCount = 0;
            int paymentFailedCount = 0;
            for (Future<Integer> f : futures) {
                int code = f.get();
                if (code == 201) {
                    createdCount++;
                } else if (code == 402) {
                    paymentFailedCount++;
                } else {
                    fail("Mã HTTP không mong đợi: " + code);
                }
            }

            assertEquals(failingPaymentRequests, paymentFailedCount);
            assertEquals(validRequests, createdCount);

            Integer seatsLeft = jdbcTemplate.queryForObject(
                    "SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, s.getId());
            Integer confirmedSeats = jdbcTemplate.queryForObject(
                    "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                    Integer.class, s.getId());

            assertEquals(initialSeats - validRequests, seatsLeft);
            assertEquals(validRequests, confirmedSeats);
        } finally {
            pool.shutdownNow();
            cleanupTestShowtime(s.getId());
        }
    }

    @Test
    void datVeDongThoiLanThanhToanLoiVaHetGhe_khongBanVuotVaDuLieuKhop() throws Exception {
        int initialSeats = 8;
        int validRequests = 10;
        int failingPaymentRequests = 5;
        int totalRequests = validRequests + failingPaymentRequests;
        Showtime s = createTestShowtime(250_000L, initialSeats);
        ExecutorService pool = Executors.newFixedThreadPool(totalRequests);

        try {
            CountDownLatch ready = new CountDownLatch(totalRequests);
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> futures = Collections.synchronizedList(new ArrayList<>());

            for (int i = 0; i < failingPaymentRequests; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return restTemplate.postForEntity(
                            "/api/bookings", new CreateBookingRequest(2L, s.getId(), 5), String.class)
                            .getStatusCode().value();
                }));
            }
            for (int i = 0; i < validRequests; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    return restTemplate.postForEntity(
                            "/api/bookings", new CreateBookingRequest(2L, s.getId(), 1), String.class)
                            .getStatusCode().value();
                }));
            }

            ready.await();
            start.countDown();

            int createdCount = 0;
            int paymentFailedCount = 0;
            int conflictCount = 0;
            for (Future<Integer> f : futures) {
                int code = f.get();
                if (code == 201) {
                    createdCount++;
                } else if (code == 402) {
                    paymentFailedCount++;
                } else if (code == 409) {
                    conflictCount++;
                } else {
                    fail("Mã HTTP không mong đợi: " + code);
                }
            }

            assertEquals(initialSeats, createdCount);
            assertEquals(totalRequests - initialSeats, paymentFailedCount + conflictCount);

            Integer seatsLeft = jdbcTemplate.queryForObject(
                    "SELECT available_seats FROM showtimes WHERE id = ?", Integer.class, s.getId());
            Integer confirmedSeats = jdbcTemplate.queryForObject(
                    "SELECT COALESCE(SUM(quantity), 0) FROM bookings WHERE showtime_id = ? AND status = 'CONFIRMED'",
                    Integer.class, s.getId());

            assertEquals(0, seatsLeft);
            assertEquals(initialSeats, confirmedSeats);
        } finally {
            pool.shutdownNow();
            cleanupTestShowtime(s.getId());
        }
    }
}
