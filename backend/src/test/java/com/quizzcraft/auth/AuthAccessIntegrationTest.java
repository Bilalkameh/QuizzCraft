package com.quizzcraft.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.quizzcraft.QuizzCraftApplication;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.parallel.Execution;
import org.junit.jupiter.api.parallel.ExecutionMode;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import javax.sql.DataSource;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@EnabledIfEnvironmentVariable(named = "QUIZZCRAFT_TEST_DB_URL", matches = ".+")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@Execution(ExecutionMode.SAME_THREAD)
class AuthAccessIntegrationTest {
    private static final String PASSWORD = UUID.randomUUID().toString();
    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper json = new ObjectMapper();
    private final String schema = "qc21_test_" + UUID.randomUUID().toString().replace("-", "");
    private JdbcTemplate database;
    private ServletWebServerApplicationContext app;

    @BeforeAll
    void startInIsolatedSchema() {
        var connection = new DriverManagerDataSource(System.getenv("QUIZZCRAFT_TEST_DB_URL"),
                System.getenv().getOrDefault("QUIZZCRAFT_DB_USER", "quizzcraft"),
                System.getenv().getOrDefault("QUIZZCRAFT_DB_PASSWORD", ""));
        var admin = new JdbcTemplate(connection);
        admin.execute("CREATE SCHEMA " + schema);
        database = admin;
        startApp();
    }

    private void startApp() {
        app = (ServletWebServerApplicationContext) new SpringApplicationBuilder(QuizzCraftApplication.class)
                .run("--server.port=0", "--spring.datasource.url=" + System.getenv("QUIZZCRAFT_TEST_DB_URL"),
                        "--spring.datasource.hikari.schema=" + schema);
    }

