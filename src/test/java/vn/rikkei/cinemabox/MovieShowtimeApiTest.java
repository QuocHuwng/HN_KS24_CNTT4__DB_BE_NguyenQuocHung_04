package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class MovieShowtimeApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void getShowtimes_phimCoSuatChieu_tra200VaSapXepTangDan() throws Exception {
        mvc.perform(get("/api/movies/1/showtimes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].roomName").value("Phòng IMAX"))
                .andExpect(jsonPath("$[0].startTime").value("2026-12-04T19:00:00"))
                .andExpect(jsonPath("$[0].price").value(120000))
                .andExpect(jsonPath("$[0].availableSeats").value(35))
                .andExpect(jsonPath("$[1].id").value(4))
                .andExpect(jsonPath("$[1].startTime").value(matchesPattern("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}$")));
    }

    @Test
    void getShowtimes_phimChuaCoSuat_tra200MangRong() throws Exception {
        mvc.perform(get("/api/movies/9/showtimes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void getShowtimes_phimKhongTonTai_tra404NotFound() throws Exception {
        mvc.perform(get("/api/movies/9999/showtimes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("NOT_FOUND"))
                .andExpect(jsonPath("$.path").value("/api/movies/9999/showtimes"));
    }
}
