package mb.oauth2authorizationserver.config.security;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.config.CustomLdapProperties;
import mb.oauth2authorizationserver.config.LdapConfiguredCondition;
import mb.oauth2authorizationserver.config.security.builder.AuthorizationBuilderService;
import mb.oauth2authorizationserver.config.security.converter.CustomPasswordAuthenticationConverter;
import mb.oauth2authorizationserver.config.security.converter.JwtBearerGrantAuthenticationConverter;
import mb.oauth2authorizationserver.config.security.converter.LegacyOAuth2TokenEndpointAuthenticationConverter;
import mb.oauth2authorizationserver.config.security.handler.CustomSimpleUrlAuthenticationFailureHandler;
import mb.oauth2authorizationserver.config.security.model.CustomPasswordUser;
import mb.oauth2authorizationserver.config.security.pqc.PqcTokenEndpointSupport;
import mb.oauth2authorizationserver.config.security.provider.CustomAuthenticationProvider;
import mb.oauth2authorizationserver.config.security.provider.CustomPasswordAuthenticationProvider;
import mb.oauth2authorizationserver.config.security.provider.CustomRefreshTokenAuthenticationProvider;
import mb.oauth2authorizationserver.config.security.provider.JwtBearerGrantAuthenticationProvider;
import mb.oauth2authorizationserver.config.security.service.CustomAuthenticationService;
import mb.oauth2authorizationserver.config.security.service.TokenService;
import mb.oauth2authorizationserver.config.security.service.UserLoginAttemptService;
import mb.oauth2authorizationserver.config.security.service.impl.CustomOneTimeTokenServiceImpl;
import mb.oauth2authorizationserver.config.security.service.impl.OAuth2AuthorizationServiceImpl;
import mb.oauth2authorizationserver.config.security.service.impl.OneTimeTokenSuccessHandlerImpl;
import mb.oauth2authorizationserver.config.security.service.impl.UserDetailsManagerImpl;
import mb.oauth2authorizationserver.constants.ServiceConstants;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.data.repository.AuthorizationRepository;
import mb.oauth2authorizationserver.data.repository.UserRepository;
import mb.oauth2authorizationserver.service.mfa.MfaService;
import mb.oauth2authorizationserver.utils.SecurityUtils;
import org.jspecify.annotations.NonNull;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Conditional;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.ldap.core.LdapTemplate;
import org.springframework.ldap.core.support.BaseLdapPathContextSource;
import org.springframework.ldap.core.support.LdapContextSource;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.authorization.AuthorizationManagerFactories;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.OAuth2AuthorizationServerConfiguration;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.authorization.OAuth2AuthorizationServerConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.config.ldap.LdapBindAuthenticationManagerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.FactorGrantedAuthority;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.authorization.InMemoryOAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationConsentService;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.token.DelegatingOAuth2TokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.JwtGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2AccessTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2RefreshTokenGenerator;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenGenerator;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.AuthenticationConverter;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.header.writers.XXssProtectionHeaderWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.session.HttpSessionEventPublisher;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;
import org.springframework.session.security.web.authentication.SpringSessionRememberMeServices;
import org.thymeleaf.extras.springsecurity6.dialect.SpringSecurityDialect;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;

