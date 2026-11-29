package com.quizzcraft.common;

import java.util.List;

/**
 * The error body every 4xx response uses (contract §3): {@code {"error", "message", "fieldErrors"}}.
 * Shared by the auth, maker, play and attempt APIs so the shape is defined once.
 */
public record ApiError(String error, String message, List<FieldError> fieldErrors) {
    public record FieldError(String field, String message) {}

    public ApiError {
        fieldErrors = List.copyOf(fieldErrors);
    }

    public static ApiError of(String error, String message) {
        return new ApiError(error, message, List.of());
    }
}
