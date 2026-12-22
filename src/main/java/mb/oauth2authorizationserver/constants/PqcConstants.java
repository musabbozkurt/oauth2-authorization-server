package mb.oauth2authorizationserver.constants;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

/**
 * Constants shared by the post-quantum token flow.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class PqcConstants {

    /**
     * OAuth2 {@code grant_type} value of the PQ password flow. A client must list this grant type in its
     * registered {@code authorizationGrantTypes} to be allowed to use the flow.
     */
    public static final String GRANT_TYPE = "custom_password_pqc";

    /**
     * Default HTTP path of the PQ JWK Set endpoint. Override with {@code pqc.jwks-path}.
     */
    @SuppressWarnings("java:S1075") // default URL; overridable via pqc.jwks-path
    public static final String DEFAULT_JWKS_PATH = "/oauth2/pqc/jwks";

    /**
     * JWK key type for algorithm key pairs defined by RFC 9964 (used for ML-DSA keys).
     */
    public static final String JWK_KEY_TYPE = "AKP";

    /**
     * JOSE {@code typ} header value of the issued tokens.
     */
    public static final String JWT_TYPE = "JWT";
}
