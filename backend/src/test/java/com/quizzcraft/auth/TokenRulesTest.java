package com.quizzcraft.auth;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.function.Consumer;
import javax.crypto.SecretKey;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * QC-40 · signing-key and token rules that the Sprint 1 baseline left untested (ACC-03, contract §1). Every
 * rejected token differs from the accepted one in a single claim, so that claim is the only possible reason.
 */
class TokenRulesTest {
    private final AuthSecurity security = new AuthSecurity();
    private final SecretKey key = security.jwtKey("");
    private final JwtDecoder decoder = security.jwtDecoder(key);

    @Test
    void localRunsGenerateADifferentKeyEachTime() {
        assertThat(key.getEncoded()).hasSize(32);
        assertThat(security.jwtKey("").getEncoded()).isNotEqualTo(key.getEncoded());
    }

    @Test
    void configuredKeyIsUsedUnchanged() {
        byte[] configured = "0123456789abcdef0123456789abcdef".getBytes();
        assertThat(security.jwtKey(Base64.getEncoder().encodeToString(configured)).getEncoded()).isEqualTo(configured);
    }

    @Test
    void configuredKeyShorterThan32BytesIsRefused() {
        String shortKey = Base64.getEncoder().encodeToString(new byte[31]);
        assertThatThrownBy(() -> security.jwtKey(shortKey)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least 32");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PT0S", "PT-1S"})
    void tokenLifetimeMustBePositive(String lifetime) {
        assertThatThrownBy(() -> new AccountService(null, new BCryptPasswordEncoder(), null, Duration.parse(lifetime)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("must be positive");
    }

    @ParameterizedTest
    @ValueSource(strings = {"USER", "ADMIN"})
    void validTokenIsAccepted(String role) {
        assertThat(decoder.decode(token(claims -> claims.claim("role", role))).getSubject()).isEqualTo("7");
    }

    @ParameterizedTest
    @ValueSource(strings = {"OWNER", "admin", ""})
    void unknownRoleIsRejected(String role) {
        rejected(claims -> claims.claim("role", role));
    }

    @Test
    void missingRoleIsRejected() {
        rejected(claims -> claims.claims(all -> all.remove("role")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-7", "07", "seven", "7 or 8"})
    void subjectThatIsNotAnAccountIdIsRejected(String subject) {
        rejected(claims -> claims.subject(subject));
    }

    @Test
    void missingSubjectIsRejected() {
        rejected(claims -> claims.claims(all -> all.remove("sub")));
    }

    @Test
    void missingExpiryIsRejected() {
        rejected(claims -> claims.claims(all -> all.remove("exp")));
    }

    @Test
    void tokenIsRejectedAsSoonAsItExpires() {
        Instant now = Instant.now();
        rejected(claims -> claims.issuedAt(now.minusSeconds(60)).expiresAt(now.minusSeconds(5)));
    }

    @Test
    void anotherIssuerIsRejected() {
        rejected(claims -> claims.issuer("another-app"));
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        String foreign = token(security.jwtKey(""), claims -> { });
        assertThatThrownBy(() -> decoder.decode(foreign)).isInstanceOf(JwtException.class);
    }

    private void rejected(Consumer<JwtClaimsSet.Builder> change) {
        assertThatCode(() -> decoder.decode(token(claims -> { }))).as("unchanged token").doesNotThrowAnyException();
        assertThatThrownBy(() -> decoder.decode(token(change))).isInstanceOf(JwtException.class);
    }

    private String token(Consumer<JwtClaimsSet.Builder> change) {
        return token(key, change);
    }

    private String token(SecretKey signingKey, Consumer<JwtClaimsSet.Builder> change) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(AuthSecurity.ISSUER).subject("7").claim("role", "USER")
                .issuedAt(now).expiresAt(now.plusSeconds(60));
        change.accept(claims);
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return security.jwtEncoder(signingKey).encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }
}
