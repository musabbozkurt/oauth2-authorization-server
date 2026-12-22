package mb.oauth2authorizationserver.config.security.pqc;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.util.Base64;
import java.util.Map;

/**
 * {@link JwtDecoder} that lets the existing RSA decoder and the new ML-DSA decoder live side by side.
 *
 * <p>It only reads the {@code alg} header to <em>route</em> the token:</p>
 * <ul>
 *   <li>{@code alg} equals the configured ML-DSA algorithm: {@link PqcJwtDecoder}</li>
 *   <li>everything else, including unreadable tokens: the existing RSA decoder (unchanged behavior and errors)</li>
 * </ul>
 *
 * <p>Routing on the unverified header is safe because both delegates pin their own algorithm and verify the
 * signature. A token cannot trick one decoder into accepting the other algorithm.</p>
 */
@RequiredArgsConstructor
public final class PqcAwareJwtDecoder implements JwtDecoder {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {
    };

    private final PqcAlgorithm algorithm;
    private final JwtDecoder pqcDecoder;
    private final JwtDecoder defaultDecoder;

    /**
     * Decodes the token with the decoder that matches its {@code alg} header.
     *
     * @param token the compact JWT
     * @return the verified {@link Jwt}
     * @throws JwtException if the selected decoder rejects the token
     */
    @Override
    public Jwt decode(String token) throws JwtException {
        return algorithm.getAlgorithmName().equals(readAlgorithm(token)) ? pqcDecoder.decode(token) : defaultDecoder.decode(token);
    }

    private String readAlgorithm(String token) {
        try {
            String header = token.substring(0, token.indexOf('.'));
            Object alg = JSON_MAPPER.readValue(Base64.getUrlDecoder().decode(header), MAP_TYPE).get("alg");
            return alg instanceof String name ? name : "";
        } catch (RuntimeException _) {
            return "";
        }
    }
}
