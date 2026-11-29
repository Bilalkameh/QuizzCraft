package com.quizzcraft.admin;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AdminQuizController {
    private final QuizModerationRepository quizzes;

    AdminQuizController(QuizModerationRepository quizzes) {
        this.quizzes = quizzes;
    }

    @DeleteMapping("/api/admin/quizzes/{quizId}")
    ResponseEntity<?> remove(@PathVariable long quizId) {
        if (quizzes.removePublishedQuiz(quizId)) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of(
                "error", "QUIZ_NOT_FOUND", "message", "Published quiz not found", "fieldErrors", List.of()));
    }
}
