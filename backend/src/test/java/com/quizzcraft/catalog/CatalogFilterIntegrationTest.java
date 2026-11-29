package com.quizzcraft.catalog;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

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
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * QC-38 · signed-out catalog filters on the seeded quizzes (CAT-01, CAT-02, CAT-03, CAT-04, CAT-05).
 * The expected titles are copied from requirements §6.4, not derived from the code under test.
 */
@EnabledIfEnvironmentVariable(named = "QUIZZCRAFT_TEST_DB_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class CatalogFilterIntegrationTest {
    private static final String DRAFT_TITLE = "Moon Basics";

    private final String schema = "qc38_" + UUID.randomUUID().toString().replace("-", "");
    private final TestRestTemplate http = new TestRestTemplate();
    private JdbcTemplate schemaAdmin;
    private ServletWebServerApplicationContext app;

    @BeforeAll
    void startInNewPostgresSchema() {
        String url = System.getenv("QUIZZCRAFT_TEST_DB_URL");
        schemaAdmin = new JdbcTemplate(new DriverManagerDataSource(url,
                System.getenv().getOrDefault("QUIZZCRAFT_DB_USER", "quizzcraft"),
                System.getenv().getOrDefault("QUIZZCRAFT_DB_PASSWORD", "")));
        schemaAdmin.execute("CREATE SCHEMA " + schema);
        app = (ServletWebServerApplicationContext) new SpringApplicationBuilder(QuizzCraftApplication.class)
                .run("--server.port=0", "--spring.datasource.url=" + url, "--spring.datasource.hikari.schema=" + schema);
    }

    @AfterAll
    void removeTestSchema() {
        if (app != null) {
            app.close();
        }
        if (schemaAdmin != null) {
            schemaAdmin.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        }
    }

    // Seeded categories: 1 Geography, 2 Science, 3 Mathematics. Titles are separated by "|".
    @ParameterizedTest(name = "{0}")
    @CsvSource({
            "no filters,                  '',                                             Planets Warm-Up|Rivers and Mountains|Fractions Challenge",
            "Science + Easy + True/False, categoryId=2&difficulty=EASY&format=TRUE_FALSE, Planets Warm-Up",
            "format = Multiple choice,    format=MULTIPLE_CHOICE,                         Planets Warm-Up|Fractions Challenge",
            "format = True/False,         format=TRUE_FALSE,                              Planets Warm-Up|Rivers and Mountains",
            "difficulty = Medium,         difficulty=MEDIUM,                              Rivers and Mountains",
            "Geography + Medium,          categoryId=1&difficulty=MEDIUM,                 Rivers and Mountains",
            "Mathematics + Hard,          categoryId=3&difficulty=HARD,                   Fractions Challenge",
            "Science + Hard (no match),   categoryId=2&difficulty=HARD,                   ''"
    })
    void filtersReturnExactlyTheExpectedTitles(String scenario, String query, String expected) {
        List<String> titles = expected.isEmpty() ? List.of() : Arrays.asList(expected.split("\\|"));
        assertThat(titles(query)).as(scenario).containsExactlyInAnyOrderElementsOf(titles);
    }

    @Test
    void privateDraftIsAbsentFromEveryFilterCombination() {
        // Precondition: the seeded draft exists and would match Science + Easy + True/False if it leaked.
        assertThat(schemaAdmin.queryForObject("SELECT state FROM " + schema + ".quiz_revisions WHERE title = ?",
                String.class, DRAFT_TITLE)).isEqualTo("DRAFT");
        for (String category : List.of("", "categoryId=1", "categoryId=2", "categoryId=3")) {
            for (String difficulty : List.of("", "difficulty=EASY", "difficulty=MEDIUM", "difficulty=HARD")) {
                for (String format : List.of("", "format=MULTIPLE_CHOICE", "format=TRUE_FALSE")) {
                    String query = String.join("&", category, difficulty, format);
                    assertThat(titles(query)).as(query).doesNotContain(DRAFT_TITLE).doesNotHaveDuplicates();
                }
            }
        }
        assertThat(http.getForEntity(url("/api/quizzes/104"), String.class).getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void cardShowsTheFieldsAgreedInTheContract() {
        JsonNode items = get("categoryId=2&format=TRUE_FALSE").required("items");
        assertThat(items.size()).isOne();
        JsonNode card = items.get(0);
        assertThat(card.fieldNames()).toIterable().containsExactlyInAnyOrder("quizId", "revisionId", "title",
                "description", "category", "difficulty", "format", "questionCount");
        assertThat(card.required("quizId").asLong()).isEqualTo(101);
        assertThat(card.required("revisionId").asLong()).isEqualTo(1001);
        assertThat(card.required("title").asText()).isEqualTo("Planets Warm-Up");
        assertThat(card.required("description").asText()).isEqualTo("Three quick questions about our solar system.");
        assertThat(card.required("category").required("name").asText()).isEqualTo("Science");
        assertThat(card.required("difficulty").asText()).isEqualTo("EASY");
        assertThat(card.required("format").asText()).isEqualTo("MIXED");
        assertThat(card.required("questionCount").asInt()).isEqualTo(3);
    }

    private List<String> titles(String query) {
        return get(query).required("items").findValuesAsText("title");
    }

    private JsonNode get(String query) {
        var response = http.getForEntity(url("/api/quizzes?" + query), JsonNode.class);
        assertThat(response.getStatusCode().value()).as(query).isEqualTo(200);
        return response.getBody();
    }

    private String url(String path) {
        return "http://127.0.0.1:" + app.getWebServer().getPort() + path;
    }
}