    @AfterAll
    void removeTestSchema() {
        if (app != null) {
            app.close();
        }
        if (database != null) {
            database.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    @Test
    void registerSignOutAndSignBackInAfterServerRestart() throws Exception {
        String email = email();
        JsonNode user = register(email).expect(201);
        assertThat(user.path("id").asLong()).isPositive();
        assertThat(user.path("email").asText()).isEqualTo(email);
        assertThat(user.path("displayName").asText()).isEqualTo("Test Player");
        assertThat(user.path("role").asText()).isEqualTo("USER");
        assertThat(user.has("password") || user.has("passwordHash") || user.has("password_hash")).isFalse();

        String storedHash = app.getBean(JdbcTemplate.class).queryForObject(
                "select password_hash from users where id = ?", String.class, user.get("id").asLong());
        assertThat(storedHash).isNotBlank().isNotEqualTo(PASSWORD);
        JsonNode session = login(email, PASSWORD).expect(200);
        assertThat(session.get("user")).isEqualTo(user);
        String token = session.path("token").asText();
        assertThat(token).isNotBlank();
        assertThat(request("GET", "/api/auth/me", null, token).expect(200)).isEqualTo(user);
        request("POST", "/api/auth/logout", null, token).expect(204);
        request("GET", "/api/auth/me", null, null).expect(401);

        app.close();
        startApp();
        JsonNode nextSession = login(email, PASSWORD).expect(200);
        assertThat(request("GET", "/api/auth/me", null, nextSession.get("token").asText()).expect(200))
                .isEqualTo(user);
    }

    @Test
    void duplicateRegistrationReturnsConflictAndPostgresEnforcesUniqueness() throws Exception {
        String email = email();
        register(email).expect(201);
        JsonNode duplicate = register(" " + email.toUpperCase(Locale.ROOT) + " ").expect(409);
        assertThat(duplicate.path("error").asText()).isEqualTo("EMAIL_TAKEN");
        JdbcTemplate jdbc = app.getBean(JdbcTemplate.class);
        assertThat(jdbc.queryForObject("select count(*) from users where email = ?", Integer.class, email))
                .isEqualTo(1);
        assertThatThrownBy(() -> jdbc.update("""
                insert into users (email, display_name, password_hash, role)
                select email, display_name, password_hash, role from users where email = ?
                """, email)).isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void incompleteRegistrationReturnsFieldErrorsWithoutSavingTheAccount() throws Exception {
        String email = email();
        JsonNode errors = request("POST", "/api/auth/register",
                Map.of("email", email, "password", "", "displayName", " "), null).expect(422);
        assertThat(errors.path("error").asText()).isEqualTo("VALIDATION_FAILED");
        assertThat(errors.path("fieldErrors").findValuesAsText("field")).contains("displayName", "password");
        JsonNode invalidName = request("POST", "/api/auth/register",
                Map.of("email", email, "password", PASSWORD, "displayName", "Player" + (char) 0), null)
                .expect(422);
        assertThat(invalidName.path("fieldErrors").findValuesAsText("field")).contains("displayName");
        JsonNode invalidEmail = register("invalid" + (char) 0 + "@example.test").expect(422);
        assertThat(invalidEmail.path("fieldErrors").findValuesAsText("field")).contains("email");
        login(email, PASSWORD).expect(401);
        register(email).expect(201);
    }

    @Test
    void wrongPasswordAndUnknownAccountHaveTheSamePublicError() throws Exception {
        String email = email();
        register(email).expect(201);
        JsonNode wrongPassword = login(email, UUID.randomUUID().toString()).expect(401);
        JsonNode unknownAccount = login(email(), PASSWORD).expect(401);
        assertThat(wrongPassword.path("error").asText()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(wrongPassword.path("message").asText()).isNotBlank();
        assertThat(unknownAccount.path("error")).isEqualTo(wrongPassword.get("error"));
        assertThat(unknownAccount.path("message")).isEqualTo(wrongPassword.get("message"));
        assertThat(wrongPassword.has("token") || unknownAccount.has("token")).isFalse();
        JsonNode invalidEmail = login("invalid" + (char) 0 + "@example.test", PASSWORD).expect(401);
        assertThat(invalidEmail.path("error")).isEqualTo(wrongPassword.get("error"));
        assertThat(invalidEmail.path("message")).isEqualTo(wrongPassword.get("message"));
    }

    // QC-40: BCrypt reads only 72 bytes, so a longer password must be refused instead of being cut short.
    @Test
    void passwordLimitCountsBytesAndIsNeverTruncated() throws Exception {
        String email = email();
        for (String tooLong : List.of("a".repeat(73), "\u00e9".repeat(37))) {
            JsonNode error = registerWith(email, tooLong).expect(422);
            assertThat(error.path("error").asText()).isEqualTo("VALIDATION_FAILED");
            assertThat(error.path("fieldErrors").findValuesAsText("field")).containsExactly("password");
        }
        String longest = "\u00e9".repeat(36); // 36 characters, 72 bytes
        registerWith(email, longest).expect(201);
        login(email, longest).expect(200);
        assertThat(login(email, longest + "x").expect(401).path("error").asText()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void incompleteOrOversizedSignInGetsTheSamePublicErrorAsAWrongPassword() throws Exception {
        String email = email();
        register(email).expect(201);
        JsonNode wrongPassword = login(email, UUID.randomUUID().toString()).expect(401);
        for (Map<String, String> body : List.of(Map.<String, String>of(), Map.of("email", email),
                Map.of("password", PASSWORD), Map.of("email", " ", "password", PASSWORD),
                Map.of("email", email, "password", " "), Map.of("email", "a".repeat(321), "password", PASSWORD))) {
            assertThat(request("POST", "/api/auth/login", body, null).expect(401)).isEqualTo(wrongPassword);
        }
        assertThat(request("POST", "/api/auth/register", Map.of(), null).expect(422).path("fieldErrors")
                .findValuesAsText("field")).containsOnly("email", "password", "displayName");
        assertThat(request("POST", "/api/auth/login", List.of(), null).expect(400).path("error").asText())
                .isEqualTo("INVALID_REQUEST");
    }

    @Test
    void visitorsCanBrowseButCannotCreatePlaySubmitOrReadHistory() throws Exception {
        JsonNode catalog = request("GET", "/api/quizzes", null, null).expect(200);
        assertThat(catalog.path("items").isArray()).isTrue();
        assertThat(catalog.path("items").findValuesAsText("title")).contains("Planets Warm-Up");
        request("GET", "/api/quizzes/101", null, null).expect(200);
        request("GET", "/api/categories", null, null).expect(200);
        request("POST", "/api/my/quizzes", Map.of(), null).expect(401);
        request("GET", "/api/quizzes/101/play", null, null).expect(401);
        request("POST", "/api/revisions/1001/attempts", Map.of(), null).expect(401);
        request("GET", "/api/me/attempts", null, null).expect(401);
        request("GET", "/api/attempts/1", null, null).expect(401);
        request("POST", "/api/auth/logout", null, null).expect(401);
    }

    @Test
    void registrationIgnoresAdminRoleAndIdentityComesFromTheToken() throws Exception {
        String email = email();
        JsonNode user = request("POST", "/api/auth/register",
                Map.of("email", email, "displayName", "Maker", "password", PASSWORD, "role", "ADMIN"), null)
                .expect(201);
        assertThat(user.path("role").asText()).isEqualTo("USER");
        String token = login(email, PASSWORD).expect(200).get("token").asText();
        JsonNode other = register(email()).expect(201);
        assertThat(other.get("id")).isNotEqualTo(user.get("id"));
        JsonNode me = request("GET", "/api/auth/me?userId=" + other.get("id").asLong(), null, token)
                .expect(200);
        assertThat(me).isEqualTo(user);
        request("POST", "/api/admin/categories", Map.of("name", "Example"), token).expect(403);
    }

    @Test
    void adminCategoryValidationAndAuthorization() throws Exception {
        String admin = adminToken();
        String user = makerToken(email());
        String categories = "/api/admin/categories";
        String name = "QC-34 Validation";
        var body = Map.of("name", name);
        long id = request("POST", categories, body, admin).expect(201).required("id").asLong();
        String category = categories + "/" + id;

        for (String token : new String[]{user, null}) {
            int status = token == null ? 401 : 403;
            String error = token == null ? "UNAUTHORIZED" : "FORBIDDEN";
            assertThat(request("POST", categories, body, token).expect(status).path("error").asText()).isEqualTo(error);
            assertThat(request("PATCH", category, body, token).expect(status).path("error").asText()).isEqualTo(error);
            assertThat(request("POST", category + "/retire", null, token).expect(status).path("error").asText())
                    .isEqualTo(error);
        }

        assertThat(request("POST", categories, Map.of("name", " \t "), admin).expect(422)
                .findValuesAsText("field")).containsExactly("name");
        request("PATCH", category, Map.of("name", ""), admin).expect(422);
        // QC-40: PostgreSQL text cannot hold a null character, so this is a validation error and not a crash.
        var nullCharacter = Map.of("name", "Null" + (char) 0 + "character");
        for (Reply reply : List.of(request("POST", categories, nullCharacter, admin),
                request("PATCH", category, nullCharacter, admin))) {
            assertThat(reply.expect(422).findValuesAsText("field")).containsExactly("name");
        }
        request("POST", categories, Map.of("name", "a".repeat(256)), admin).expect(422);
        assertThat(request("POST", categories, Map.of("name", " " + name + " "), admin).expect(409)
                .path("error").asText()).isEqualTo("CATEGORY_NAME_CONFLICT");
        request("PATCH", category, Map.of("name", "Geography"), admin).expect(409);
        request("PATCH", categories + "/" + Long.MAX_VALUE, body, admin).expect(404);
        request("POST", categories + "/" + Long.MAX_VALUE + "/retire", null, admin).expect(404);

        request("POST", category + "/retire", null, admin).expect(200);
        request("POST", categories, body, admin).expect(409);
        request("PATCH", categories + "/1", body, admin).expect(409);
    }

    @Test
    void retiredCategoryStaysWithItsPublicationAndBlocksMakerWrites() throws Exception {
        String admin = adminToken();
        String maker = makerToken(email());
        String categories = "/api/admin/categories";
        JsonNode created = request("POST", categories, Map.of("name", "  QC-34 History  "), admin).expect(201);
        long id = created.required("id").asLong();
        assertThat(created.required("name").asText()).isEqualTo("QC-34 History");
        assertThat(created.required("status").asText()).isEqualTo("ACTIVE");

        String quizzes = "/api/my/quizzes";
        long quizId = request("POST", quizzes, Map.of(), maker).expect(201).required("quizId").asLong();
        String draft = quizzes + "/" + quizId + "/draft";
        String publish = quizzes + "/" + quizId + "/publish";
        var input = (ObjectNode) json.readTree("""
                {"title":"QC-34 existing quiz","difficulty":"EASY","questions":[
                  {"type":"TRUE_FALSE","text":"History studies the past.","choices":[
                    {"text":"True","isCorrect":true},{"text":"False","isCorrect":false}]}]}
                """);
        input.put("categoryId", id);
        request("PUT", draft, input, maker).expect(200);
        long revisionId = request("POST", publish, null, maker).expect(201).required("revisionId").asLong();
        // Materialize the next draft while the category is still active.
        request("PUT", draft, input, maker).expect(200);

        String category = categories + "/" + id;
        JsonNode renamed = request("PATCH", category, Map.of("name", "  QC-34 World History  "), admin).expect(200);
        assertThat(renamed.required("id").asLong()).isEqualTo(id);
        assertThat(renamed.required("name").asText()).isEqualTo("QC-34 World History");
        String detail = "/api/quizzes/" + quizId;
        assertThat(request("GET", detail, null, null).expect(200).required("category")).isEqualTo(renamed);

        JsonNode retired = request("POST", category + "/retire", null, admin).expect(200);
        assertThat(retired.required("id").asLong()).isEqualTo(id);
        assertThat(retired.required("name")).isEqualTo(renamed.required("name"));
        assertThat(retired.required("status").asText()).isEqualTo("RETIRED");
        assertThat(request("POST", category + "/retire", null, admin).expect(200)).isEqualTo(retired);
        assertThat(request("GET", "/api/categories", null, null).expect(200)).contains(retired);

        JsonNode publication = request("GET", detail, null, null).expect(200);
        assertThat(publication.required("category")).isEqualTo(retired);
        assertThat(publication.required("revisionId").asLong()).isEqualTo(revisionId);
        assertThat(request("GET", "/api/quizzes?categoryId=" + id, null, null).expect(200).required("items"))
                .containsExactly(publication);
        JsonNode play = request("GET", detail + "/play", null, maker).expect(200);
        assertThat(play.required("revisionId").asLong()).isEqualTo(revisionId);
        request("POST", "/api/revisions/" + revisionId + "/attempts", Map.of("answers", List.of()), maker).expect(201);

        long newQuiz = request("POST", quizzes, Map.of(), maker).expect(201).required("quizId").asLong();
        JsonNode saveError = request("PUT", quizzes + "/" + newQuiz + "/draft", input, maker).expect(422);
        JsonNode publishError = request("POST", publish, null, maker).expect(422);
        for (JsonNode error : List.of(saveError, publishError)) {
            assertThat(error.findValuesAsText("field")).containsExactly("categoryId");
            assertThat(error.required("fieldErrors").get(0).required("message").asText()).isEqualTo("Category is retired");
        }
        assertThat(request("GET", detail, null, null).expect(200)).isEqualTo(publication);
    }

    private String adminToken() {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("quizzcraft").subject("1")
                .claim("role", "ADMIN").issuedAt(now).expiresAt(now.plusSeconds(60)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return app.getBean(JwtEncoder.class).encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    @Test
    void invalidExpiredAndDamagedTokensCannotOpenPrivateRoutes() throws Exception {
        String email = email();
        JsonNode user = register(email).expect(201);
        String token = login(email, PASSWORD).expect(200).get("token").asText();
        request("GET", "/api/auth/me", null, token).expect(200);
        String[] parts = token.split("\\.");
        assertThat(parts.length).isEqualTo(3);
        String badSignature = (parts[2].startsWith("a") ? "b" : "a") + parts[2].substring(1);
        request("GET", "/api/auth/me", null, parts[0] + "." + parts[1] + "." + badSignature).expect(401);
        request("GET", "/api/me/attempts", null, "invalid-token").expect(401);

        // Use the same test issuer and key so expiry is the only reason for rejection.
        Instant past = Instant.now().minusSeconds(600);
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer("quizzcraft").subject(user.get("id").asText())
                .claim("role", "USER").issuedAt(past).expiresAt(past.plusSeconds(60)).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        String expired = app.getBean(JwtEncoder.class).encode(JwtEncoderParameters.from(header, claims))
                .getTokenValue();
        request("GET", "/api/auth/me", null, expired).expect(401);
    }

    @Test
    void makerDraftIsPrivateAndOnlyOwnerCanReadOrChangeIt() throws Exception {
        String ownerEmail = email();
        String owner = makerToken(ownerEmail);
        String other = makerToken(email());
        String quizzes = "/api/my/quizzes";
        long quizId = request("POST", quizzes, Map.of(), owner).expect(201).path("quizId").asLong();
        String draft = quizzes + "/" + quizId + "/draft";
        String publish = quizzes + "/" + quizId + "/publish";
        assertThat(request("GET", draft, null, owner).expect(200).path("questions").isEmpty()).isTrue();

        var incomplete = json.createObjectNode().put("title", "").put("description", "Private draft");
        incomplete.putNull("categoryId").putNull("difficulty").putArray("questions");
        JsonNode saved = request("PUT", draft, incomplete, owner).expect(200);
        request("POST", "/api/auth/logout", null, owner).expect(204);
        owner = login(ownerEmail, PASSWORD).expect(200).path("token").asText();
        assertThat(request("GET", draft, null, owner).expect(200)).isEqualTo(saved);
        assertThat(saved.path("description").asText()).isEqualTo("Private draft");
        assertThat(request("GET", quizzes, null, owner).expect(200).findValuesAsText("quizId"))
                .containsExactly(Long.toString(quizId));
        assertThat(request("GET", quizzes, null, other).expect(200).path("items").isEmpty()).isTrue();
        assertThat(request("GET", "/api/quizzes", null, null).expect(200).findValuesAsText("quizId"))
                .doesNotContain(Long.toString(quizId));
        request("GET", "/api/quizzes/" + quizId, null, null).expect(404);

        request("GET", quizzes, null, null).expect(401);
        request("POST", quizzes, Map.of(), null).expect(401);
        request("GET", draft, null, null).expect(401);
        request("PUT", draft, incomplete, null).expect(401);
        request("POST", publish, null, null).expect(401);
        request("GET", draft, null, other).expect(403);
        request("PUT", draft, Map.of(), other).expect(403);
        request("POST", publish, null, other).expect(403);
        assertThat(request("GET", draft, null, owner).expect(200)).isEqualTo(saved);
        JsonNode errors = request("POST", publish, null, owner).expect(422);
        assertThat(errors.path("error").asText()).isEqualTo("VALIDATION_FAILED");
        assertThat(errors.findValuesAsText("field")).containsExactlyInAnyOrder(
                "title", "categoryId", "difficulty", "questions");
        assertThat(request("GET", draft, null, owner).expect(200)).isEqualTo(saved);
        request("GET", "/api/quizzes/" + quizId, null, null).expect(404);
    }

    @Test
    void publicationPointerRejectsInvalidTargetsAndTargetChanges() throws Exception {
        var jdbc = app.getBean(JdbcTemplate.class);
        String owner = makerToken(email());
        long quiz = request("POST", "/api/my/quizzes", Map.of(), owner).expect(201).required("quizId").asLong();
        assertThat(jdbc.queryForObject("SELECT latest_published_revision_id FROM quizzes WHERE id = ?", Long.class, quiz))
                .isNull();
        long draft = jdbc.queryForObject("SELECT id FROM quiz_revisions WHERE quiz_id = ?", Long.class, quiz);
        assertPointerViolation(() -> jdbc.update(
                "UPDATE quizzes SET latest_published_revision_id = ? WHERE id = ?", draft, quiz));
        assertPointerViolation(() -> jdbc.update(
                "UPDATE quizzes SET latest_published_revision_id = 1001 WHERE id = ?", quiz));
      
        // QC-37: the published-content guard refuses these before the foreign key is checked.
        assertPublishedGuard(() -> jdbc.update("UPDATE quiz_revisions SET state = 'DRAFT' WHERE id = 1001"));
        assertPublishedGuard(() -> jdbc.update("UPDATE quiz_revisions SET quiz_id = ? WHERE id = 1001", quiz));
      
        // The quiz still has no pointer, and the previously published seed still opens.
        assertThat(jdbc.queryForObject("SELECT latest_published_revision_id FROM quizzes WHERE id = ?", Long.class, quiz))
                .isNull();
        assertThat(request("GET", "/api/quizzes/101", null, null).expect(200).required("revisionId").asLong())
                .isEqualTo(1001);
    }

    private static void assertPublishedGuard(Runnable update) {
        assertThatThrownBy(update::run).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("Published revision 1001 is immutable");
    }

    private static void assertPointerViolation(Runnable update) {
        assertThatThrownBy(update::run).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("quizzes_latest_publication_fk");
    }

    private static void assertPublishedRevisionChangeRefused(Runnable update) {
        assertThatThrownBy(update::run).isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageMatching("(?s).*(quizzes_latest_publication_fk|Published revision \\d+ is immutable).*");
    }

    @Test
    void makerPublishesInOrderAndPreservesThePreviouslyPublishedRows() throws Exception {
        String owner = makerToken(email());
        String other = makerToken(email());
        String quizzes = "/api/my/quizzes";
        long quizId = request("POST", quizzes, Map.of(), owner).expect(201).path("quizId").asLong();
        String draft = quizzes + "/" + quizId + "/draft";
        String publish = quizzes + "/" + quizId + "/publish";
        String detail = "/api/quizzes/" + quizId;
        var jdbc = app.getBean(JdbcTemplate.class);
        long categoryId = jdbc.queryForObject("INSERT INTO categories (name) VALUES (?) RETURNING id",
                Long.class, "Maker test " + quizId);
        var body = (ObjectNode) json.readTree("""
                {"title":"First publication","difficulty":"EASY","questions":[
                  {"type":"MULTIPLE_CHOICE","text":"Pick A","choices":[
                    {"text":"A","isCorrect":true},{"text":"B","isCorrect":false}]},
                  {"type":"TRUE_FALSE","text":"A statement","choices":[
                    {"text":"False","isCorrect":false},{"text":"True","isCorrect":false}]}]}
                """);
        body.put("categoryId", Long.MAX_VALUE);
        assertThat(request("PUT", draft, body, owner).expect(422).findValuesAsText("field"))
                .containsExactly("categoryId");
        body.put("categoryId", categoryId);
        var questions = body.withArray("questions");
        questions.addObject().put("type", "MULTIPLE_CHOICE").put("text", "Choices to add later").putArray("choices");
        JsonNode withEmptyChoices = request("PUT", draft, body, owner).expect(200);
        assertThat(request("GET", draft, null, owner).expect(200)).isEqualTo(withEmptyChoices);
        assertThat(withEmptyChoices.at("/questions/2/choices")).isEmpty();
        questions.remove(2);
        request("PUT", draft, body, owner).expect(200);
        assertThat(request("POST", publish, null, owner).expect(422).findValuesAsText("field"))
                .containsExactly("questions[1].choices");
        // QC-38: two correct choices are as invalid as none, for both question types (MAKE-03).
        var secondChoice = (ObjectNode) body.at("/questions/0/choices/1");
        var falseChoice = (ObjectNode) body.at("/questions/1/choices/0");
        var trueChoice = (ObjectNode) body.at("/questions/1/choices/1");
        for (var choice : List.of(secondChoice, falseChoice, trueChoice)) {
            choice.put("isCorrect", true);
        }
        request("PUT", draft, body, owner).expect(200);
        assertThat(request("POST", publish, null, owner).expect(422).findValuesAsText("field"))
                .containsExactly("questions[0].choices", "questions[1].choices");
        request("GET", detail, null, null).expect(404);
        secondChoice.put("isCorrect", false);
        trueChoice.put("isCorrect", false);
        JsonNode saved = request("PUT", draft, body, owner).expect(200);
        assertThat(saved.at("/questions/1/choices").findValuesAsText("text")).containsExactly("True", "False");
        assertThat(saved.at("/questions/1/choices/1/isCorrect").asBoolean()).isTrue();
        jdbc.update("UPDATE categories SET status = 'RETIRED' WHERE id = ?", categoryId);
        assertThat(request("PUT", draft, body, owner).expect(422).findValuesAsText("field"))
                .containsExactly("categoryId");
        assertThat(request("POST", publish, null, owner).expect(422).findValuesAsText("field"))
                .containsExactly("categoryId");
        jdbc.update("UPDATE categories SET status = 'ACTIVE' WHERE id = ?", categoryId);

        JsonNode first = request("POST", publish, null, owner).expect(201);
        long firstId = first.path("revisionId").asLong();
        assertThat(first.path("number").asInt()).isEqualTo(1);
        JsonNode catalogDetail = request("GET", detail, null, null).expect(200);
        assertThat(catalogDetail.path("revisionId").asLong()).isEqualTo(firstId);
        assertThat(catalogDetail.path("format").asText()).isEqualTo("MIXED");
        assertThat(catalogDetail.findValues("isCorrect")).isEmpty();
        assertCatalogContains(catalogDetail);
        JsonNode summary = request("GET", quizzes, null, owner).expect(200).at("/items/0");
        assertThat(summary.path("hasDraft").asBoolean()).isFalse();
        assertThat(summary.at("/published/number").asInt()).isEqualTo(1);
        assertThat(summary.at("/published/publishedAt").asText()).isNotBlank();
        var originalRows = revisionRows(jdbc, firstId);

        try (var callers = Executors.newFixedThreadPool(2)) {
            var firstOpen = callers.submit(() -> request("GET", draft, null, owner).expect(200));
            var secondOpen = callers.submit(() -> request("GET", draft, null, owner).expect(200));
            assertThat(firstOpen.get()).isEqualTo(saved);
            assertThat(secondOpen.get()).isEqualTo(saved);
        }
        long draftId = jdbc.queryForObject("SELECT id FROM quiz_revisions WHERE quiz_id = ? AND state = 'DRAFT'",
                Long.class, quizId);
        var copiedRows = revisionRows(jdbc, draftId);
        assertThat(copiedRows).hasSameSizeAs(originalRows);
        assertThat(copiedRows.stream().map(row -> row.get("question_id")).toList())
                .doesNotContainAnyElementsOf(originalRows.stream().map(row -> row.get("question_id")).toList());
        assertThat(copiedRows.stream().map(row -> row.get("choice_id")).toList())
                .doesNotContainAnyElementsOf(originalRows.stream().map(row -> row.get("choice_id")).toList());

        body.put("title", "Latest publication");
        ((ObjectNode) body.at("/questions/0")).put("text", "Changed question");
        JsonNode latestDraft = request("PUT", draft, body, owner).expect(200);
        request("GET", draft, null, other).expect(403);
        request("PUT", draft, Map.of(), other).expect(403);
        request("POST", publish, null, other).expect(403);
        assertThat(request("GET", draft, null, owner).expect(200)).isEqualTo(latestDraft);

        jdbc.update("UPDATE categories SET status = 'RETIRED' WHERE id = ?", categoryId);
        assertThat(request("POST", publish, null, owner).expect(422).findValuesAsText("field"))
                .containsExactly("categoryId");
        assertThat(request("GET", draft, null, owner).expect(200)).isEqualTo(latestDraft);
        jdbc.update("UPDATE categories SET status = 'ACTIVE' WHERE id = ?", categoryId);
        assertThat(request("GET", detail, null, null).expect(200)).isEqualTo(catalogDetail);
        assertCatalogContains(catalogDetail);

        assertThat(jdbc.queryForList("SELECT id FROM quiz_revisions WHERE quiz_id = ? AND state = 'DRAFT'",
                Long.class, quizId)).containsExactly(draftId);
        JsonNode second;
        try (var callers = Executors.newFixedThreadPool(2)) {
            var dataSource = app.getBean(DataSource.class);
            Future<Reply> firstPublish;
            Future<Reply> secondPublish;
            try (var gate = dataSource.getConnection();
                 var statement = gate.prepareStatement("SELECT pg_backend_pid() FROM quizzes WHERE id = ? FOR UPDATE")) {
                gate.setAutoCommit(false);
                statement.setLong(1, quizId);
                try (var row = statement.executeQuery()) {
                    assertThat(row.next()).isTrue();
                    int blockerPid = row.getInt(1);
                    firstPublish = callers.submit(() -> request("POST", publish, null, owner));
                    secondPublish = callers.submit(() -> request("POST", publish, null, owner));
                    // The second waiter can queue behind the first rather than directly behind the gate.
                    await().alias("both publish requests waiting on the quiz lock").atMost(10, SECONDS).until(() ->
                            jdbc.queryForObject("""
                                    WITH RECURSIVE waiters(pid) AS (
                                        SELECT ?
                                        UNION
                                        SELECT activity.pid FROM pg_stat_activity activity JOIN waiters blocker
                                            ON blocker.pid = ANY(pg_blocking_pids(activity.pid))
                                        WHERE activity.datname = current_database()
                                    )
                                    SELECT count(*) FROM waiters
                                    WHERE pid <> ?
                                    """, Integer.class, blockerPid, blockerPid) == 2);
                } finally {
                    gate.rollback();
                }
            }
            Reply one = firstPublish.get(10, SECONDS);
            Reply two = secondPublish.get(10, SECONDS);
            assertThat(List.of(one.status(), two.status())).containsExactlyInAnyOrder(201, 422);
            second = (one.status() == 201 ? one : two).body();
            assertThat((one.status() == 422 ? one : two).body().findValuesAsText("field")).containsExactly("draft");
        }
        assertThat(second.path("number").asInt()).isEqualTo(2);
        assertThat(second.path("revisionId").asLong()).isEqualTo(draftId);
        assertThat(jdbc.queryForList("""
                SELECT id FROM quiz_revisions WHERE quiz_id = ? AND state = 'PUBLISHED' ORDER BY number
                """, Long.class, quizId)).containsExactly(firstId, draftId);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM quiz_revisions WHERE quiz_id = ?", Integer.class, quizId))
                .isEqualTo(2);
        JsonNode latestDetail = request("GET", detail, null, null).expect(200);
        assertThat(latestDetail.path("title").asText()).isEqualTo("Latest publication");
        assertThat(latestDetail.path("revisionId").asLong()).isEqualTo(second.path("revisionId").asLong());
        assertCatalogContains(latestDetail);
        assertThat(revisionRows(jdbc, firstId)).isEqualTo(originalRows);
    }

    @Test
    void startupDoesNotRestoreQuestionsRemovedFromTheSeedDraft() throws Exception {
        String owner = makerToken(email());
        long ownerId = request("GET", "/api/auth/me", null, owner).expect(200).path("id").asLong();
        var jdbc = app.getBean(JdbcTemplate.class);
        jdbc.update("UPDATE quizzes SET owner_id = ? WHERE id = 104", ownerId);
        String draftUrl = "/api/my/quizzes/104/draft";
        var draft = (ObjectNode) request("GET", draftUrl, null, owner).expect(200);
        assertThat(draft.withArray("questions").size()).isEqualTo(2);
        draft.withArray("questions").remove(1);
        request("PUT", draftUrl, draft, owner).expect(200);
        long revisionId = request("POST", "/api/my/quizzes/104/publish", null, owner)
                .expect(201).path("revisionId").asLong();
        var rows = revisionRows(jdbc, revisionId);
        assertThat(rows).hasSize(2);

        app.close();
        startApp();

        assertThat(revisionRows(app.getBean(JdbcTemplate.class), revisionId)).isEqualTo(rows);
        assertThat(request("GET", "/api/quizzes/104", null, null).expect(200).path("questionCount").asInt())
                .isEqualTo(1);
    }

    private String makerToken(String email) throws Exception {
        register(email).expect(201);
        return login(email, PASSWORD).expect(200).path("token").asText();
    }

    private void assertCatalogContains(JsonNode detail) throws Exception {
        var items = request("GET", "/api/quizzes", null, null).expect(200).path("items");
        assertThat(items).contains(detail);
    }

    private static List<Map<String, Object>> revisionRows(JdbcTemplate jdbc, long revisionId) {
        return jdbc.queryForList("""
                SELECT q.id AS question_id, q.position AS question_position, q.type, q.text AS question_text,
                       c.id AS choice_id, c.position AS choice_position, c.text AS choice_text, c.is_correct
                FROM questions q JOIN choices c ON c.question_id = q.id
                WHERE q.revision_id = ? ORDER BY q.position, c.position
                """, revisionId);
    }

    private static String email() {
        return "qc21-" + UUID.randomUUID() + "@example.test";
    }

    private Reply register(String email) throws Exception {
        return registerWith(email, PASSWORD);
    }

    private Reply registerWith(String email, String password) throws Exception {
        return request("POST", "/api/auth/register",
                Map.of("email", email, "displayName", "Test Player", "password", password), null);
    }

    private Reply login(String email, String password) throws Exception {
        return request("POST", "/api/auth/login", Map.of("email", email, "password", password), null);
    }

    private Reply request(String method, String path, Object payload, String token) throws Exception {
        URI uri = URI.create("http://127.0.0.1:" + app.getWebServer().getPort() + path);
        var builder = HttpRequest.newBuilder(uri);
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        var body = HttpRequest.BodyPublishers.noBody();
        if (payload != null) {
            body = HttpRequest.BodyPublishers.ofString(json.writeValueAsString(payload));
            builder.header("Content-Type", "application/json");
        }
        var response = http.send(builder.method(method, body).build(), HttpResponse.BodyHandlers.ofString());
        JsonNode result = response.body().isBlank() ? json.nullNode() : json.readTree(response.body());
        return new Reply(method + " " + path, response.statusCode(), result);
    }

    private record Reply(String request, int status, JsonNode body) {
        JsonNode expect(int expected) {
            assertThat(status).as(request).isEqualTo(expected);
            return body;
        }
    }
}
