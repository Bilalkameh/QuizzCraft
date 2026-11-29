package com.quizzcraft.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Pins the 4xx error body from contract §3 (QC-37 refactoring). The auth, maker, play and attempt APIs all
 * serialize this one record, so a change to its shape shows up here first.
 */
class ApiErrorJsonTest {
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void errorWithoutFieldsAlwaysSendsAnEmptyFieldErrorsArray() throws Exception {
        assertThat(mapper.writeValueAsString(ApiError.of("NOT_FOUND", "Attempt not found")))
                .isEqualTo("{\"error\":\"NOT_FOUND\",\"message\":\"Attempt not found\",\"fieldErrors\":[]}");
    }

    @Test
    void validationErrorListsEachFieldAndMessage() throws Exception {
        var error = new ApiError("VALIDATION_FAILED", "Quiz cannot be published",
                List.of(new ApiError.FieldError("questions[1].choices", "Exactly one choice must be correct")));
        assertThat(mapper.writeValueAsString(error)).isEqualTo(
                "{\"error\":\"VALIDATION_FAILED\",\"message\":\"Quiz cannot be published\",\"fieldErrors\":"
                        + "[{\"field\":\"questions[1].choices\",\"message\":\"Exactly one choice must be correct\"}]}");
    }
}
