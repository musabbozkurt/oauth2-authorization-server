package mb.oauth2authorizationserver.config.security.pqc;

import mb.oauth2authorizationserver.config.security.model.CustomPasswordUser;
import mb.oauth2authorizationserver.config.security.service.CustomAuthenticationService;
import mb.oauth2authorizationserver.config.security.service.UserLoginAttemptService;
import mb.oauth2authorizationserver.constants.ErrorMessageConstants;
import mb.oauth2authorizationserver.constants.PqcConstants;
import mb.oauth2authorizationserver.data.entity.Authority;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.model.enums.LoginStatus;
import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2AccessTokenAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContext;
import org.springframework.security.oauth2.server.authorization.context.AuthorizationServerContextHolder;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PqcPasswordAuthenticationProviderTest {

    private static final String USERNAME = "alice";
    private static final String PASSWORD = "secret";

    @TempDir
    Path keyDirectory;

    @Mock
    private OAuth2AuthorizationService authorizationService;

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private UserLoginAttemptService userLoginAttemptService;

    @Mock
    private CustomAuthenticationService customAuthenticationService;

    private PqcKeyService keyService;
    private PqcPasswordAuthenticationProvider provider;

    @BeforeEach
    void setUp() {
        keyService = new PqcKeyService(PqcAlgorithm.ML_DSA_65, keyDirectory);
        JwtGenerator jwtGenerator = new JwtGenerator(new PqcJwtEncoder(keyService));
        OAuth2TokenGenerator<OAuth2Token> generator = context -> Objects.requireNonNull(jwtGenerator.generate(context));
        provider = new PqcPasswordAuthenticationProvider(authorizationService, generator, userDetailsService, userLoginAttemptService, customAuthenticationService);

        AuthorizationServerSettings settings = AuthorizationServerSettings.builder().issuer("https://issuer.example").build();
        AuthorizationServerContextHolder.setContext(new AuthorizationServerContext() {
            @Override
            public String getIssuer() {
                return Objects.requireNonNull(settings.getIssuer());
            }

            @Override
            public AuthorizationServerSettings getAuthorizationServerSettings() {
                return settings;
            }
        });
    }

    @AfterEach
    void tearDown() {
        AuthorizationServerContextHolder.resetContext();
    }

    @Test
    void authenticate_ShouldIssueMlDsaSignedToken_WhenCredentialsAreValid() {
        // Arrange
        SecurityUser user = user("read", "write");
        when(userDetailsService.loadUserByUsername(USERNAME)).thenReturn(user);
        when(customAuthenticationService.authenticate(PASSWORD, user)).thenReturn(true);
        OAuth2ClientAuthenticationToken client = client(true);

        // Act
        var result = assertInstanceOf(OAuth2AccessTokenAuthenticationToken.class, provider.authenticate(request(client, Set.of())));

        // Assertions
        Jwt verified = new PqcJwtDecoder(keyService).decode(result.getAccessToken().getTokenValue());
        assertEquals("ML-DSA-65", verified.getHeaders().get("alg"));
        assertEquals("https://issuer.example", String.valueOf(verified.getIssuer()));
        assertEquals(Set.of("read", "write"), result.getAccessToken().getScopes());
        assertNull(result.getRefreshToken());
        assertEquals(USERNAME, result.getAdditionalParameters().get("user_name"));
        assertEquals(new CustomPasswordUser(user), client.getDetails());

        ArgumentCaptor<OAuth2Authorization> saved = ArgumentCaptor.forClass(OAuth2Authorization.class);
        verify(authorizationService).save(saved.capture());
        assertEquals(USERNAME, saved.getValue().getPrincipalName());
        assertEquals(PqcConstants.GRANT_TYPE, saved.getValue().getAuthorizationGrantType().getValue());
    }

    @Test
    void authenticate_ShouldNarrowScopes_WhenClientRequestsSubset() {
        // Arrange
        SecurityUser user = user("read", "write");
        when(userDetailsService.loadUserByUsername(USERNAME)).thenReturn(user);
        when(customAuthenticationService.authenticate(PASSWORD, user)).thenReturn(true);

        // Act
        var result = assertInstanceOf(OAuth2AccessTokenAuthenticationToken.class, provider.authenticate(request(client(true), Set.of("read"))));

        // Assertions
        assertEquals(Set.of("read"), result.getAccessToken().getScopes());
    }

    @Test
    void authenticate_ShouldRejectRequest_WhenScopeIsNotAllowed() {
        // Arrange
        SecurityUser user = user("read");
        when(userDetailsService.loadUserByUsername(USERNAME)).thenReturn(user);
        when(customAuthenticationService.authenticate(PASSWORD, user)).thenReturn(true);
        PqcPasswordAuthenticationToken authentication = request(client(true), Set.of("write"));

        // Act
        OAuth2AuthenticationException exception = assertThrows(OAuth2AuthenticationException.class, () -> provider.authenticate(authentication));

        // Assertions
        assertEquals(OAuth2ErrorCodes.INVALID_SCOPE, exception.getError().getErrorCode());
        verify(authorizationService, never()).save(any());
    }

    @Test
    void authenticate_ShouldRejectRequest_WhenPqcGrantIsNotRegistered() {
        // Arrange
        PqcPasswordAuthenticationToken authentication = request(client(false), Set.of());

        // Act
        OAuth2AuthenticationException exception = assertThrows(OAuth2AuthenticationException.class, () -> provider.authenticate(authentication));

        // Assertions
        assertEquals(OAuth2ErrorCodes.UNAUTHORIZED_CLIENT, exception.getError().getErrorCode());
        verifyNoInteractions(userDetailsService, authorizationService);
    }

    @Test
    void authenticate_ShouldRejectRequest_WhenClientIsNotAuthenticated() {
        // Arrange
        OAuth2ClientAuthenticationToken unauthenticated = new OAuth2ClientAuthenticationToken("client", ClientAuthenticationMethod.CLIENT_SECRET_BASIC, "secret", null);
        PqcPasswordAuthenticationToken authentication = request(unauthenticated, Set.of());

        // Act
        OAuth2AuthenticationException exception = assertThrows(OAuth2AuthenticationException.class, () -> provider.authenticate(authentication));

        // Assertions
        assertEquals(OAuth2ErrorCodes.INVALID_CLIENT, exception.getError().getErrorCode());
    }

    @Test
    void authenticate_ShouldDenyAccess_WhenUserDoesNotExist() {
        // Arrange
        when(userDetailsService.loadUserByUsername(USERNAME)).thenThrow(new UsernameNotFoundException("missing"));
        PqcPasswordAuthenticationToken authentication = request(client(true), Set.of());

        // Act
        OAuth2AuthenticationException exception = assertThrows(OAuth2AuthenticationException.class, () -> provider.authenticate(authentication));

        // Assertions
        assertEquals(OAuth2ErrorCodes.ACCESS_DENIED, exception.getError().getErrorCode());
    }

    @Test
    void authenticate_ShouldRecordFailure_WhenPasswordIsWrong() {
        // Arrange
        SecurityUser user = user("read");
        when(userDetailsService.loadUserByUsername(USERNAME)).thenReturn(user);
        when(customAuthenticationService.authenticate(PASSWORD, user)).thenReturn(false);
        PqcPasswordAuthenticationToken authentication = request(client(true), Set.of());

        // Act
        OAuth2AuthenticationException exception = assertThrows(OAuth2AuthenticationException.class, () -> provider.authenticate(authentication));

        // Assertions
        assertEquals(ErrorMessageConstants.PASSWORD_MISMATCH, exception.getError().getErrorCode());
        verify(userLoginAttemptService).addToUserLoginAttempt(user, LoginStatus.FAILURE);
        verify(authorizationService, never()).save(any());
    }

    @Test
    void supports_ShouldReturnTrue_WhenAuthenticationIsPqcToken() {
        // Arrange
        // Act
        boolean pqcSupported = provider.supports(PqcPasswordAuthenticationToken.class);
        boolean customPasswordSupported = provider.supports(mb.oauth2authorizationserver.config.security.CustomPasswordAuthenticationToken.class);
        boolean otherSupported = provider.supports(String.class);

        // Assertions
        assertTrue(pqcSupported);
        assertFalse(customPasswordSupported);
        assertFalse(otherSupported);
    }

    private PqcPasswordAuthenticationToken request(OAuth2ClientAuthenticationToken client, Set<String> scopes) {
        Map<String, Object> parameters = new HashMap<>();
        parameters.put("username", USERNAME);
        parameters.put("password", PASSWORD);
        return new PqcPasswordAuthenticationToken(client, scopes, parameters);
    }

    private OAuth2ClientAuthenticationToken client(boolean withPqcGrant) {
        RegisteredClient.Builder builder = RegisteredClient.withId("id-1")
                .clientId("client")
                .clientSecret("secret")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .scope("read")
                .scope("write");
        if (withPqcGrant) {
            builder.authorizationGrantType(new AuthorizationGrantType(PqcConstants.GRANT_TYPE));
        }
        return new OAuth2ClientAuthenticationToken(builder.build(), ClientAuthenticationMethod.CLIENT_SECRET_BASIC, "secret");
    }

    private SecurityUser user(String... authorities) {
        Set<Authority> granted = new HashSet<>();
        for (String authority : authorities) {
            granted.add(Authority.builder().authority(authority).defaultAuthority(false).build());
        }
        return SecurityUser.builder()
                .id(7L)
                .firstName("Alice")
                .lastName("Doe")
                .username(PqcPasswordAuthenticationProviderTest.USERNAME)
                .password("hashed")
                .email(PqcPasswordAuthenticationProviderTest.USERNAME + "@example.com")
                .phoneNumber("1234567890")
                .authorities(granted)
                .build();
    }
}
