package com.quizzcraft.category;

import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/categories")
class AdminCategoryController {
    private final JdbcClient jdbc;

    AdminCategoryController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CategoryResponse create(@RequestBody NameRequest request) {
        return jdbc.sql("INSERT INTO categories (name) VALUES (:name) RETURNING id, name, status")
                .param("name", validatedName(request)).query(CategoryResponse.class).single();
    }

    @PatchMapping("/{id}")
    CategoryResponse rename(@PathVariable long id, @RequestBody NameRequest request) {
        return update(jdbc.sql("UPDATE categories SET name = :name WHERE id = :id RETURNING id, name, status")
                .param("name", validatedName(request)), id);
    }

    @PostMapping("/{id}/retire")
    CategoryResponse retire(@PathVariable long id) {
        return update(jdbc.sql("UPDATE categories SET status = 'RETIRED' WHERE id = :id RETURNING id, name, status"), id);
    }

    private CategoryResponse update(JdbcClient.StatementSpec statement, long id) {
        return statement.param("id", id).query(CategoryResponse.class).optional()
                .orElseThrow(CategoryNotFound::new);
    }

    private static String validatedName(NameRequest request) {
        String name = request.name() == null ? "" : request.name().strip();
        if (name.isEmpty()) {
            throw new InvalidName("Enter a category name");
        }
        if (name.indexOf(0) >= 0) {
            throw new InvalidName("Category name must not contain a null character");
        }
        if (name.codePointCount(0, name.length()) > 255) {
            throw new InvalidName("Use at most 255 characters");
        }
        return name;
    }

    @ExceptionHandler(InvalidName.class)
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    ApiError invalidName(InvalidName failure) {
        return new ApiError("VALIDATION_FAILED", "Invalid category name", List.of(new FieldError("name", failure.getMessage())));
    }

    @ExceptionHandler(DuplicateKeyException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    ApiError duplicateName() {
        return new ApiError("CATEGORY_NAME_CONFLICT", "Category name already exists",
                List.of(new FieldError("name", "Choose a different name. Retired names remain reserved.")));
    }

    @ExceptionHandler(CategoryNotFound.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    ApiError notFound() {
        return new ApiError("NOT_FOUND", "Category does not exist", List.of());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiError> invalidBody() {
        return ResponseEntity.badRequest().body(new ApiError("INVALID_REQUEST", "Expected a valid JSON category", List.of()));
    }

    record NameRequest(String name) {}
    record ApiError(String error, String message, List<FieldError> fieldErrors) {}
    record FieldError(String field, String message) {}

    private static class InvalidName extends RuntimeException {
        InvalidName(String message) {
            super(message);
        }
    }

    private static class CategoryNotFound extends RuntimeException {}
}
