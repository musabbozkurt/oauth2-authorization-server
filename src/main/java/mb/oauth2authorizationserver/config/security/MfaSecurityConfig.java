package mb.oauth2authorizationserver.config.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Two small chains for the MFA flow. They only match the MFA paths, so the existing chains are untouched.
 * <ul>
 *   <li>{@code /api/v1/mfa/**}: stateless JSON API. Start, send and verify are open; {@code ticket/validate} needs scope {@code mfa.validate}.</li>
 *   <li>{@code /mfa/**}: the browser page, open, with CSRF protection on.</li>
 * </ul>
 */
@Configuration
public class MfaSecurityConfig {

    static final String VALIDATE_AUTHORITY = "SCOPE_mfa.validate";

    @Bean
    @Order(0)
    @SuppressWarnings("java:S4502") // Stateless API without cookies: CSRF does not apply
    public SecurityFilterChain mfaApiSecurityFilterChain(HttpSecurity http) {
        return http
                .securityMatcher("/api/v1/mfa/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.POST, "/api/v1/mfa/start", "/api/v1/mfa/send", "/api/v1/mfa/verify").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/mfa/ticket/validate").hasAuthority(VALIDATE_AUTHORITY)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }

    @Bean
    @Order(0)
    public SecurityFilterChain mfaPageSecurityFilterChain(HttpSecurity http) {
        return http
                .securityMatcher("/mfa", "/mfa/**")
                .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                .build();
    }
}
