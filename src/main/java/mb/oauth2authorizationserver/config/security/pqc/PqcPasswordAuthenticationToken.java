package mb.oauth2authorizationserver.config.security.pqc;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import mb.oauth2authorizationserver.constants.PqcConstants;
import mb.oauth2authorizationserver.constants.ServiceConstants;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AuthorizationGrantAuthenticationToken;

import java.io.Serial;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Authentication request of the post-quantum password flow ({@link PqcConstants#GRANT_TYPE}).
 *
 * <p>This is intentionally <strong>not</strong> a subclass of the existing {@code CustomPasswordAuthenticationToken}:
 * providers select requests by token class, so a separate class guarantees the existing
 * {@code custom_password} provider never handles a PQ request and vice versa.</p>
 */
@Getter
@EqualsAndHashCode(callSuper = false)
public class PqcPasswordAuthenticationToken extends OAuth2AuthorizationGrantAuthenticationToken {

    @Serial
    private static final long serialVersionUID = 1L;

    private final String username;
    private final String password;
    private final Set<String> scopes;

    /**
     * Creates the request.
     *
     * @param clientPrincipal      the authenticated OAuth2 client
     * @param scopes               the requested scopes, may be {@code null} or empty
     * @param additionalParameters all request parameters except {@code grant_type} and {@code scope}; must contain
     *                             {@code username} and {@code password}
     */
    public PqcPasswordAuthenticationToken(Authentication clientPrincipal,
                                          @Nullable Set<String> scopes,
                                          Map<String, Object> additionalParameters) {
        super(new AuthorizationGrantType(PqcConstants.GRANT_TYPE), clientPrincipal, additionalParameters);
        this.username = Objects.requireNonNull((String) additionalParameters.get(ServiceConstants.USERNAME), "username is required");
        this.password = Objects.requireNonNull((String) additionalParameters.get(ServiceConstants.PASSWORD), "password is required");
        this.scopes = Collections.unmodifiableSet(scopes != null ? new HashSet<>(scopes) : Collections.emptySet());
    }
}
