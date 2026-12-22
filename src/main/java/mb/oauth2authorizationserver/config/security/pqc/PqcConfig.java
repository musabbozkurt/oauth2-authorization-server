package mb.oauth2authorizationserver.config.security.pqc;

import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.config.security.model.CustomPasswordUser;
import mb.oauth2authorizationserver.config.security.service.CustomAuthenticationService;
import mb.oauth2authorizationserver.config.security.service.UserLoginAttemptService;
import mb.oauth2authorizationserver.constants.PqcConstants;
import mb.oauth2authorizationserver.constants.ServiceConstants;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2AccessTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2RefreshTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;

import java.nio.file.Path;

/**
 * Spring wiring of the post-quantum token flow.
 *
 * <p>The whole class is only active when {@code pqc.enabled=true}. With the default ({@code false}) none of these
 * beans exist and the server behaves exactly as before.</p>
 *
 * <p>Beans created when enabled:</p>
 * <ul>
 *   <li>{@link PqcKeyService}: the ML-DSA key pair;</li>
 *   <li>{@link PqcTokenEndpointSupport}: the token endpoint registration, used by {@code SecurityConfig};</li>
 *   <li>a primary {@link JwtDecoder} that accepts both RSA and ML-DSA tokens, so existing {@code .jwt(...)}
 *       resource server configuration keeps working and also understands PQ tokens.</li>
 * </ul>
 */
@Slf4j
@Configuration
@ConditionalOnProperty(prefix = "pqc", name = "enabled", havingValue = "true")
public class PqcConfig {

    /**
     * Creates (or loads) the ML-DSA key pair.
     *
     * @param properties the {@code pqc.*} settings
     * @return the key service
     */
    @Bean
    public PqcKeyService pqcKeyService(PqcProperties properties) {
        return new PqcKeyService(PqcAlgorithm.fromName(properties.getAlgorithm()), Path.of(properties.getKeyDirectory()));
    }

    /**
     * Builds the token endpoint registration for the PQ grant.
     *
     * <p>The PQ token generator reuses the existing access token customizer (so PQ tokens carry the same base
     * claims) and adds the user claims for the PQ grant, the same ones the {@code custom_password} flow adds.</p>
     *
     * @param keyService                  the ML-DSA key service
     * @param properties                  the {@code pqc.*} settings (including the JWKS path)
     * @param existingTokenCustomizer     the customizer of the existing RSA flow
     * @param userDetailsService          the user store
     * @param userLoginAttemptService     records failed logins
     * @param customAuthenticationService verifies passwords
     * @return the support object that {@code SecurityConfig} calls when building the token endpoint
     */
    @Bean
    public PqcTokenEndpointSupport pqcTokenEndpointSupport(PqcKeyService keyService,
                                                           PqcProperties properties,
                                                           OAuth2TokenCustomizer<JwtEncodingContext> existingTokenCustomizer,
                                                           UserDetailsService userDetailsService,
                                                           UserLoginAttemptService userLoginAttemptService,
                                                           CustomAuthenticationService customAuthenticationService) {
        JwtGenerator jwtGenerator = new JwtGenerator(new PqcJwtEncoder(keyService));
        jwtGenerator.setJwtCustomizer(pqcTokenCustomizer(existingTokenCustomizer));

        OAuth2TokenGenerator<OAuth2Token> generator = new DelegatingOAuth2TokenGenerator(jwtGenerator, new OAuth2AccessTokenGenerator(), new OAuth2RefreshTokenGenerator());

        log.info("Post-quantum token flow enabled: grant_type={}, alg={}, kid={}, jwks={}", PqcConstants.GRANT_TYPE, keyService.getAlgorithm().getAlgorithmName(), keyService.getKeyId(), properties.getJwksPath());
        return new PqcTokenEndpointSupport(generator, userDetailsService, userLoginAttemptService, customAuthenticationService);
    }

    /**
     * Primary decoder that verifies ML-DSA tokens with {@link PqcJwtDecoder} and everything else with the existing
     * RSA decoder (bean {@code jwtDecoder}, unchanged).
     *
     * @param keyService the ML-DSA key service
     * @param rsaDecoder the existing RSA decoder
     * @return the combined decoder
     */
    @Bean
    @Primary
    public JwtDecoder pqcAwareJwtDecoder(PqcKeyService keyService, @Qualifier("jwtDecoder") JwtDecoder rsaDecoder) {
        return new PqcAwareJwtDecoder(keyService.getAlgorithm(), new PqcJwtDecoder(keyService), rsaDecoder);
    }

    /**
     * Wraps the existing customizer: first it runs unchanged, then, only for the PQ grant, it adds the user claims.
     */
    private OAuth2TokenCustomizer<JwtEncodingContext> pqcTokenCustomizer(OAuth2TokenCustomizer<JwtEncodingContext> existing) {
        AuthorizationGrantType pqcGrant = new AuthorizationGrantType(PqcConstants.GRANT_TYPE);
        return context -> {
            existing.customize(context);
            Authentication principal = context.getPrincipal();
            if (pqcGrant.equals(context.getAuthorizationGrantType()) && principal != null && principal.getDetails() instanceof CustomPasswordUser(
                    SecurityUser user
            )) {
                context.getClaims()
                        .claim(ServiceConstants.USERNAME_WITH_UNDERSCORE, user.getUsername())
                        .claim(ServiceConstants.SCOPE, context.getAuthorizedScopes())
                        .claim(ServiceConstants.ORGANIZATION, user.getFirstName() + " " + user.getLastName())
                        .claim(ServiceConstants.USER_FULL_NAME, user.getFirstName() + " " + user.getLastName())
                        .claim(ServiceConstants.USER_ID, user.getId())
                        .claim(ServiceConstants.CLIENT_ID_WITH_UNDERSCORE, context.getRegisteredClient().getClientId());
            }
        };
    }
}
