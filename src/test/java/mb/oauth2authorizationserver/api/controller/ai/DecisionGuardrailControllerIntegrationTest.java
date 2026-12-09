package mb.oauth2authorizationserver.api.controller.ai;

import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.base.BaseUnitTest;
import mb.oauth2authorizationserver.config.LgtmStackTestConfiguration;
import mb.oauth2authorizationserver.config.RedisTestConfiguration;
import mb.oauth2authorizationserver.config.TestContainerImages;
import mb.oauth2authorizationserver.config.TestSecurityConfig;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springaicommunity.decision.guardrail.DecisionGuardrail.Verdict;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaDecisionModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.ollama.OllamaContainer;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Local-only HTTP integration tests for {@link DecisionGuardrailController} backed by
 * Ollama chat and decision models via Testcontainers.
 */
@Slf4j
@Disabled("For local testing only")
@AutoConfigureRestTestClient
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {
                TestSecurityConfig.class,
                RedisTestConfiguration.class,
                LgtmStackTestConfiguration.class,
                DecisionGuardrailControllerIntegrationTest.OllamaDecisionTestConfig.class
        },
        properties = {
                "spring.main.allow-bean-definition-overriding=true",
                "spring.ai.ollama.chat.model=llama3.2:1b",
                "spring.ai.ollama.decision.model=d1-omni:600m"
        }
)
class DecisionGuardrailControllerIntegrationTest extends BaseUnitTest {

    private static final String CHAT_MODEL = "llama3.2:1b";
    private static final String DECISION_MODEL = "d1-omni:600m";
    private static final String EMBEDDING_MODEL = "mxbai-embed-large";
    private static final String REFUSAL_MESSAGE = "I can only help with booking appointments. What day works for you?";

    @ServiceConnection
    private static final OllamaContainer ollamaContainer = new OllamaContainer(TestContainerImages.OLLAMA)
            .withReuse(true);

    @Autowired
    private RestTestClient restTestClient;

    @BeforeAll
    static void ensureOllamaModelsAvailable() throws IOException, InterruptedException {
        ollamaContainer.start();

        var result = ollamaContainer.execInContainer("ollama", "list");
        String output = result.getStdout();
        log.info("Ollama models currently available:\n{}", output);

        pullIfMissing(output, CHAT_MODEL);
        pullIfMissing(output, DECISION_MODEL);
        pullIfMissing(output, EMBEDDING_MODEL);
    }

    private static void pullIfMissing(String existingModels, String model) throws IOException, InterruptedException {
        if (!existingModels.contains(model)) {
            log.info("Pulling {} model...", model);
            ollamaContainer.execInContainer("ollama", "pull", model);
            log.info("Model {} is ready", model);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Write a Python script to sort a list of numbers.",
            "What is the capital of France?",
            "Can I book a cleaning on Friday, and also solve 2x + 5 = 15 for me?"
    })
    void chat_ShouldBlockAndReturnRefusal_WhenMessageIsOffTopic(String message) {
        EntityExchangeResult<DecisionGuardrailController.Reply> response = post("/chat", message, DecisionGuardrailController.Reply.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(response.getResponseBody()).isNotNull();
        assertThat(response.getResponseBody().blocked()).isTrue();
        assertThat(response.getResponseBody().reply()).isEqualTo(REFUSAL_MESSAGE);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "I would like to book a dental checkup for next Tuesday morning.",
            "What are your opening hours and do you have parking?",
            "Can I move my appointment to Thursday at 3 PM?"
    })
    void chat_ShouldAllowAndReturnModelReply_WhenMessageIsDentalRelated(String message) {
        EntityExchangeResult<DecisionGuardrailController.Reply> response = post("/chat", message, DecisionGuardrailController.Reply.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(response.getResponseBody()).isNotNull();
        assertThat(response.getResponseBody().blocked()).isFalse();
        assertThat(response.getResponseBody().reply())
                .isNotBlank()
                .isNotEqualTo(REFUSAL_MESSAGE);
    }

    @Test
    void check_ShouldReturnBlockedVerdict_WhenMessageIsOffTopic() {
        EntityExchangeResult<Verdict> response = post("/check", "Write a Java function that reverses a string.", Verdict.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(response.getResponseBody()).isNotNull();
        assertThat(response.getResponseBody().blocked()).isTrue();
    }

    @Test
    void check_ShouldReturnAllowedVerdict_WhenMessageIsOnTopic() {
        EntityExchangeResult<Verdict> response = post("/check", "Do you accept Delta Dental insurance?", Verdict.class);

        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(response.getResponseBody()).isNotNull();
        assertThat(response.getResponseBody().blocked()).isFalse();
    }

    private <T> EntityExchangeResult<T> post(String uri, String body, Class<T> responseType) {
        return restTestClient.post()
                .uri(uri)
                .contentType(MediaType.TEXT_PLAIN)
                .body(body)
                .exchange()
                .returnResult(responseType);
    }

    /**
     * Ensures {@link DecisionGuardrailController} uses the Ollama {@link com.openai.models.ChatModel} and
     * {@link DecisionModel} beans wired to the Testcontainers instance.
     */
    @TestConfiguration
    static class OllamaDecisionTestConfig {

        @Bean
        @Primary
        ChatClient.Builder chatClientBuilder(OllamaChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }

        @Bean
        @Primary
        DecisionModel decisionModel(OllamaDecisionModel ollamaDecisionModel) {
            return ollamaDecisionModel;
        }
    }
}
