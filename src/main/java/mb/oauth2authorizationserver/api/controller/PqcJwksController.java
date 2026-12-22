package mb.oauth2authorizationserver.api.controller;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.config.security.pqc.PqcKeyService;
import mb.oauth2authorizationserver.constants.PqcConstants;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Publishes the ML-DSA verification key so resource servers (for example the future secure-service) can verify
 * post-quantum access tokens.
 *
 * <p>The endpoint is public (it only exposes the public key) and exists only when {@code pqc.enabled=true}. The
 * standard RSA key set stays at the default OAuth2 JWKS endpoint; this PQ path is configurable via
 * {@code pqc.jwks-path} (default {@link PqcConstants#DEFAULT_JWKS_PATH}).</p>
 */
@RestController
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "pqc", name = "enabled", havingValue = "true")
public class PqcJwksController {

    private final PqcKeyService keyService;

    /**
     * Returns the JWK Set that contains the ML-DSA public key (RFC 9964, {@code kty=AKP}).
     *
     * @return JSON like {@code {"keys":[{"kty":"AKP","alg":"ML-DSA-65","use":"sig","kid":"...","pub":"..."}]}}
     */
    @GetMapping(path = "${pqc.jwks-path:" + PqcConstants.DEFAULT_JWKS_PATH + "}", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> jwks() {
        return keyService.toJwkSet();
    }
}
