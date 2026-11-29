package mb.oauth2authorizationserver.config;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Container images used by tests. Images that exist in docker-compose.yml are read from there,
 * so that file stays the single source of truth for their versions.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TestContainerImages {

    // Not part of docker-compose.yml
    public static final String POSTGRES = "postgres:18.6-alpine";
    public static final String ORACLE = "gvenzl/oracle-free:23-slim-faststart";

    private static final Path COMPOSE_FILE = Path.of("docker-compose.yml");
    private static final String IMAGE_KEY = "image:";

    public static final String REDIS = composeImage("redis");
    public static final String OLLAMA = composeImage("ollama");
    public static final String LGTM = composeImage("grafana-lgtm");
    public static final String LLDAP = composeImage("lldap");
    public static final String MINIO = composeImage("minio");

    List<String> lines = Files.readAllLines(COMPOSE_FILE);
        List<String> lines;
        try {
            lines = Files.readAllLines(COMPOSE_FILE);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read " + COMPOSE_FILE.toAbsolutePath(), e);
        }
        String header = "  " + service + ":";
        boolean inService = false;
        for (String line : lines) {
            if (line.equals(header)) {
                inService = true;
            } else if (inService) {
                if (!line.isBlank() && !line.startsWith("   ")) {
                    break;
                }
                String trimmed = line.strip();
                if (trimmed.startsWith(IMAGE_KEY)) {
                    return imageValue(trimmed.substring(IMAGE_KEY.length()));
                }
            }
        }
        throw new IllegalStateException("No image found for service '" + service + "' in " + COMPOSE_FILE);
    }

    private static String imageValue(String raw) {
        String value = raw.strip();
        int comment = value.indexOf(" #");
        if (comment >= 0) {
            value = value.substring(0, comment).strip();
        }
        return value.replace("'", "").replace("\"", "");
    }
}
