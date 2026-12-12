package mb.oauth2authorizationserver.api.controller.ai;

import mb.oauth2authorizationserver.base.BaseUnitTest;
import mb.oauth2authorizationserver.config.OllamaTestContainer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springaicommunity.acp.harness.client.AcpHarnessClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.ollama.OllamaContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Local-only tests that drive a real ACP agent CLI against Ollama running in Testcontainers.
 * Subclasses pick the runtime and carry {@code @Disabled}; the agent CLI must be installed
 * (see docs/agent/acp-harness/how_to.md).
 */
abstract class AbstractAcpHarnessIntegrationTest extends BaseUnitTest {

    private static final OllamaContainer ollamaContainer = OllamaTestContainer.get();

    @Autowired
    private AcpHarnessClient acpHarnessClient;

    @BeforeAll
    static void startOllamaWithModel() {
        OllamaTestContainer.start(MODEL);
    }

    @DynamicPropertySource
    static void agentProvider(DynamicPropertyRegistry registry) {
        ollamaContainer.start();
        registry.add("spring.ai.acp.harness.provider.base-url", () -> ollamaContainer.getEndpoint() + "/v1");
        registry.add("spring.ai.acp.harness.model", () -> MODEL);
    }

    static String ollamaOpenAiEndpoint() {
        ollamaContainer.start();
        return ollamaContainer.getEndpoint() + "/v1";
    }

    abstract String expectedRuntimeId();

    @Test
    void prompt_ShouldReturnAnswer_WhenAgentRunsAgainstOllama() {
        String answer = acpHarnessClient.prompt("Reply with one short sentence saying hello.").call().content();

        assertThat(acpHarnessClient.runtimeId()).isEqualTo(expectedRuntimeId());
        assertThat(answer).isNotBlank();
    }
}
