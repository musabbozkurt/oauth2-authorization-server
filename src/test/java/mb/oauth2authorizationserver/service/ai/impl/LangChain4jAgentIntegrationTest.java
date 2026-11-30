package mb.oauth2authorizationserver.service.ai.impl;

import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.config.TestContainerImages;
import mb.oauth2authorizationserver.config.ai.factory.AgentFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.testcontainers.ollama.OllamaContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Runs a LangChain4j agent against a small tool-capable model in a Testcontainers Ollama.
 * Disabled by default because it pulls a model; remove @Disabled to run locally.
 */
@Slf4j
@Disabled("For local testing only")
class LangChain4jAgentIntegrationTest {

    private static final String MODEL = "qwen3:0.6b";

    private static final OllamaContainer OLLAMA = new OllamaContainer(TestContainerImages.OLLAMA).withReuse(true);

    private static AgentTools tools;
    private static WeatherTool weatherTool;
    private static AssistantAgent agent;

    @BeforeAll
    static void setUp() throws Exception {
        OLLAMA.start();
        if (!OLLAMA.execInContainer("ollama", "list").getStdout().contains(MODEL)) {
            log.info("Pulling Ollama model '{}'...", MODEL);
            var result = OLLAMA.execInContainer("ollama", "pull", MODEL);
            assertThat(result.getExitCode()).as("ollama pull %s: %s", MODEL, result.getStderr()).isZero();
        }
        tools = new AgentTools();
        weatherTool = new WeatherTool();
        agent = AgentFactory.create(AgentFactory.ollamaChatModel(OLLAMA.getEndpoint(), MODEL), tools, weatherTool);
    }

    @Test
    void chat_ShouldInvokeAddTool_WhenAskedToAddNumbers() {
        // Arrange
        String conversationId = "tool-conversation";

        // Act
        String answer = agent.chat(conversationId, "What is 1234 plus 4321? Use the add tool.");

        // Assertions
        assertThat(tools.invocations()).contains("add");
        assertThat(answer).contains("5555");
    }

    @Test
    void chat_ShouldInvokeWeatherTool_WhenAskedAboutWeather() {
        // Arrange
        String conversationId = "weather-conversation";

        // Act
        String answer = agent.chat(conversationId, "What is the weather in Istanbul? Use the weather tool.");

        // Assertions
        assertThat(weatherTool.requestedCities()).contains("istanbul");
        assertThat(answer).containsIgnoringCase("24");
    }

    @Test
    void chat_ShouldRememberName_WhenSameConversationIdIsUsed() {
        // Arrange
        String conversationId = "memory-conversation";
        agent.chat(conversationId, "My name is Musab. Just say OK.");

        // Act
        String answer = agent.chat(conversationId, "What is my name?");

        // Assertions
        assertThat(answer).containsIgnoringCase("Musab");
    }

    @Test
    void chat_ShouldNotLeakMemory_WhenDifferentConversationIdIsUsed() {
        // Arrange
        agent.chat("owner-conversation", "My secret word is pineapple. Just say OK.");

        // Act
        String answer = agent.chat("other-conversation", "What is my secret word?");

        // Assertions
        assertThat(answer).doesNotContainIgnoringCase("pineapple");
    }
}
