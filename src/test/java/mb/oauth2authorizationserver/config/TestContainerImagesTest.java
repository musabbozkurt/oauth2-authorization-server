package mb.oauth2authorizationserver.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class TestContainerImagesTest {

    private static final String IMAGE_WITH_TAG = "[\\w./-]+:[\\w.-]+";

    @ParameterizedTest
    @ValueSource(strings = {"redis", "ollama", "grafana-lgtm", "lldap", "minio"})
    void composeImages_ShouldMatchDockerComposeFile_WhenServiceIsDefined(String service) throws IOException {
        // Arrange
        String image = switch (service) {
            case "redis" -> TestContainerImages.REDIS;
            case "ollama" -> TestContainerImages.OLLAMA;
            case "grafana-lgtm" -> TestContainerImages.LGTM;
            case "lldap" -> TestContainerImages.LLDAP;
            default -> TestContainerImages.MINIO;
        };

        // Act
        String compose = Files.readString(Path.of("docker-compose.yml"));
        String serviceBlock = compose.substring(compose.indexOf("  " + service + ":\n"));

        // Assertions
        assertThat(image).matches(IMAGE_WITH_TAG);
        assertThat(serviceBlock.lines().map(String::strip))
                .anyMatch(line -> line.startsWith("image:") && line.replace("'", "").replace("\"", "").endsWith(image));
    }

    @Test
    void images_ShouldHaveExplicitTag_WhenDefined() {
        // Arrange
        // Act
        // Assertions
        assertThat(TestContainerImages.REDIS).matches(IMAGE_WITH_TAG);
        assertThat(TestContainerImages.OLLAMA).matches(IMAGE_WITH_TAG);
        assertThat(TestContainerImages.LGTM).matches(IMAGE_WITH_TAG);
        assertThat(TestContainerImages.LLDAP).matches(IMAGE_WITH_TAG);
        assertThat(TestContainerImages.MINIO).matches(IMAGE_WITH_TAG);
        assertThat(TestContainerImages.POSTGRES).matches(IMAGE_WITH_TAG);
        assertThat(TestContainerImages.ORACLE).matches(IMAGE_WITH_TAG);
    }

    @Test
    void images_ShouldNotUseLatestTag_WhenVersionIsPinned() {
        // Arrange
        // Act
        // Assertions
        assertThat(TestContainerImages.REDIS).doesNotEndWith(":latest");
        assertThat(TestContainerImages.OLLAMA).doesNotEndWith(":latest");
        assertThat(TestContainerImages.LGTM).doesNotEndWith(":latest");
        assertThat(TestContainerImages.LLDAP).doesNotEndWith(":latest");
        assertThat(TestContainerImages.POSTGRES).doesNotEndWith(":latest");
        assertThat(TestContainerImages.ORACLE).doesNotEndWith(":latest");
    }
}