@Slf4j
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String[] ALLOWED_ENDPOINT_PATTERNS = {
            "/images/**", "/css/**", "/js/**", "/fonts/**", "/qrcode/**", "/login/**", "/scan/**", "/authenticate/**",
            "/oauth/token/revokeById/**", "/oauth/token/**", "/oauth2/token/**", "/oauth/check_token/**",
            "/oauth/authorize/**", "/v3/api-docs/**", "/swagger-resources/**", "/configuration/ui",
            "/configuration/security", "/swagger-ui/**", "/webjars/**", "/swagger-ui.html", "/oauth2/**", "/error/**",
            "/actuator/**", "/ott/sent", "/login/ott", "/ott/**", "/ott/submit", "/chat/**", "/vector-stores/**", "/mcp/message", "/files/**"
    };
    private static final String LOGIN_FORM_URL = "/login";
    private static final String JSESSIONID = "JSESSIONID";
    private static final String LOGOUT_URL = "/logout";
    private static final String AUTHORITIES = "authorities";

    private final AuthorizationRepository authorizationRepository;
    private final AuthorizationBuilderService authorizationBuilderService;
    private final UserRepository userRepository;
    private final CustomLdapProperties customLdapProperties;

    @Value("${jwt.key.path:./keys/jwt.key}")
    private String jwtKeyPath;

    /**
     * Configures the OAuth2 Authorization Server security filter chain with browser-level XSS protection headers.
     *
     * <h2>XSS Protection Headers</h2>
     * <p>This method configures HTTP security headers to help prevent XSS attacks at the browser level:</p>
     *
     * <h3>X-XSS-Protection Header</h3>
     * <p>Sets {@code X-XSS-Protection: 1; mode=block} which tells browsers to:</p>
     * <ul>
     *   <li>Enable their built-in XSS filter</li>
     *   <li>Block the page entirely (rather than sanitize) if an attack is detected</li>
     * </ul>
     * <p><em>Note: This header is deprecated in modern browsers and largely ignored.
     * Chrome removed support in 2019.</em></p>
     *
     * <h3>Content-Security-Policy Header</h3>
     * <p>Sets {@code Content-Security-Policy: script-src 'self'} which:</p>
     * <ul>
     *   <li>Only allows JavaScript from your own domain to execute</li>
     *   <li>Blocks inline scripts and scripts from external domains</li>
     *   <li>Prevents injected {@code <script>} tags from running</li>
     * </ul>
     *
     * <h2>Relationship to XssFilter</h2>
     * <table border="1">
     *   <caption>Defense Layers</caption>
     *   <tr><th>Layer</th><th>Protection</th></tr>
     *   <tr><td>{@link mb.oauth2authorizationserver.api.filter.XssFilter}</td>
     *       <td>Sanitizes input before it reaches your application</td></tr>
     *   <tr><td>Security Headers</td>
     *       <td>Tells browsers to block malicious scripts from executing</td></tr>
     * </table>
     *
     * <p>These are complementary defenses:</p>
     * <ul>
     *   <li>The filter prevents malicious data from being stored</li>
     *   <li>The headers prevent execution if malicious content somehow gets rendered</li>
     * </ul>
     *
     * <p>Both should be kept for defense-in-depth, though {@code XssFilter} provides the primary
     * protection since {@code X-XSS-Protection} is deprecated.</p>
     *
     * @param httpSecurity        the {@link HttpSecurity} to configure
     * @param objectMapper        the {@link ObjectMapper} for JSON serialization
     * @param accessDeniedHandler the custom {@link AccessDeniedHandler} for access denied responses
     * @return the configured {@link SecurityFilterChain}
     * @see mb.oauth2authorizationserver.api.filter.XssFilter
     * @see <a href="https://www.baeldung.com/spring-prevent-xss">Spring Prevent XSS</a>
     */
    @Bean
    @Order(1)
    @SuppressWarnings("java:S4502") // Suppress SonarQube CSRF warning after architectural review
    public SecurityFilterChain asSecurityFilterChain(HttpSecurity httpSecurity,
                                                     ObjectMapper objectMapper,
                                                     @Qualifier("customAccessDeniedHandler") AccessDeniedHandler accessDeniedHandler,
                                                     TokenService tokenService,
                                                     UserLoginAttemptService userLoginAttemptService,
                                                     CustomAuthenticationService customAuthenticationService,
                                                     MfaService mfaService,
                                                     RedissonClient redissonClient,
                                                     ObjectProvider<PqcTokenEndpointSupport> pqcTokenEndpointSupport) {
        OAuth2AuthorizationService oAuth2AuthorizationService = new OAuth2AuthorizationServiceImpl(authorizationRepository, authorizationBuilderService, redissonClient);
        OAuth2AuthorizationServerConfigurer authorizationServerConfigurer = new OAuth2AuthorizationServerConfigurer();

        httpSecurity
                .securityMatcher(authorizationServerConfigurer.getEndpointsMatcher())
                .with(authorizationServerConfigurer, Customizer.withDefaults())
                .authorizeHttpRequests(authorize -> (authorize.anyRequest()).authenticated())
                .getConfigurer(OAuth2AuthorizationServerConfigurer.class)
                .oidc(Customizer.withDefaults()); // Enable OpenID Connect 1.0

        httpSecurity
                .headers(headers ->
                        headers
                                .xssProtection(xss -> xss.headerValue(XXssProtectionHeaderWriter.HeaderValue.ENABLED_MODE_BLOCK))
                                .contentSecurityPolicy(cps -> cps.policyDirectives("script-src 'self'"))
                )
                .cors(AbstractHttpConfigurer::disable)
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(management -> management
                        .sessionFixation()
                        .migrateSession()
                        .sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED)
                        .maximumSessions(10)
                        .sessionRegistry(sessionRegistry()))
                .rememberMe(me -> me.rememberMeServices(rememberMeServices()))
                .oauth2ResourceServer(auth2ResourceServerConfigurer -> {
                    auth2ResourceServerConfigurer.authenticationEntryPoint(new AuthExceptionEntryPoint(objectMapper));
                    auth2ResourceServerConfigurer.accessDeniedHandler(accessDeniedHandler);
                    auth2ResourceServerConfigurer.jwt(Customizer.withDefaults());
                }).exceptionHandling(e -> e.authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint(LOGIN_FORM_URL)))
                .getConfigurer(OAuth2AuthorizationServerConfigurer.class)
                .tokenEndpoint(tokenEndpoint -> {
                    tokenEndpoint
                            .accessTokenRequestConverter(new CustomPasswordAuthenticationConverter())
                            .accessTokenRequestConverter(new LegacyOAuth2TokenEndpointAuthenticationConverter())
                            .authenticationProvider(new CustomPasswordAuthenticationProvider(oAuth2AuthorizationService, tokenGenerator(), userDetailsService(), tokenService, authorizationBuilderService, userLoginAttemptService, customAuthenticationService, mfaService))
                            .authenticationProvider(new CustomRefreshTokenAuthenticationProvider(oAuth2AuthorizationService, tokenGenerator()))
                            .accessTokenRequestConverter(new JwtBearerGrantAuthenticationConverter())
                            .authenticationProvider(new JwtBearerGrantAuthenticationProvider(oAuth2AuthorizationService, tokenGenerator()))
                            .accessTokenRequestConverters(getConverters())
                            .authenticationProviders(getProviders());
                    // Opt-in post-quantum grant (pqc.enabled=true). Only adds a converter and a provider; see docs/pqc/README.md.
                    pqcTokenEndpointSupport.ifAvailable(support -> support.configure(tokenEndpoint, oAuth2AuthorizationService));
                });

        return httpSecurity.build();
    }

    @Bean
    @Order(2)
    @SuppressWarnings("java:S4502") // Suppress SonarQube CSRF warning after architectural review
    public SecurityFilterChain appSecurityFilterChain(HttpSecurity http,
                                                      CustomOneTimeTokenServiceImpl customOneTimeTokenService,
                                                      OneTimeTokenSuccessHandlerImpl oneTimeTokenSuccessHandler,
                                                      ObjectMapper objectMapper,
                                                      @Qualifier("customAccessDeniedHandler") AccessDeniedHandler accessDeniedHandler,
                                                      @Qualifier("customAuthenticationProvider") CustomAuthenticationProvider customAuthenticationProvider) {
        var mfa = AuthorizationManagerFactories.multiFactor().requireFactors(FactorGrantedAuthority.PASSWORD_AUTHORITY, FactorGrantedAuthority.OTT_AUTHORITY).build();

        return http
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(ALLOWED_ENDPOINT_PATTERNS)
                        .permitAll()
                        .requestMatchers("/dashboard").access(mfa.authenticated())
                        .anyRequest()
                        .authenticated())
                .formLogin(formLogin -> formLogin
                        .loginPage(LOGIN_FORM_URL)
                        .successHandler((_, response, _) -> response.sendRedirect("/"))
                        .permitAll())
                .exceptionHandling(exception -> exception
                        .defaultAuthenticationEntryPointFor(new AuthExceptionEntryPoint(objectMapper), new MediaTypeRequestMatcher(MediaType.APPLICATION_JSON))
                        .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint(LOGIN_FORM_URL)))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(new AuthExceptionEntryPoint(objectMapper))
                        .accessDeniedHandler(accessDeniedHandler)
                        .jwt(Customizer.withDefaults()))
                // Not needed for OTT, but keeping session management consistent
                .headers(httpSecurityHeaders -> httpSecurityHeaders.frameOptions(HeadersConfigurer.FrameOptionsConfig::disable))
                .logout(Customizer.withDefaults())
                .oneTimeTokenLogin(oneTimeTokenLogin -> oneTimeTokenLogin
                        .tokenGenerationSuccessHandler(oneTimeTokenSuccessHandler)
                        .tokenService(customOneTimeTokenService)
                        .showDefaultSubmitPage(false)
                        .successHandler((_, response, _) -> response.sendRedirect("/success")))
                .authenticationProvider(customAuthenticationProvider)
                .build();
    }

    /**
     * The following method configures the security filter chain for MVC requests. It should be enabled, if there is login.html page is used for login.
     * <p>
     * {@code @Bean}
     * {@code @Order(3)}
     */
    @SuppressWarnings({"unused", "java:S4502"}) // Suppresses both the unused warning and the SonarQube CSRF hotspot
    public SecurityFilterChain mvcRequestSecurityFilterChain(HttpSecurity http,
                                                             @Qualifier("customSavedRequestAwareAuthenticationSuccessHandler") AuthenticationSuccessHandler customSavedRequestAwareAuthenticationSuccessHandler,
                                                             CustomSimpleUrlAuthenticationFailureHandler customSimpleUrlAuthenticationFailureHandler) {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers(ALLOWED_ENDPOINT_PATTERNS)
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .sessionManagement(management -> management
                        .sessionFixation()
                        .migrateSession()
                        .sessionCreationPolicy(SessionCreationPolicy.ALWAYS)
                        .maximumSessions(10)
                        .sessionRegistry(sessionRegistry()))
                .rememberMe(me -> me.rememberMeServices(rememberMeServices()))
                .formLogin(login -> {
                            login.authenticationDetailsSource(new CustomAuthenticationDetailsSource());
                            login.loginPage(LOGIN_FORM_URL);
                            login.successHandler(customSavedRequestAwareAuthenticationSuccessHandler);
                            login.failureHandler(customSimpleUrlAuthenticationFailureHandler);
                        }
                )
                .logout(logout -> {
                    logout.logoutRequestMatcher(PathPatternRequestMatcher.withDefaults().matcher(LOGOUT_URL));
                    logout.logoutSuccessUrl(LOGIN_FORM_URL);
                    logout.deleteCookies(JSESSIONID);
                    logout.invalidateHttpSession(true);
                })
                .oneTimeTokenLogin(Customizer.withDefaults())
                .authenticationProvider(daoAuthenticationProvider())
                .build();
    }

    @Bean
    public OAuth2TokenGenerator<OAuth2Token> tokenGenerator() {
        NimbusJwtEncoder jwtEncoder = new NimbusJwtEncoder(jwkSource());
        JwtGenerator jwtGenerator = new JwtGenerator(jwtEncoder);
        jwtGenerator.setJwtCustomizer(tokenCustomizer());
        OAuth2AccessTokenGenerator accessTokenGenerator = new OAuth2AccessTokenGenerator();
        OAuth2RefreshTokenGenerator refreshTokenGenerator = new OAuth2RefreshTokenGenerator();
        return new DelegatingOAuth2TokenGenerator(jwtGenerator, accessTokenGenerator, refreshTokenGenerator);
    }

    @Bean
    @Primary
    public UserDetailsService userDetailsService() {
        return new UserDetailsManagerImpl(userRepository);
    }

    @Bean
    public BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /***
     * Authentication Provider Configuration
     * -------------------------------
     * Authentication Provider Setup
     * -------------------------------
     * • DaoAuthenticationProvider Configuration
     *   - Configures a custom {@link DaoAuthenticationProvider} to authenticate users.
     *   - If only one {@link UserDetailsService} is defined, Spring Security automatically uses the default provider.
     *   - In cases of multiple {@link UserDetailsService} beans, manual configuration is required.
     *   - Associates the appropriate {@link UserDetailsService} with the provider.
     * -------------------------------
     * Multiple UserDetailsService Beans
     * -------------------------------
     * • Need for Custom AuthenticationProvider
     *   - When more than one {@link UserDetailsService} bean is defined (e.g., with {@link org.springframework.stereotype.Service} annotation),
     *     Spring Security cannot auto-select the correct one.
     *   - In such cases, you must explicitly configure the {@link AuthenticationProvider}.
     *   - Ensures the correct {@link UserDetailsService} is used for authentication.
     * -------------------------------
     * Password Encoder Setup
     * -------------------------------
     * • Password Encoder Configuration
     *   - Configures a {@link PasswordEncoder} for proper password validation during authentication.
     * -------------------------------
     * Return Value
     * -------------------------------
     * • DaoAuthenticationProvider
     *   - Returns a configured {@link DaoAuthenticationProvider} that uses the correct {@link UserDetailsService} and {@link PasswordEncoder}.
     */
    @Bean
    public DaoAuthenticationProvider daoAuthenticationProvider() {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(userDetailsService());
        provider.setPasswordEncoder(passwordEncoder());
        return provider;
    }

    @Bean
    public AuthorizationServerSettings authorizationServerSettings() {
        return AuthorizationServerSettings.builder().build();
    }

    @Bean
    public OAuth2AuthorizationConsentService oAuth2AuthorizationConsentService() {
        return new InMemoryOAuth2AuthorizationConsentService();
    }

    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    @Bean
    public SpringSessionRememberMeServices rememberMeServices() {
        SpringSessionRememberMeServices rememberMeServices = new SpringSessionRememberMeServices();
        rememberMeServices.setAlwaysRemember(true);
        return rememberMeServices;
    }

    @Bean
    public SpringSecurityDialect securityDialect() {
        return new SpringSecurityDialect();
    }

    @Bean
    public OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
        return context -> {
            Authentication principal = context.getPrincipal();
            if (context.getTokenType().getValue().equals("id_token")) {
                context.getClaims().claim("Test", "Test Id Token");
            }
            if (context.getTokenType().getValue().equals("access_token")) {
                context.getClaims().claim("Test", "Test Access Token");
                if (Objects.nonNull(principal)) {
                    Set<String> authorities = principal.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
                    context.getClaims().claim(AUTHORITIES, authorities).claim("user", principal.getName());
                }
            }
            if (Objects.nonNull(principal) && principal.getDetails() instanceof CustomPasswordUser(SecurityUser user)) {
                if (new AuthorizationGrantType(ServiceConstants.CUSTOM_PASSWORD).equals(context.getAuthorizationGrantType())) {
                    updateContextClaims(context, user);
                }
            } else if (AuthorizationGrantType.REFRESH_TOKEN.equals(context.getAuthorizationGrantType()) && Objects.nonNull(context.getAuthorization())) {
                String username = String.valueOf(context.getAuthorization().getAttributes().get(ServiceConstants.USERNAME_WITH_UNDERSCORE));
                try {
                    SecurityUser user = (SecurityUser) userDetailsService().loadUserByUsername(username);
                    updateContextClaims(context, user);
                } catch (Exception _) {
                    log.warn("Failed to load user for refresh token claims: {}", username);
                }
            } else {
                if (AuthorizationGrantType.AUTHORIZATION_CODE.equals(context.getAuthorizationGrantType()) && Objects.nonNull(context.getAuthorization())) {
                    context.getAuthorization().getPrincipalName();
                    try {
                        SecurityUser user = (SecurityUser) userDetailsService().loadUserByUsername(context.getAuthorization().getPrincipalName());
                        updateContextClaims(context, user);
                    } catch (Exception _) {
                        log.warn("Failed to load user for authorization code claims: {}", context.getAuthorization().getPrincipalName());
                    }
                }
            }
            customizeRefreshToken(context, principal);
        };
    }

    @Bean
    public JwtDecoder jwtDecoder(JWKSource<SecurityContext> jwkSource) {
        return OAuth2AuthorizationServerConfiguration.jwtDecoder(jwkSource);
    }

    @Bean
    public JWKSource<SecurityContext> jwkSource() {
        RSAKey rsaKey = SecurityUtils.loadOrGenerateRsa(jwtKeyPath);
        JWKSet jwkSet = new JWKSet(rsaKey);
        return (jwkSelector, _) -> jwkSelector.select(jwkSet);
    }

    @Bean
    ApplicationListener<@NonNull AuthenticationSuccessEvent> successEvent() {
        return event -> log.info("Success login AuthenticationClassName: {} - AuthenticationName: {}", event.getAuthentication().getClass().getSimpleName(), event.getAuthentication().getName());
    }

    @Bean
    ApplicationListener<@NonNull AuthenticationFailureBadCredentialsEvent> failureEvent() {
        return event -> log.info("Bad credentials login AuthenticationClassName: {} - AuthenticationName: {}", event.getAuthentication().getClass().getSimpleName(), event.getAuthentication().getName());
    }

    @Bean
    @Conditional(LdapConfiguredCondition.class)
    public LdapTemplate ldapTemplate() {
        return new LdapTemplate(contextSource());
    }

    @Bean
    @Conditional(LdapConfiguredCondition.class)
    public LdapContextSource contextSource() {
        LdapContextSource ldapContextSource = new LdapContextSource();
        ldapContextSource.setUrl(customLdapProperties.getUrls()[0]);
        ldapContextSource.setUserDn(customLdapProperties.getUserDn());
        ldapContextSource.setPassword(customLdapProperties.getPassword());
        return ldapContextSource;
    }

    @Bean
    @Conditional(LdapConfiguredCondition.class)
    public AuthenticationManager ldapAuthenticationManager(BaseLdapPathContextSource source) {
        LdapBindAuthenticationManagerFactory factory = new LdapBindAuthenticationManagerFactory(source);
        factory.setUserSearchBase(customLdapProperties.getUserSearchBase());
        factory.setUserSearchFilter(customLdapProperties.getUserSearchFilter());
        return factory.createAuthenticationManager();
    }

    @Bean
    @Primary
    public AuthenticationManager authenticationManager() throws Exception {
        List<AuthenticationProvider> providers = new ArrayList<>();

        // Add DAO authentication provider
        providers.add(daoAuthenticationProvider());

        // Add LDAP provider if configured
        if (customLdapProperties.isValid()) {
            try {
                LdapBindAuthenticationManagerFactory factory = new LdapBindAuthenticationManagerFactory(contextSource());
                factory.setUserSearchBase(customLdapProperties.getUserSearchBase());
                factory.setUserSearchFilter(customLdapProperties.getUserSearchFilter());

                // Create a wrapper provider for LDAP
                AuthenticationProvider ldapProvider = new AuthenticationProvider() {
                    private final AuthenticationManager ldapManager = factory.createAuthenticationManager();

                    @Override
                    public Authentication authenticate(@NonNull Authentication authentication) throws AuthenticationException {
                        return ldapManager.authenticate(authentication);
                    }

                    @Override
                    public boolean supports(@NonNull Class<?> authentication) {
                        return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
                    }
                };
                providers.add(ldapProvider);
            } catch (Exception e) {
                log.warn("Failed to configure LDAP authentication, using only DAO authentication", e);
            }
        }

        return new ProviderManager(providers);
    }

    private Consumer<List<AuthenticationProvider>> getProviders() {
        return providers -> providers.forEach(authenticationProvider -> log.info("authenticationProvider: {}", authenticationProvider));
    }

    private Consumer<List<AuthenticationConverter>> getConverters() {
        return converters -> converters.forEach(authenticationConverter -> log.info("authenticationConverter: {}", authenticationConverter));
    }

    private void updateContextClaims(JwtEncodingContext context, SecurityUser user) {
        context.getClaims()
                .claim(ServiceConstants.USERNAME_WITH_UNDERSCORE, user.getUsername())
                .claim(ServiceConstants.SCOPE, context.getRegisteredClient().getScopes())
                .claim(ServiceConstants.ORGANIZATION, user.getFirstName() + " " + user.getLastName())
                .claim(ServiceConstants.USER_FULL_NAME, user.getFirstName() + " " + user.getLastName())
                .claim(ServiceConstants.USER_ID, user.getId())
                .claim(ServiceConstants.CLIENT_ID_WITH_UNDERSCORE, context.getRegisteredClient().getClientId());
    }

    private void customizeRefreshToken(JwtEncodingContext context, Authentication principal) {
        if (AuthorizationGrantType.REFRESH_TOKEN.equals(context.getAuthorizationGrantType()) && OAuth2TokenType.REFRESH_TOKEN.equals(context.getTokenType())) {
            OAuth2Authorization authorization = context.getAuthorization();
            if (authorization != null) {
                OAuth2Authorization.Token<OAuth2AccessToken> oAuth2AccessTokenToken = authorization.getToken(OAuth2AccessToken.class);
                if (Objects.nonNull(oAuth2AccessTokenToken) && oAuth2AccessTokenToken.getClaims() != null) {
                    context.getClaims().claim("Test", "Test Access Token");
                    Set<String> authorities = principal.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
                    context.getClaims().claim(AUTHORITIES, authorities).claim("user", principal.getName());
                }
            }
        }
    }
}
