package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class SqlScriptsVerificationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String loadSql(String relativePath) throws Exception {
        String raw = Files.readString(Path.of(relativePath));
        StringBuilder sb = new StringBuilder();
        for (String line : raw.split("\r?\n")) {
            String trimmed = line.trim();
            if (!trimmed.startsWith("--") && !trimmed.isEmpty()) {
                sb.append(line).append("\n");
            }
        }
        String sql = sb.toString().trim();
        assertTrue(sql.endsWith(";"), relativePath + " phải kết thúc bằng dấu ;");
        String withoutTrailingSemicolon = sql.substring(0, sql.length() - 1).trim();
        assertFalse(withoutTrailingSemicolon.contains(";"), relativePath + " chỉ được chứa một câu lệnh SQL");
        return withoutTrailingSemicolon;
    }

    private List<String> lowerColumnNames(Map<String, Object> row) {
        return row.keySet().stream().map(k -> k.toLowerCase(Locale.ROOT)).toList();
    }

    private Object getCol(Map<String, Object> row, String name) {
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }

    @Test
    void i1_phimTuoiLon_dungCotVaThuTu() throws Exception {
        String sql = loadSql("sql/intern/i1_phim_tuoi_lon.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertEquals(3, rows.size());
        assertEquals(List.of("title", "age_rating", "duration_min"), lowerColumnNames(rows.get(0)));
        assertEquals("Ngôi Nhà Trong Sương", getCol(rows.get(0), "title"));
        assertEquals("T18", getCol(rows.get(0), "age_rating"));
        assertEquals("Hành Tinh Cát Đỏ", getCol(rows.get(1), "title"));
        assertEquals("T16", getCol(rows.get(1), "age_rating"));
        assertEquals("Mật Mã Biển Đông", getCol(rows.get(2), "title"));
        assertEquals("T16", getCol(rows.get(2), "age_rating"));
    }

    @Test
    void i2_suatPhimHanhDong_dungCotVaThuTu() throws Exception {
        String sql = loadSql("sql/intern/i2_suat_phim_hanh_dong.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertEquals(7, rows.size());
        assertEquals(List.of("title", "room_name", "start_time"), lowerColumnNames(rows.get(0)));
        assertEquals("Mật Mã Biển Đông", getCol(rows.get(0), "title"));
        assertEquals("Phòng 2", getCol(rows.get(0), "room_name"));
        assertEquals("Hành Tinh Cát Đỏ", getCol(rows.get(6), "title"));
    }

    @Test
    void i3_veNgay05_12_dungCotVaThuTu() throws Exception {
        String sql = loadSql("sql/intern/i3_ve_ngay_05_12.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertEquals(8, rows.size());
        assertEquals(
                List.of("booking_id", "full_name", "title", "start_time", "quantity"),
                lowerColumnNames(rows.get(0))
        );
        assertEquals(13L, ((Number) getCol(rows.get(0), "booking_id")).longValue());
    }

    @Test
    void f1_refunds_taoBangVaChanDuLieuSai() throws Exception {
        String sql = loadSql("sql/fresher/f1_refunds.sql");
        jdbcTemplate.execute("DROP TABLE IF EXISTS refunds");
        jdbcTemplate.execute(sql);

        try {
            // Chèn hợp lệ không truyền status và created_at -> mặc định PENDING và có created_at
            jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (1, 50000, 'Đổi lịch')");
            Map<String, Object> row = jdbcTemplate.queryForMap("SELECT * FROM refunds WHERE booking_id = 1");
            assertNotNull(getCol(row, "id"));
            assertEquals("PENDING", getCol(row, "status"));
            assertNotNull(getCol(row, "created_at"));

            // Chặn booking_id không tồn tại
            assertThrows(DataIntegrityViolationException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (99999, 50000, 'Lý do')"));

            // Chặn mỗi vé tối đa 1 yêu cầu hoàn tiền
            assertThrows(DataIntegrityViolationException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (1, 50000, 'Trùng')"));

            // Chặn amount <= 0
            assertThrows(DataIntegrityViolationException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (2, 0, 'Âm/0')"));

            // Chặn status không hợp lệ
            assertThrows(DataIntegrityViolationException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason, status) VALUES (2, 10000, 'Sai status', 'DONE')"));

            // Chặn NULL ở cột bắt buộc
            assertThrows(DataIntegrityViolationException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (2, 10000, NULL)"));

            // Chặn reason quá 200 ký tự
            String tooLongReason = "a".repeat(201);
            assertThrows(DataIntegrityViolationException.class, () ->
                    jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (2, 10000, ?)", tooLongReason));
        } finally {
            jdbcTemplate.execute("DROP TABLE IF EXISTS refunds");
        }
    }

    @Test
    void f2_doanhThuTheoNgay_dungSoLieuVaKieuDate() throws Exception {
        String sql = loadSql("sql/fresher/f2_doanh_thu_theo_ngay.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertEquals(3, rows.size());
        assertEquals(List.of("ngay", "so_luot_dat", "doanh_thu"), lowerColumnNames(rows.get(0)));
        Object ngayVal = getCol(rows.get(0), "ngay");
        assertInstanceOf(Date.class, ngayVal);

        // Ngày 2026-12-04: bookings id=1 (216000), id=4 (480000), id=10 (95000), id=11 (540000) -> 4 lượt, 1331000
        assertEquals(Date.valueOf("2026-12-04"), ngayVal);
        assertEquals(4L, ((Number) getCol(rows.get(0), "so_luot_dat")).longValue());
        assertEquals(1331000L, ((Number) getCol(rows.get(0), "doanh_thu")).longValue());
    }

    @Test
    void f3_phongNhieuSuat_dungSoLieuVaSapXep() throws Exception {
        String sql = loadSql("sql/fresher/f3_phong_nhieu_suat.sql");
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);

        assertEquals(4, rows.size());
        assertEquals(List.of("room_name", "so_suat", "tong_ghe_trong"), lowerColumnNames(rows.get(0)));
        assertEquals("Phòng 1", getCol(rows.get(0), "room_name"));
        assertEquals(4L, ((Number) getCol(rows.get(0), "so_suat")).longValue());
        assertEquals(199L, ((Number) getCol(rows.get(0), "tong_ghe_trong")).longValue());
    }

    @Test
    void schema_chanSoGheAm() {
        assertThrows(DataIntegrityViolationException.class, () ->
                jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = 1"));
    }
}
