package mb.oauth2authorizationserver.config.security.pqc;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.constants.PqcConstants;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtEncodingException;
import tools.jackson.databind.json.JsonMapper;

import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link JwtEncoder} that signs JWTs with ML-DSA using the JDK built-in provider.
 *
 * <p>Why a custom encoder: Spring Security's {@code NimbusJwtEncoder} only knows RSA/EC/HMAC algorithms, and the
 * {@code SignatureAlgorithm} enum has no ML-DSA constant yet. This class produces a standard JWS compact
 * serialization ({@code header.payload.signature}) with the {@code alg} defined by RFC 9964.</p>
 *
 * <p>Spring's {@code JwtGenerator} always asks for an {@code RS256} header. That value is ignored here: the header
 * is always built from the configured {@link PqcKeyService} ({@code alg}, {@code kid}, {@code typ}).</p>
 *
 * <p>Once Nimbus JOSE + JWT and Spring Security support ML-DSA, this class and {@link PqcJwtDecoder} can be replaced
 * by the standard encoder and decoder.</p>
 */
@RequiredArgsConstructor
public final class PqcJwtEncoder implements JwtEncoder {

    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final PqcKeyService keyService;

    private static String encodeJson(Map<String, Object> value) {
        return URL_ENCODER.encodeToString(JSON_MAPPER.writeValueAsBytes(value));
    }

    /**
     * Converts claim values to what JSON expects: {@link Instant} becomes epoch seconds ({@code NumericDate}),
     * {@link URL} becomes a string, collections and maps are converted recursively.
     */
    private static Map<String, Object> toJsonCompatible(Map<String, Object> claims) {
        Map<String, Object> result = new LinkedHashMap<>();
        claims.forEach((name, value) -> result.put(name, convert(value)));
        return result;
    }

    @SuppressWarnings("unchecked")
    private static Object convert(Object value) {
        return switch (value) {
            case Instant instant -> instant.getEpochSecond();
            case URL url -> url.toExternalForm();
            case Map<?, ?> map -> toJsonCompatible((Map<String, Object>) map);
            case Collection<?> collection -> collection.stream().map(PqcJwtEncoder::convert).toList();
            default -> value;
        };
    }

    /**
     * Signs the given claims and returns the resulting JWT.
     *
     * @param parameters the claims (the requested JWS header of the caller is ignored)
     * @return the signed {@link Jwt}; its claims keep their original types (for example {@link Instant})
     * @throws JwtEncodingException if serialization or signing fails
     */
    @Override
    public Jwt encode(JwtEncoderParameters parameters) throws JwtEncodingException {
        String algorithmName = keyService.getAlgorithm().getAlgorithmName();

        Map<String, Object> headers = new LinkedHashMap<>();
        headers.put("alg", algorithmName);
        headers.put("typ", PqcConstants.JWT_TYPE);
        headers.put("kid", keyService.getKeyId());

        Map<String, Object> claims = parameters.getClaims().getClaims();

        try {
            String signingInput = encodeJson(headers) + "." + encodeJson(toJsonCompatible(claims));

            Signature signature = Signature.getInstance(algorithmName);
            signature.initSign(keyService.getPrivateKey());
            signature.update(signingInput.getBytes(StandardCharsets.US_ASCII));
            String token = signingInput + "." + URL_ENCODER.encodeToString(signature.sign());

            return Jwt.withTokenValue(token)
                    .headers(jwtHeaders -> jwtHeaders.putAll(headers))
                    .claims(jwtClaims -> jwtClaims.putAll(claims))
                    .build();
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new JwtEncodingException("Failed to create ML-DSA signed JWT: " + e.getMessage(), e);
        }
    }
}
