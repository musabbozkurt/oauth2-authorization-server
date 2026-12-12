package mb.oauth2authorizationserver.config;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.testcontainers.ollama.OllamaContainer;

import java.io.IOException;

/**
 * One Ollama container shared by every test class in the JVM, so it is started once
 * and models pulled by one class are reused by the next.
 * <p>
 * Usage: {@code @ServiceConnection private static final OllamaContainer ollama = OllamaTestContainer.get();}
 * then call {@link #start(String...)} before the Spring context is created.
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class OllamaTestContainer {

    // Shared for the whole JVM on purpose; Testcontainers' Ryuk removes it when the JVM exits, so no try-with-resources
    private static final OllamaContainer CONTAINER = new OllamaContainer(TestContainerImages.OLLAMA).withReuse(true);

    /**
     * The shared container, not started yet. Starting is left to {@link #start(String...)}, so classes that are
     * disabled never start it.
     */
    public static OllamaContainer get() {
        return CONTAINER;
    }

    /**
     * Starts the container if needed and pulls the given models that are not installed yet.
     */
    public static void start(String... models) {
        CONTAINER.start();
        try {
            String installed = CONTAINER.execInContainer("ollama", "list").getStdout();
            for (String model : models) {
                if (!installed.contains(model)) {
                    pull(model);
                }
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to prepare Ollama container", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while preparing Ollama container", e);
        }
    }

    private static void pull(String model) throws IOException, InterruptedException {
        log.info("Pulling Ollama model '{}' (large download, may take several minutes)...", model);
        var result = CONTAINER.execInContainer("ollama", "pull", model);
        if (result.getExitCode() != 0) {
            throw new IllegalStateException("ollama pull %s failed: %s".formatted(model, result.getStderr()));
        }
        log.info("Pulled Ollama model '{}'", model);
    }
}
