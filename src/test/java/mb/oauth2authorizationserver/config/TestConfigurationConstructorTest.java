package mb.oauth2authorizationserver.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.lang.reflect.Modifier;

import static org.assertj.core.api.Assertions.assertThat;

class TestConfigurationConstructorTest {

    @ParameterizedTest
    @ValueSource(classes = {
            LldapTestConfiguration.class,
            MinioTestConfiguration.class,
            OracleCustomTestConfiguration.class,
            RedisCustomTestConfiguration.class
    })
    void constructor_ShouldBePrivateAndDisableProxies_WhenTestConfigurationIsDeclared(Class<?> configurationClass) throws NoSuchMethodException {
        // Arrange
        // Act
        int modifiers = configurationClass.getDeclaredConstructor().getModifiers();

        // Assertions
        assertThat(Modifier.isPrivate(modifiers)).isTrue();
        assertThat(configurationClass.getAnnotation(TestConfiguration.class).proxyBeanMethods()).isFalse();
    }

    @Test
    void context_ShouldInstantiateConfigurations_WhenConstructorsArePrivate() {
        // Arrange
        // Act
        try (var context = new AnnotationConfigApplicationContext(OracleCustomTestConfiguration.class, RedisCustomTestConfiguration.class)) {
            // Assertions
            assertThat(context.getBean(OracleCustomTestConfiguration.class)).isNotNull();
            assertThat(context.getBean(RedisCustomTestConfiguration.class)).isNotNull();
        }
    }
}
