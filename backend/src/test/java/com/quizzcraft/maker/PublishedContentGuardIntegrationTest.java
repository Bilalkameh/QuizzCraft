package com.quizzcraft.maker;

import com.fasterxml.jackson.databind.JsonNode;
import com.quizzcraft.QuizzCraftApplication;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * QC-37 (QC-26 finding "Published content lacks a database write guard"). A published revision, its
 * questions and its answer key are immutable in PostgreSQL itself, not only in the maker code, because saved
 * attempts point at those rows (contract §2, REV-01). Drafts stay editable, and publishing a draft still works.
 */
@EnabledIfEnvironmentVariable(named = "QUIZZCRAFT_TEST_DB_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class PublishedContentGuardIntegrationTest {
    private final String schema = "qc37_" + UUID.randomUUID().toString().replace("-", "");
    private final TestRestTemplate http = new TestRestTemplate();
    private String url;
    private JdbcTemplate db;
    private ServletWebServerApplicationContext app;
    private String token;

    @BeforeAll
    void startInNewPostgresSchemaAndSignIn() {
        url = System.getenv("QUIZZCRAFT_TEST_DB_URL");
        var connection = new DriverManagerDataSource(url,
                System.getenv().getOrDefault("QUIZZCRAFT_DB_USER", "quizzcraft"),
                System.getenv().getOrDefault("QUIZZCRAFT_DB_PASSWORD", ""));
        db = new JdbcTemplate(connection);
        db.execute("CREATE SCHEMA " + schema);
        connection.setSchema(schema);
        startApp();
        token = signIn();
    }

    @AfterAll
    void removeTestSchema() {
        if (app != null) {
            app.close();
        }
        if (db != null) {
            db.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "UPDATE quiz_revisions SET title = 'Changed' WHERE id = 1001",
            "UPDATE quiz_revisions SET state = 'DRAFT' WHERE id = 1001",
            "DELETE FROM quiz_revisions WHERE id = 1001",
            "UPDATE questions SET text = 'Changed' WHERE id = 5001",
            "DELETE FROM questions WHERE id = 5003",
            "INSERT INTO questions (revision_id, position, type, text) VALUES (1001, 4, 'TRUE_FALSE', 'Added later')",
            "UPDATE questions SET revision_id = 1001, position = 9 WHERE id = 5201",
            "UPDATE choices SET is_correct = NOT is_correct WHERE id IN (9001, 9002)",
            "UPDATE choices SET text = 'Pluto' WHERE id = 9003",
            "DELETE FROM choices WHERE id = 9003",
            "INSERT INTO choices (question_id, position, text, is_correct) VALUES (5001, 4, 'Earth', false)",
            "INSERT INTO quiz_revisions (quiz_id, number, state, title, category_id, difficulty, published_at) "
                    + "VALUES (101, 9, 'PUBLISHED', 'Born published', 2, 'EASY', NOW())"})
    void databaseRejectsEveryChangeToPublishedContent(String sql) {
        String before = snapshot(1001);
        var failure = assertThrows(DataAccessException.class, () -> db.update(sql));
        assertThat(failure.getMostSpecificCause().getMessage()).contains("immutable");
        assertThat(snapshot(1001)).as("revision 1001 and its answer key are unchanged").isEqualTo(before);
    }

    @Test
    void draftsStayEditableAndRepublishingKeepsTheFirstRevisionIntact() {
        long quiz = request(HttpMethod.POST, "/api/my/quizzes", Map.of(), 201).required("quizId").asLong();
        String draftPath = "/api/my/quizzes/" + quiz + "/draft";
        String publishPath = "/api/my/quizzes/" + quiz + "/publish";

        // Saving a draft twice replaces its questions and choices. The guard must allow that.
        request(HttpMethod.PUT, draftPath, draft("Which planet is red?", 0), 200);
        request(HttpMethod.PUT, draftPath, draft("Which planet is called the Red Planet?", 0), 200);
        long first = request(HttpMethod.POST, publishPath, null, 201).required("revisionId").asLong();
        String firstRevision = snapshot(first);

        // Editing opens a new draft copied from revision 1. Publishing it adds revision 2.
        assertThat(request(HttpMethod.GET, draftPath, null, 200).at("/questions/0/text").asText())
                .isEqualTo("Which planet is called the Red Planet?");
        request(HttpMethod.PUT, draftPath, draft("Which planet has the Great Red Spot?", 1), 200);
        JsonNode second = request(HttpMethod.POST, publishPath, null, 201);
        assertThat(second.required("number").asInt()).isEqualTo(2);

        assertThat(snapshot(first)).as("revision 1's questions and answer key survive republishing")
                .isEqualTo(firstRevision);
        assertThat(snapshot(second.required("revisionId").asLong())).contains("Great Red Spot");
    }

    @Test
    void seedStillLoadsWhenTheAppRestarts() {
        app.close();
        startApp(); // data.sql runs again on the existing schema.
        assertThat(db.queryForObject("""
                SELECT COUNT(*) FROM quiz_revisions WHERE id IN (1001, 902, 903) AND state = 'PUBLISHED'
                """, Integer.class)).isEqualTo(3);
        assertThat(db.queryForObject("SELECT state FROM quiz_revisions WHERE id = 904", String.class))
                .isEqualTo("DRAFT");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM questions WHERE revision_id = 1001", Integer.class))
                .isEqualTo(3);
        token = signIn(); // The signing key is regenerated on restart.
    }

    /** Every stored field of a revision, its questions and its choices, in a stable order. */
    private String snapshot(long revision) {
        List<String> rows = db.queryForList("""
                SELECT r.state || '|' || r.title || '|' || q.id || '|' || q.text || '|' || c.id || '|' || c.text
                       || '|' || c.is_correct
                FROM quiz_revisions r
                JOIN questions q ON q.revision_id = r.id
                JOIN choices c ON c.question_id = q.id
                WHERE r.id = ?
                ORDER BY q.position, c.position
                """, String.class, revision);
        assertThat(rows).as("revision %d has content", revision).isNotEmpty();
        return String.join("\n", rows);
    }

    private static Map<String, Object> draft(String firstQuestion, int correctChoice) {
        return Map.of("title", "Guard check", "description", "QC-37", "categoryId", 2, "difficulty", "EASY",
                "questions", List.of(
                        Map.of("type", "MULTIPLE_CHOICE", "text", firstQuestion, "choices", List.of(
                                Map.of("text", "Mars", "isCorrect", correctChoice == 0),
                                Map.of("text", "Jupiter", "isCorrect", correctChoice == 1))),
                        Map.of("type", "TRUE_FALSE", "text", "The Moon has its own light.", "choices", List.of(
                                Map.of("text", "True", "isCorrect", false),
                                Map.of("text", "False", "isCorrect", true)))));
    }

    private void startApp() {
        app = (ServletWebServerApplicationContext) new SpringApplicationBuilder(QuizzCraftApplication.class)
                .run("--server.port=0", "--spring.datasource.url=" + url, "--spring.datasource.hikari.schema=" + schema);
        // A draft question for the "move a question into a published revision" case.
        db.update("""
                INSERT INTO questions (id, revision_id, position, type, text)
                VALUES (5201, 904, 9, 'TRUE_FALSE', 'Draft-only question') ON CONFLICT DO NOTHING
                """);
    }

    private String signIn() {
        String email = "maker-" + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        request(HttpMethod.POST, "/api/auth/register",
                Map.of("email", email, "displayName", "Maker", "password", password), 201, null);
        return request(HttpMethod.POST, "/api/auth/login", Map.of("email", email, "password", password), 200, null)
                .required("token").asText();
    }

    private JsonNode request(HttpMethod method, String path, Object body, int expected) {
        return request(method, path, body, expected, token);
    }

    private JsonNode request(HttpMethod method, String path, Object body, int expected, String jwt) {
        HttpHeaders headers = new HttpHeaders();
        if (body != null) {
            headers.setContentType(MediaType.APPLICATION_JSON);
        }
        if (jwt != null) {
            headers.setBearerAuth(jwt);
        }
        String address = "http://127.0.0.1:" + app.getWebServer().getPort() + path;
        var response = http.exchange(address, method, new HttpEntity<>(body, headers), JsonNode.class);
        assertThat(response.getStatusCode().value()).as("%s %s", method, path).isEqualTo(expected);
        return response.getBody();
    }
}
