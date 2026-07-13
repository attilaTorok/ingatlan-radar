package dev.attilatorok.radar.shared.dto;

/**
 * Generic API response envelope used by all REST controllers.
 *
 * @param <T> payload type
 */
public record ApiResponse<T>(boolean success, T data, String message) {

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, null);
    }

    public static <T> ApiResponse<T> error(String message) {
        return new ApiResponse<>(false, null, message);
    }
}

