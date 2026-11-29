package com.quizzcraft.admin;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class QuizModerationRepository {
    private final JdbcClient jdbc;

    QuizModerationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean removePublishedQuiz(long quizId) {
        // This UPDATE conflicts with the quiz-row lock held while a player submits an attempt.
        return jdbc.sql("""
                UPDATE quizzes SET status = 'REMOVED'
                WHERE id = :quizId AND latest_published_revision_id IS NOT NULL
                """).param("quizId", quizId).update() == 1;
    }
}
