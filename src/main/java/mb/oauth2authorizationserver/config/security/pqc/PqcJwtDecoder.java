package mb.oauth2authorizationserver.config.security.pqc;

import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link JwtDecoder} that verifies ML-DSA signed JWTs created by {@link PqcJwtEncoder}.
 *
 * <p>The decoder is strict on purpose:</p>
 * <ul>
 *   <li>The {@code alg} header must be exactly the configured ML-DSA algorithm. Anything else (including
 *       {@code none}, {@code RS256} or {@code HS256}) is rejected, so an attacker cannot pick the algorithm.</li>
 *   <li>If the token has a {@code kid}, it must match the key of this decoder.</li>
 *   <li>The signature is verified before the claims are trusted.</li>
 *   <li>Time claims ({@code exp}, {@code nbf}) are validated with Spring's {@link JwtTimestampValidator}.</li>
 * </ul>
 */
public final class PqcJwtDecoder implements JwtDecoder {

    private static final Base64.Decoder URL_DECODER = Base64.getUrlDecoder();
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final PqcAlgorithm algorithm;
    private final PublicKey publicKey;
    private final String keyId;
    private final OAuth2TokenValidator<Jwt> validator = new JwtTimestampValidator();

    /**
     * Creates a decoder for one ML-DSA public key.
     *
     * @param algorithm the only accepted algorithm
     * @param publicKey the key used to verify signatures
     * @param keyId     the expected {@code kid} of the key
     */
    public PqcJwtDecoder(PqcAlgorithm algorithm, PublicKey publicKey, String keyId) {
        this.algorithm = algorithm;
        this.publicKey = publicKey;
        this.keyId = keyId;
    }

    /**
     * Creates a decoder from the key owned by the given {@link PqcKeyService}.
     *
     * @param keyService the key service of this server
     */
    public PqcJwtDecoder(PqcKeyService keyService) {
        this(keyService.getAlgorithm(), keyService.getPublicKey(), keyService.getKeyId());
    }

    /**
     * Verifies and parses a token.
     *
     * @param token the compact JWT
     * @return the verified {@link Jwt}
     * @throws BadJwtException        if the token is malformed or the signature or header is invalid
     * @throws JwtValidationException if a claim validation (for example expiry) fails
     */
    @Override
    public Jwt decode(String token) throws JwtException {
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            throw new BadJwtException("The token is not a compact JWS with three parts");
        }

        Map<String, Object> headers = parseJson(parts[0], "header");
        verifyHeader(headers);
        verifySignature(parts[0] + "." + parts[1], parts[2]);

        Map<String, Object> claims = normalizeClaims(parseJson(parts[1], "payload"));
        Jwt jwt = Jwt.withTokenValue(token)
                .headers(jwtHeaders -> jwtHeaders.putAll(headers))
                .claims(jwtClaims -> jwtClaims.putAll(claims))
                .build();

        OAuth2TokenValidatorResult result = validator.validate(jwt);
        if (result.hasErrors()) {
            List<OAuth2Error> errors = List.copyOf(result.getErrors());
            throw new JwtValidationException("The token failed validation: " + errors.getFirst().getDescription(), errors);
        }
        return jwt;
    }

    private void verifyHeader(Map<String, Object> headers) {
        if (!algorithm.getAlgorithmName().equals(headers.get("alg"))) {
            throw new BadJwtException("Unsupported JWS algorithm, only " + algorithm.getAlgorithmName() + " is accepted");
        }
        Object tokenKeyId = headers.get("kid");
        if (tokenKeyId != null && !keyId.equals(tokenKeyId)) {
            throw new BadJwtException("The token was signed with an unknown key");
        }
    }

    private void verifySignature(String signingInput, String encodedSignature) {
        try {
            Signature signature = Signature.getInstance(algorithm.getAlgorithmName());
            signature.initVerify(publicKey);
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            if (!signature.verify(URL_DECODER.decode(encodedSignature))) {
                throw new BadJwtException("The token signature is invalid");
            }
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new BadJwtException("The token signature could not be verified", e);
        }
    }

    private Map<String, Object> parseJson(String encoded, String partName) {
        try {
            return JSON_MAPPER.readValue(URL_DECODER.decode(encoded), MAP_TYPE);
        } catch (RuntimeException e) {
            throw new BadJwtException("The token " + partName + " is not valid Base64URL encoded JSON", e);
        }
    }

    /**
     * Converts JSON numbers of the time claims to {@link Instant} and a single {@code aud} string to a list, the
     * same way Spring's Nimbus based decoder does, so the {@link Jwt} behaves like any other decoded token.
     */
    private Map<String, Object> normalizeClaims(Map<String, Object> rawClaims) {
        Map<String, Object> claims = new LinkedHashMap<>(rawClaims);
        for (String timeClaim : List.of("exp", "nbf", "iat")) {
            if (claims.get(timeClaim) instanceof Number seconds) {
                claims.put(timeClaim, Instant.ofEpochSecond(seconds.longValue()));
            }
        }
        if (claims.get("aud") instanceof String audience) {
            claims.put("aud", List.of(audience));
        }
        return claims;
    }
}
