package vn.rikkei.cinemabox.common;

/** Ném ra khi dữ liệu duy nhất bị trùng (409 CONFLICT). */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
