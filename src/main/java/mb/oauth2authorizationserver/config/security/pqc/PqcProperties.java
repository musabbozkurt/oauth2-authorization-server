package mb.oauth2authorizationserver.config.security.pqc;

import lombok.Getter;
import lombok.Setter;
import mb.oauth2authorizationserver.constants.PqcConstants;
import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration of the post-quantum token flow ({@code pqc.*}).
 *
 * <pre>{@code
 * pqc:
 *   enabled: true            # default false, nothing PQ related is created when false
 *   algorithm: ML-DSA-65     # ML-DSA-44 | ML-DSA-65 | ML-DSA-87
 *   key-directory: ./keys    # where the ML-DSA key pair (PEM) is stored
 *   jwks-path: /oauth2/pqc/jwks  # public ML-DSA JWK Set URL (must be permitted in security config if changed)
 * }</pre>
 */
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "pqc")
public class PqcProperties {

    /**
     * Master switch. When {@code false} (default) the PQ flow is completely disabled.
     */
    private boolean enabled;

    /**
     * ML-DSA parameter set used to sign access tokens.
     */
    private String algorithm = PqcAlgorithm.ML_DSA_65.getAlgorithmName();

    /**
     * Directory that holds the PEM encoded key pair. The keys are generated on first start if they do not exist.
     */
    private String keyDirectory = "./keys";

    /**
     * Path that serves the ML-DSA public JWK Set ({@link PqcConstants#DEFAULT_JWKS_PATH} by default).
     */
    private String jwksPath = PqcConstants.DEFAULT_JWKS_PATH;
}
