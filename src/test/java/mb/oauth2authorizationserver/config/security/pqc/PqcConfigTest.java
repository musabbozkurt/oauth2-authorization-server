package mb.oauth2authorizationserver.config.security.pqc;

import mb.oauth2authorizationserver.config.security.service.CustomAuthenticationService;
import mb.oauth2authorizationserver.config.security.service.UserLoginAttemptService;
import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.authorization.token.JwtEncodingContext;
import org.springframework.security.oauth2.server.authorization.token.OAuth2TokenCustomizer;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.mockito.Mockito.mock;

/**
 * Verifies the on/off switch of the PQ flow: nothing is created by default, everything is wired when enabled.
 */
class PqcConfigTest {

    @TempDir
    Path keyDirectory;

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(ExistingBeans.class, PqcConfig.class);
    }

    @Test
    void context_ShouldCreateNoPqcBeans_WhenPqcIsDisabledByDefault() {
        // Arrange
        // Act
        runner().run(context -> {
            // Assertions
            assertThat(context).doesNotHaveBean(PqcKeyService.class);
            assertThat(context).doesNotHaveBean(PqcTokenEndpointSupport.class);
            assertThat(context).hasSingleBean(JwtDecoder.class);
        });
    }

    @Test
    void context_ShouldWirePqcBeans_WhenPqcIsEnabled() {
        // Arrange
        // Act
        runner()
                .withPropertyValues(
                        "pqc.enabled=true",
                        "pqc.algorithm=ML-DSA-44",
                        "pqc.key-directory=" + keyDirectory,
                        "pqc.jwks-path=/oauth2/pqc/jwks")
                .run(context -> {
                    // Assertions
                    assertThat(context).hasSingleBean(PqcKeyService.class);
                    assertThat(context).hasSingleBean(PqcTokenEndpointSupport.class);
                    assertThat(context.getBean(PqcKeyService.class).getAlgorithm()).isEqualTo(PqcAlgorithm.ML_DSA_44);

                    JwtDecoder primary = context.getBean(JwtDecoder.class);
                    assertInstanceOf(PqcAwareJwtDecoder.class, primary);
                    assertNotSame(primary, context.getBean("jwtDecoder"));
                });
    }

    @Configuration
    @EnableConfigurationProperties(PqcProperties.class)
    static class ExistingBeans {

        @Bean
        JwtDecoder jwtDecoder() {
            return mock(JwtDecoder.class);
        }

        @Bean
        OAuth2TokenCustomizer<JwtEncodingContext> tokenCustomizer() {
            return _ -> {
            };
        }

        @Bean
        UserDetailsService userDetailsService() {
            return mock(UserDetailsService.class);
        }

        @Bean
        UserLoginAttemptService userLoginAttemptService() {
            return mock(UserLoginAttemptService.class);
        }

        @Bean
        CustomAuthenticationService customAuthenticationService() {
            return mock(CustomAuthenticationService.class);
        }
    }
}
