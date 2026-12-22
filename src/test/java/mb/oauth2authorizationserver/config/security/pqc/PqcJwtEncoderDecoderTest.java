package mb.oauth2authorizationserver.config.security.pqc;

import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PqcJwtEncoderDecoderTest {

    @TempDir
    Path keyDirectory;

    private PqcKeyService keyService;
    private PqcJwtEncoder encoder;
    private PqcJwtDecoder decoder;

    @BeforeEach
    void setUp() {
        keyService = new PqcKeyService(PqcAlgorithm.ML_DSA_65, keyDirectory);
        encoder = new PqcJwtEncoder(keyService);
        decoder = new PqcJwtDecoder(keyService);
    }

    @Test
    void encode_ShouldProduceMlDsaHeader_WhenCallerRequestsRs256() {
        // Arrange
        Instant expiresAt = Instant.now().plus(5, ChronoUnit.MINUTES);

        // Act
        Jwt jwt = encoder.encode(parameters(expiresAt));

        // Assertions
        assertEquals("ML-DSA-65", jwt.getHeaders().get("alg"));
        assertEquals("JWT", jwt.getHeaders().get("typ"));
        assertEquals(keyService.getKeyId(), jwt.getHeaders().get("kid"));
        assertEquals(3, jwt.getTokenValue().split("\\.").length);
    }

    @Test
    void decode_ShouldReturnClaims_WhenTokenIsValid() {
        // Arrange
        Instant expiresAt = Instant.now().plus(5, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        String token = encoder.encode(parameters(expiresAt)).getTokenValue();

        // Act
        Jwt decoded = decoder.decode(token);

        // Assertions
        assertEquals("alice", decoded.getSubject());
        assertEquals(expiresAt, decoded.getExpiresAt());
        assertEquals(List.of("read", "write"), decoded.getClaimAsStringList("scope"));
        assertEquals(List.of("resource-server"), decoded.getAudience());
    }

    @Test
    void decode_ShouldRejectToken_WhenPayloadIsTampered() {
        // Arrange
        String token = encoder.encode(parameters(Instant.now().plus(5, ChronoUnit.MINUTES))).getTokenValue();
        String[] parts = token.split("\\.");
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"admin\",\"exp\":9999999999}".getBytes(StandardCharsets.UTF_8));
        String tamperedToken = parts[0] + "." + forgedPayload + "." + parts[2];

        // Act
        BadJwtException exception = assertThrows(BadJwtException.class, () -> decoder.decode(tamperedToken));

        // Assertions
        assertInstanceOf(BadJwtException.class, exception);
    }

    @Test
    void decode_ShouldRejectToken_WhenSignedWithAnotherKey(@TempDir Path otherDirectory) {
        // Arrange
        PqcJwtEncoder foreignEncoder = new PqcJwtEncoder(new PqcKeyService(PqcAlgorithm.ML_DSA_65, otherDirectory));
        String token = foreignEncoder.encode(parameters(Instant.now().plus(5, ChronoUnit.MINUTES))).getTokenValue();

        // Act
        // Assertions
        assertThrows(BadJwtException.class, () -> decoder.decode(token));
    }

    @Test
    void decode_ShouldRejectToken_WhenAlgorithmIsNotMlDsa() {
        // Arrange
        String payload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"sub\":\"alice\"}".getBytes(StandardCharsets.UTF_8));

        // Act
        // Assertions
        for (String algorithm : List.of("none", "RS256", "HS256", "ML-DSA-44")) {
            String header = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(("{\"alg\":\"" + algorithm + "\"}").getBytes(StandardCharsets.UTF_8));
            assertThrows(BadJwtException.class, () -> decoder.decode(header + "." + payload + "."), algorithm);
        }
    }

    @Test
    void decode_ShouldRejectToken_WhenExpired() {
        // Arrange
        String token = encoder.encode(parameters(Instant.now().minus(10, ChronoUnit.MINUTES))).getTokenValue();

        // Act
        // Assertions
        assertThrows(JwtValidationException.class, () -> decoder.decode(token));
    }

    @Test
    void decode_ShouldRejectToken_WhenTokenIsMalformed() {
        // Arrange
        // Act
        // Assertions
        assertThrows(BadJwtException.class, () -> decoder.decode("not-a-jwt"));
        assertThrows(BadJwtException.class, () -> decoder.decode("a.b.c"));
        assertThrows(BadJwtException.class, () -> decoder.decode(""));
    }

    private JwtEncoderParameters parameters(Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("https://issuer.example")
                .subject("alice")
                .audience(List.of("resource-server"))
                .issuedAt(Instant.now().minus(20, ChronoUnit.MINUTES))
                .expiresAt(expiresAt)
                .claim("scope", Set.of("read", "write").stream().sorted().toList())
                .build();
        return JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims);
    }
}
