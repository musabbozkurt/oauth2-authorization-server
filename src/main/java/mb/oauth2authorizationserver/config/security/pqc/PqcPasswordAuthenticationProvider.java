package mb.oauth2authorizationserver.config.security.pqc;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.config.security.model.CustomPasswordUser;
import mb.oauth2authorizationserver.config.security.service.CustomAuthenticationService;
import mb.oauth2authorizationserver.config.security.service.UserLoginAttemptService;
import mb.oauth2authorizationserver.constants.ErrorMessageConstants;
import mb.oauth2authorizationserver.constants.PqcConstants;
import mb.oauth2authorizationserver.constants.ServiceConstants;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.model.enums.LoginStatus;
import mb.oauth2authorizationserver.utils.SecurityUtils;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClaimAccessor;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContextHolder;
import org.springframework.security.oauth2.server.authorization.token.DefaultOAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.util.StringUtils;

import java.security.Principal;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Handles {@link PqcPasswordAuthenticationToken} requests: authenticates the user and issues an access token that
 * is signed with ML-DSA.
 *
 * <p>What it does, step by step:</p>
 * <ol>
 *   <li>The client must be authenticated and must have {@link PqcConstants#GRANT_TYPE} in its registered grant
 *       types (opt-in per client), otherwise {@code unauthorized_client}.</li>
 *   <li>The user is loaded and the password is checked with the same {@link CustomAuthenticationService} that the
 *       {@code custom_password} flow uses. A wrong password is recorded as a failed login attempt.</li>
 *   <li>Authorized scopes are the user's authorities that the client may use. If the request names scopes, they
 *       must all be part of that set, otherwise {@code invalid_scope}.</li>
 *   <li>The access token is created by the PQ token generator and stored through the shared
 *       {@link OAuth2AuthorizationService}, so introspection and revocation work as for any other token.</li>
 * </ol>
 *
 * <p>Differences to {@code custom_password}: no existing token is reused (a new token is issued every time) and no
 * refresh token is issued. A refresh would be handled by the RSA refresh provider and downgrade the token to RSA,
 * so the PQ access token is kept short-lived and the client signs in again.</p>
 */
@RequiredArgsConstructor
public final class PqcPasswordAuthenticationProvider implements AuthenticationProvider {

    private final OAuth2AuthorizationService authorizationService;
    private final OAuth2TokenGenerator<? extends OAuth2Token> tokenGenerator;
    private final UserDetailsService userDetailsService;
    private final UserLoginAttemptService userLoginAttemptService;
    private final CustomAuthenticationService customAuthenticationService;

    /**
     * Authenticates the user and issues the PQ access token.
     *
     * @param authentication a {@link PqcPasswordAuthenticationToken}
     * @return an {@link OAuth2AccessTokenAuthenticationToken} carrying the signed access token
     * @throws AuthenticationException if the client, user, password or scope is not valid
     */
    @Override
    public Authentication authenticate(Authentication authentication) throws AuthenticationException {
        PqcPasswordAuthenticationToken request = (PqcPasswordAuthenticationToken) authentication;
        OAuth2ClientAuthenticationToken clientPrincipal = SecurityUtils.getAuthenticatedClientElseThrowInvalidClient(request);
        RegisteredClient registeredClient = clientPrincipal.getRegisteredClient();
        if (registeredClient == null) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_CLIENT);
        }
        if (!registeredClient.getAuthorizationGrantTypes().contains(new AuthorizationGrantType(PqcConstants.GRANT_TYPE))) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.UNAUTHORIZED_CLIENT);
        }

        SecurityUser user = authenticateUser(request);
        Set<String> authorizedScopes = resolveScopes(request, user, registeredClient);

        // The token customizer reads the user from the client principal details to add the user claims.
        clientPrincipal.setDetails(new CustomPasswordUser(user));

        AuthorizationGrantType grantType = new AuthorizationGrantType(PqcConstants.GRANT_TYPE);
        OAuth2TokenContext tokenContext = DefaultOAuth2TokenContext.builder()
                .registeredClient(registeredClient)
                .principal(clientPrincipal)
                .authorizationServerContext(AuthorizationServerContextHolder.getContext())
                .authorizedScopes(authorizedScopes)
                .authorizationGrantType(grantType)
                .authorizationGrant(request)
                .tokenType(OAuth2TokenType.ACCESS_TOKEN)
                .build();

        OAuth2Token generatedToken = tokenGenerator.generate(tokenContext);
        if (generatedToken == null) {
            throw new OAuth2AuthenticationException(new OAuth2Error(OAuth2ErrorCodes.SERVER_ERROR, "The token generator failed to generate the access token.", SecurityUtils.ERROR_URI));
        }

        OAuth2AccessToken accessToken = new OAuth2AccessToken(OAuth2AccessToken.TokenType.BEARER, generatedToken.getTokenValue(), generatedToken.getIssuedAt(), generatedToken.getExpiresAt(), authorizedScopes);

        OAuth2Authorization.Builder authorizationBuilder = OAuth2Authorization.withRegisteredClient(registeredClient)
                .attribute(Principal.class.getName(), clientPrincipal)
                .principalName(user.getUsername())
                .authorizationGrantType(grantType)
                .authorizedScopes(authorizedScopes);
        if (generatedToken instanceof ClaimAccessor claimAccessor) {
            authorizationBuilder.token(accessToken, metadata -> metadata.put(OAuth2Authorization.Token.CLAIMS_METADATA_NAME, claimAccessor.getClaims()));
        } else {
            authorizationBuilder.accessToken(accessToken);
        }
        authorizationService.save(authorizationBuilder.build());

        return new OAuth2AccessTokenAuthenticationToken(registeredClient, clientPrincipal, accessToken, null, buildAdditionalParameters(user, authorizedScopes));
    }

    @Override
    public boolean supports(Class<?> authentication) {
        return PqcPasswordAuthenticationToken.class.isAssignableFrom(authentication);
    }

    private SecurityUser authenticateUser(PqcPasswordAuthenticationToken request) {
        SecurityUser user;
        try {
            user = (SecurityUser) userDetailsService.loadUserByUsername(request.getUsername());
        } catch (UsernameNotFoundException _) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.ACCESS_DENIED);
        }
        if (!customAuthenticationService.authenticate(request.getPassword(), user)) {
            userLoginAttemptService.addToUserLoginAttempt(user, LoginStatus.FAILURE);
            throw new OAuth2AuthenticationException(ErrorMessageConstants.PASSWORD_MISMATCH);
        }
        return user;
    }

    private Set<String> resolveScopes(PqcPasswordAuthenticationToken request, SecurityUser user, RegisteredClient registeredClient) {
        Set<String> authorizedScopes = user.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .filter(registeredClient.getScopes()::contains)
                .collect(Collectors.toSet());
        if (!request.getScopes().isEmpty()) {
            if (!authorizedScopes.containsAll(request.getScopes())) {
                throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_SCOPE);
            }
            return Set.copyOf(request.getScopes());
        }
        return authorizedScopes;
    }

    private Map<String, Object> buildAdditionalParameters(SecurityUser user, Set<String> scopes) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put(ServiceConstants.USERNAME_WITH_UNDERSCORE, user.getUsername());
        parameters.put(ServiceConstants.USER_ID, user.getId());
        parameters.put(ServiceConstants.USER_FULL_NAME, user.getFirstName() + " " + user.getLastName());
        parameters.put(ServiceConstants.SCOPE, StringUtils.collectionToDelimitedString(scopes, " "));
        return parameters;
    }
}
