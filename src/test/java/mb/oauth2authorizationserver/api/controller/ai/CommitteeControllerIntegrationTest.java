package mb.oauth2authorizationserver.api.controller.ai;

import mb.oauth2authorizationserver.api.response.ReviewResponse;
import mb.oauth2authorizationserver.base.BaseUnitTest;
import mb.oauth2authorizationserver.config.LgtmStackTestConfiguration;
import mb.oauth2authorizationserver.config.OllamaTestContainer;
import mb.oauth2authorizationserver.config.RedisTestConfiguration;
import mb.oauth2authorizationserver.config.TestSecurityConfig;
import mb.oauth2authorizationserver.model.committee.Submission;
import mb.oauth2authorizationserver.model.enums.Verdict;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Scope;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.ollama.OllamaContainer;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Local-only HTTP integration tests for {@link CommitteeController} backed by a free Ollama
 * model via Testcontainers. Disabled in CI because pulling and running a model is heavy.
 * <p>
 * A small model scores differently on every run, so the tests assert the flow (status codes, response
 * shape, pause/resume) rather than a specific verdict.
 */
@Disabled("For local testing only")
@AutoConfigureRestTestClient
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {
                TestSecurityConfig.class,
                RedisTestConfiguration.class,
                LgtmStackTestConfiguration.class,
                CommitteeControllerIntegrationTest.OllamaChatClientTestConfig.class
        },
        properties = {
                "spring.main.allow-bean-definition-overriding=true",
                "spring.ai.ollama.chat.model=" + CommitteeControllerIntegrationTest.REVIEW_MODEL,
                "spring.ai.ollama.decision.model=d1-omni:600m",
                "app.committee.checkpoint-dir=target/committee-checkpoints-it"
        }
)
class CommitteeControllerIntegrationTest extends BaseUnitTest {

    // The 1B default model cannot reliably produce the structured JSON the reviewers must return
    static final String REVIEW_MODEL = "qwen2.5:3b";

    // The globally registered decision guardrail and chat memory advisors need these two models as well
    private static final String DECISION_MODEL = "d1-omni:600m";
    private static final String EMBEDDING_MODEL = "mxbai-embed-large";

    @ServiceConnection
    private static final OllamaContainer ollamaContainer = OllamaTestContainer.get();

    @Autowired
    private RestTestClient restTestClient;

    @BeforeAll
    static void ensureOllamaModelAvailable() {
        OllamaTestContainer.start(REVIEW_MODEL, DECISION_MODEL, EMBEDDING_MODEL);
    }

    @Test
    void topics_ShouldListBuiltInTopics_WhenApplicationStarts() {
        // Arrange
        // Act
        EntityExchangeResult<String> response = restTestClient.get().uri("/api/committee/topics").exchange().returnResult(String.class);

        // Assertions
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(response.getResponseBody()).contains("\"talk\"", "\"pull-request\"", "\"job-application\"", "\"feature-proposal\"");
    }

    @ParameterizedTest
    @ValueSource(strings = {"talk", "pull-request", "job-application", "feature-proposal"})
    void review_ShouldReturnVerdictOrPause_WhenTopicIsReviewedByOllama(String topic) {
        // Arrange
        Submission submission = new Submission("Testing Spring Boot 4 apps with Testcontainers", "Real databases in every test, without slow builds.", Map.of("Level", "INTERMEDIATE"));

        // Act
        EntityExchangeResult<ReviewResponse> response = review(topic, "it-" + UUID.randomUUID(), submission);

        // Assertions
        assertThat(response.getStatus()).isIn(HttpStatus.OK, HttpStatus.ACCEPTED);
        ReviewResponse body = response.getResponseBody();
        assertThat(body).isNotNull();
        assertThat(body.topic()).isEqualTo(topic);
        assertThat(body.verdict()).isNotNull();
        if (response.getStatus() == HttpStatus.ACCEPTED) {
            assertThat(body.status()).isEqualTo("PAUSED_FOR_ORGANIZER");
            assertThat(body.verdict()).isEqualTo(Verdict.ORGANIZER_DECIDES);
            assertThat(body.panel().scores()).hasSize(3);
        } else {
            assertThat(body.status()).isEqualTo("COMPLETED");
            assertThat(body.verdict()).isIn(Verdict.ACCEPTED, Verdict.REJECTED);
        }
    }

    @Test
    void decide_ShouldResolvePausedRun_WhenOrganizerAnswers() {
        // Arrange: a clearly vague submission tends to land in the middle; skip the check when the model is decisive
        String runId = "it-" + UUID.randomUUID();
        EntityExchangeResult<ReviewResponse> review = review("talk", runId, new Submission("Some lessons", "A general talk about Spring.", Map.of("Track", "SPRING")));
        Assumptions.assumeTrue(review.getStatus() == HttpStatus.ACCEPTED, "model gave a final verdict, nothing to resume");

        // Act
        EntityExchangeResult<ReviewResponse> decision = restTestClient.post()
                .uri("/api/committee/talk/{runId}/decide?accept=true", runId)
                .exchange()
                .returnResult(ReviewResponse.class);

        // Assertions
        assertThat(decision.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(decision.getResponseBody()).isNotNull();
        assertThat(decision.getResponseBody().status()).isEqualTo("RESOLVED");
        assertThat(decision.getResponseBody().verdict()).isEqualTo(Verdict.ACCEPTED);
    }

    @Test
    void review_ShouldReturnNotFound_WhenTopicIsUnknown() {
        // Arrange
        // Act
        EntityExchangeResult<String> response = restTestClient.post()
                .uri("/api/committee/unknown/run-1/review")
                .header("Content-Type", "application/json")
                .body(new Submission("t", "d", Map.of()))
                .exchange()
                .returnResult(String.class);

        // Assertions
        assertThat(response.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private EntityExchangeResult<ReviewResponse> review(String topic, String runId, Submission submission) {
        return restTestClient.post()
                .uri("/api/committee/{topic}/{runId}/review", topic, runId)
                .header("Content-Type", "application/json")
                .body(submission)
                .exchange()
                .returnResult(ReviewResponse.class);
    }

    /**
     * Overrides {@code OpenAIConfig#chatClientBuilder} so the committee reviewers talk to the free
     * Ollama model instead of OpenAI.
     */
    @TestConfiguration
    static class OllamaChatClientTestConfig {

        @Bean
        @Primary
        @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
        ChatClient.Builder chatClientBuilder(OllamaChatModel chatModel) {
            return ChatClient.builder(chatModel);
        }
    }
}
