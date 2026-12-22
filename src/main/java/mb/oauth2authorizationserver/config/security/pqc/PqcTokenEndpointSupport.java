package mb.oauth2authorizationserver.config.security.pqc;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.config.security.service.CustomAuthenticationService;
import mb.oauth2authorizationserver.config.security.service.UserLoginAttemptService;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2TokenEndpointConfigurer;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

/**
 * Plugs the PQ grant into the OAuth2 token endpoint.
 *
 * <p>{@code SecurityConfig} calls {@link #configure} only when the PQ flow is enabled. The method only
 * <em>adds</em> one converter and one provider; it does not remove or replace anything that is already registered,
 * and both only react to {@code grant_type=custom_password_pqc}.</p>
 *
 * <p>The token generator held here is deliberately not a Spring bean, so it can never be injected by mistake into
 * the existing flows that expect the RSA {@code OAuth2TokenGenerator}.</p>
 */
@RequiredArgsConstructor
public final class PqcTokenEndpointSupport {

    private final OAuth2TokenGenerator<? extends OAuth2Token> pqcTokenGenerator;
    private final UserDetailsService userDetailsService;
    private final UserLoginAttemptService userLoginAttemptService;
    private final CustomAuthenticationService customAuthenticationService;

    /**
     * Registers the PQ converter and provider on the token endpoint.
     *
     * @param tokenEndpoint        the token endpoint configurer of the authorization server
     * @param authorizationService the authorization service shared with all other flows
     */
    public void configure(OAuth2TokenEndpointConfigurer tokenEndpoint, OAuth2AuthorizationService authorizationService) {
        tokenEndpoint
                .accessTokenRequestConverter(new PqcPasswordAuthenticationConverter())
                .authenticationProvider(new PqcPasswordAuthenticationProvider(authorizationService, pqcTokenGenerator, userDetailsService, userLoginAttemptService, customAuthenticationService));
    }
}
