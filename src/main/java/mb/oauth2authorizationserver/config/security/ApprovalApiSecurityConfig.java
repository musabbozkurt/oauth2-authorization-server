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
 * Stateless JWT chain for the approval API only. It matches before the existing chains (Order 0) but only for
 * the approval paths, so the auth server and application chains keep their behaviour.
 *
 * <ul>
 *   <li>{@code approval.start}: start flows and read approvals</li>
 *   <li>{@code approval.decide}: record approve/deny decisions and read approvals</li>
 *   <li>{@code flow.manage}: create flows and agents at runtime</li>
 *   <li>{@code flow.run}: start generic flow runs and read them</li>
 *   <li>{@code flow.decide}: decide the gates of generic flow runs</li>
 * </ul>
 */
@Configuration
public class ApprovalApiSecurityConfig {

    static final String START_AUTHORITY = "SCOPE_approval.start";
    static final String DECIDE_AUTHORITY = "SCOPE_approval.decide";
    static final String MANAGE_AUTHORITY = "SCOPE_flow.manage";
    static final String RUN_AUTHORITY = "SCOPE_flow.run";
    static final String FLOW_DECIDE_AUTHORITY = "SCOPE_flow.decide";

    @Bean
    @Order(0)
    @SuppressWarnings("java:S4502") // Stateless bearer-token API: no cookies, so CSRF does not apply
    public SecurityFilterChain approvalApiSecurityFilterChain(HttpSecurity http) {
        return http
                .securityMatcher("/api/v1/flows/**", "/api/v1/approvals/**", "/api/v1/flow-definitions/**", "/api/v1/agents/**", "/api/v1/flow-runs/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(HttpMethod.POST, "/api/v1/flows/*").hasAuthority(START_AUTHORITY)
                        .requestMatchers(HttpMethod.POST, "/api/v1/approvals/*/decision").hasAuthority(DECIDE_AUTHORITY)
                        .requestMatchers(HttpMethod.GET, "/api/v1/approvals", "/api/v1/approvals/*")
                        .hasAnyAuthority(START_AUTHORITY, DECIDE_AUTHORITY)
                        .requestMatchers("/api/v1/flow-definitions/**", "/api/v1/agents/**").hasAuthority(MANAGE_AUTHORITY)
                        .requestMatchers(HttpMethod.POST, "/api/v1/flow-runs/*").hasAuthority(RUN_AUTHORITY)
                        .requestMatchers(HttpMethod.POST, "/api/v1/flow-runs/*/decision").hasAuthority(FLOW_DECIDE_AUTHORITY)
                        .requestMatchers(HttpMethod.GET, "/api/v1/flow-runs/*")
                        .hasAnyAuthority(RUN_AUTHORITY, FLOW_DECIDE_AUTHORITY)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .build();
    }
}
