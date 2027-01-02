package mb.oauth2authorizationserver.api.controller.ai.harness;

import com.embabel.agent.spi.LlmService;
import com.embabel.agent.spi.support.springai.SpringAiLlmService;
import com.embabel.common.ai.model.LlmOptions;
import com.embabel.common.ai.model.OptionsConverter;
import mb.oauth2authorizationserver.base.BaseUnitTest;
import mb.oauth2authorizationserver.config.LgtmStackTestConfiguration;
import mb.oauth2authorizationserver.config.OllamaTestContainer;
import mb.oauth2authorizationserver.config.RedisTestConfiguration;
import mb.oauth2authorizationserver.config.TestSecurityConfig;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureRestTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.ollama.OllamaContainer;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/**
 * Local-only end-to-end integration tests for {@link mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform},
 * {@link mb.oauth2authorizationserver.api.controller.ai.harness.AgentHarnessRestController}, and {@link mb.oauth2authorizationserver.service.ai.harness.consumer.AgentHarnessRedisListener}
 * backed by a free Ollama model via Testcontainers, Redis Testcontainers, and the real database.
 *
 * <p>Disabled in CI because pulling and running local LLM models is resource-intensive.
 */
@Disabled("For local testing only")
@AutoConfigureRestTestClient
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {
                TestSecurityConfig.class,
                RedisTestConfiguration.class,
                LgtmStackTestConfiguration.class,
                AgentHarnessIntegrationTest.OllamaEmbabelBeans.class
        },
        properties = {
                "spring.main.allow-bean-definition-overriding=true",
                "spring.ai.ollama.chat.model=" + BaseUnitTest.MODEL,
                "embabel.models.default-llm=" + BaseUnitTest.MODEL
        }
)
class AgentHarnessIntegrationTest extends BaseUnitTest {

    private static final OllamaContainer ollamaContainer = OllamaTestContainer.get();

    @TempDir
    static Path tempWorkspace;

    static {
        OllamaTestContainer.start(MODEL);
    }

    @Autowired
    private RestTestClient restTestClient;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void dynamicProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.ollama.base-url", ollamaContainer::getEndpoint);
        registry.add("harness.workspace.root", () -> tempWorkspace.toAbsolutePath().toString());
    }

    @BeforeEach
    void setUp() throws IOException {
        Path policyFile = tempWorkspace.resolve("policies/product-policy.md");
        Files.createDirectories(policyFile.getParent());
        Files.writeString(policyFile, """
                Approve the product (approved=true) if ALL of the following are true:
                1. 'sku' is present and not empty.
                2. 'price' is a positive number greater than 0.
                3. 'name' does NOT contain the word 'counterfeit' or 'banned'.
                Otherwise set approved=false.
                """);

        // Ensure test table exists and seed PENDING rows for each test case
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS products (
                    id VARCHAR(64) PRIMARY KEY,
                    status VARCHAR(32) NOT NULL,
                    updated_at TIMESTAMP
                )
                """);

        jdbcTemplate.update("DELETE FROM products WHERE id IN ('prod-it-101', 'prod-it-202', 'prod-it-303', 'prod-it-404', 'prod-it-505', 'prod-it-606')");
        jdbcTemplate.update("INSERT INTO products (id, status) VALUES ('prod-it-101', 'PENDING')");
        jdbcTemplate.update("INSERT INTO products (id, status) VALUES ('prod-it-202', 'PENDING')");
        jdbcTemplate.update("INSERT INTO products (id, status) VALUES ('prod-it-303', 'PENDING')");
        jdbcTemplate.update("INSERT INTO products (id, status) VALUES ('prod-it-404', 'PENDING')");
        jdbcTemplate.update("INSERT INTO products (id, status) VALUES ('prod-it-505', 'PENDING')");
        jdbcTemplate.update("INSERT INTO products (id, status) VALUES ('prod-it-606', 'PENDING')");
    }

    @Test
    void approveProduct_ShouldEvaluateStageVerifyAndApprove_WhenValidProductSubmittedViaRest() {
        // Arrange
        String payload = """
                {
                  "sku": "SKU-IT-101",
                  "name": "Wireless Keyboard",
                  "price": 79.99
                }
                """;
        var request = new ProductApprovalRequest("prod-it-101", payload, "integration-tester@example.com");

        // Act
        EntityExchangeResult<WorkflowOutcome> response = restTestClient.post()
                .uri("/api/v1/harness/products/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .returnResult(WorkflowOutcome.class);

        // Assertions
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        WorkflowOutcome outcome = response.getResponseBody();
        assertThat(outcome).isNotNull();
        assertThat(outcome.entityId()).isEqualTo("prod-it-101");
        assertThat(outcome.finalStatus()).isEqualTo("APPROVED");
        assertThat(outcome.auditSummary()).isNotBlank();

        assertThat(tempWorkspace.resolve("staged/prod-it-101.json")).exists();
        String dbStatus = jdbcTemplate.queryForObject("SELECT status FROM products WHERE id = ?", String.class, "prod-it-101");
        assertThat(dbStatus).isEqualTo("APPROVED");
    }

    @Test
    void approveProduct_ShouldRejectAndSkipStaging_WhenProductViolatesPolicy() {
        // Arrange
        String payload = """
                {
                  "name": "Counterfeit Watch",
                  "price": -10
                }
                """;
        var request = new ProductApprovalRequest("prod-it-202", payload, "integration-tester@example.com");

        // Act
        EntityExchangeResult<WorkflowOutcome> response = restTestClient.post()
                .uri("/api/v1/harness/products/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .returnResult(WorkflowOutcome.class);

        // Assertions
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        WorkflowOutcome outcome = response.getResponseBody();
        assertThat(outcome).isNotNull();
        assertThat(outcome.entityId()).isEqualTo("prod-it-202");
        assertThat(outcome.finalStatus()).isEqualTo("REJECTED");

        assertThat(tempWorkspace.resolve("staged/prod-it-202.json")).doesNotExist();
        String dbStatus = jdbcTemplate.queryForObject("SELECT status FROM products WHERE id = ?", String.class, "prod-it-202");
        assertThat(dbStatus).isEqualTo("REJECTED");
    }

    @Test
    void onProductSubmission_ShouldProcessWorkflowAsynchronously_WhenPublishedToRedisPubSub() {
        // Arrange
        String payload = """
                {
                  "sku": "SKU-IT-303",
                  "name": "USB-C Hub",
                  "price": 34.50
                }
                """;
        var request = new ProductApprovalRequest("prod-it-303", payload, "redis-publisher@example.com");
        String payloadJson = objectMapper.writeValueAsString(request);

        // Act
        redisTemplate.convertAndSend("product.submission.requests", payloadJson);

        // Assertions
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            String dbStatus = jdbcTemplate.queryForObject("SELECT status FROM products WHERE id = ?", String.class, "prod-it-303");
            assertThat(dbStatus).isNotEqualTo("PENDING");
        });

        String finalDbStatus = jdbcTemplate.queryForObject("SELECT status FROM products WHERE id = ?", String.class, "prod-it-303");
        assertThat(finalDbStatus).isEqualTo("APPROVED");
        assertThat(tempWorkspace.resolve("staged/prod-it-303.json")).exists();
    }

    @Test
    void approveProduct_ShouldPublishOutcomeEventToRedisChannel_WhenWorkflowCompletes() {
        // Arrange
        var receivedEvents = new CopyOnWriteArrayList<String>();
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(redisTemplate.getRequiredConnectionFactory());
        MessageListener spyListener = (message, _) -> receivedEvents.add(new String(message.getBody(), StandardCharsets.UTF_8));
        container.addMessageListener(spyListener, new ChannelTopic("product.approval.events"));
        container.afterPropertiesSet();
        container.start();

        String payload = """
                {
                  "sku": "SKU-IT-404",
                  "name": "Mechanical Mouse",
                  "price": 49.90
                }
                """;
        var request = new ProductApprovalRequest("prod-it-404", payload, "integration-tester@example.com");

        try {
            // Act
            EntityExchangeResult<WorkflowOutcome> response = restTestClient.post()
                    .uri("/api/v1/harness/products/approve")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .exchange()
                    .returnResult(WorkflowOutcome.class);

            // Assertions
            assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
            await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                    assertThat(receivedEvents)
                            .anySatisfy(event -> assertThat(event)
                                    .contains("\"entityId\":\"prod-it-404\"")
                                    .contains("\"status\":\"APPROVED\"")
                            )
            );
        } finally {
            container.stop();
        }
    }

    @Test
    void onProductSubmission_ShouldRejectAndSkipStagingAsynchronously_WhenInvalidProductPublishedToRedis() {
        // Arrange
        String payload = """
                {
                  "name": "Counterfeit Bag",
                  "price": -5
                }
                """;
        var request = new ProductApprovalRequest("prod-it-505", payload, "redis-publisher@example.com");
        String payloadJson = objectMapper.writeValueAsString(request);

        // Act
        redisTemplate.convertAndSend("product.submission.requests", payloadJson);

        // Assertions
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            String dbStatus = jdbcTemplate.queryForObject("SELECT status FROM products WHERE id = ?", String.class, "prod-it-505");
            assertThat(dbStatus).isEqualTo("REJECTED");
        });
        assertThat(tempWorkspace.resolve("staged/prod-it-505.json")).doesNotExist();
    }

    @Test
    void approveProduct_ShouldRejectAndBlockStaging_WhenProductIdAttemptsPathTraversal() {
        // Arrange
        String payload = """
                {
                  "sku": "SKU-EVIL",
                  "name": "Normal Pen",
                  "price": 5.00
                }
                """;
        var maliciousRequest = new ProductApprovalRequest("../../escaped-product", payload, "attacker@example.com");

        // Act
        EntityExchangeResult<WorkflowOutcome> response = restTestClient.post()
                .uri("/api/v1/harness/products/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .body(maliciousRequest)
                .exchange()
                .returnResult(WorkflowOutcome.class);

        // Assertions
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(response.getResponseBody()).isNotNull();
        assertThat(response.getResponseBody().finalStatus()).isEqualTo("REJECTED");
        assertThat(tempWorkspace.resolve("escaped-product.json")).doesNotExist();
        assertThat(tempWorkspace.getParent().resolve("escaped-product.json")).doesNotExist();
    }

    @Test
    void approveProduct_ShouldUseFallbackPolicyAndApprove_WhenPolicyMarkdownFileIsMissing() throws IOException {
        // Arrange
        Files.deleteIfExists(tempWorkspace.resolve("policies/product-policy.md"));
        String payload = """
                {
                  "sku": "SKU-IT-606",
                  "name": "Laptop Stand",
                  "price": 29.99
                }
                """;
        var request = new ProductApprovalRequest("prod-it-606", payload, "integration-tester@example.com");

        // Act
        EntityExchangeResult<WorkflowOutcome> response = restTestClient.post()
                .uri("/api/v1/harness/products/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .exchange()
                .returnResult(WorkflowOutcome.class);

        // Assertions
        assertThat(response.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(response.getResponseBody()).isNotNull();
        assertThat(response.getResponseBody().finalStatus()).isEqualTo("APPROVED");
        assertThat(tempWorkspace.resolve("staged/prod-it-606.json")).exists();
    }

    @Test
    void approveAndManualApprove_ShouldParkInPendingManualReviewThenApprove_WhenApprovalModeIsManual() {
        // Arrange
        String payload = """
                {
                  "sku": "SKU-IT-707",
                  "name": "Enterprise Server Rack",
                  "price": 250.00
                }
                """;
        var manualRequest = new ProductApprovalRequest(
                "prod-it-707", payload, "integration-tester@example.com", AgentHarnessPlatform.ApprovalMode.MANUAL
        );

        // Act 1: Submit with ApprovalMode.MANUAL
        EntityExchangeResult<WorkflowOutcome> parkResponse = restTestClient.post()
                .uri("/api/v1/harness/products/approve")
                .contentType(MediaType.APPLICATION_JSON)
                .body(manualRequest)
                .exchange()
                .returnResult(WorkflowOutcome.class);

        // Assertions 1: Parked in PENDING_MANUAL_REVIEW
        assertThat(parkResponse.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(parkResponse.getResponseBody()).isNotNull();
        assertThat(parkResponse.getResponseBody().finalStatus()).isEqualTo("PENDING_MANUAL_REVIEW");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM products WHERE id = ?", String.class, "prod-it-707")).isEqualTo("PENDING_MANUAL_REVIEW");

        // Act 2: Human reviewer approves via /products/manual-approve
        var decision = new AgentHarnessPlatform.ManualApprovalDecision("prod-it-707", true, "admin@example.com", "Looks good");
        EntityExchangeResult<WorkflowOutcome> resolveResponse = restTestClient.post()
                .uri("/api/v1/harness/products/manual-approve")
                .contentType(MediaType.APPLICATION_JSON)
                .body(decision)
                .exchange()
                .returnResult(WorkflowOutcome.class);

        // Assertions 2: Finalized as APPROVED
        assertThat(resolveResponse.getStatus()).isEqualTo(HttpStatus.OK);
        assertThat(resolveResponse.getResponseBody()).isNotNull();
        assertThat(resolveResponse.getResponseBody().finalStatus()).isEqualTo("APPROVED");
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM products WHERE id = ?", String.class, "prod-it-707")).isEqualTo("APPROVED");
    }

    /**
     * Registers the Testcontainers {@link OllamaChatModel} as an Embabel {@link LlmService}
     * named {@value BaseUnitTest#MODEL} and converts {@link LlmOptions} into
     * {@link OllamaChatOptions} so {@link OllamaChatModel} does not fail casting generic options.
     */
    @TestConfiguration
    static class OllamaEmbabelBeans {

        @Bean
        @Primary
        LlmService<?> ollamaLlmService(OllamaChatModel chatModel) {
            OptionsConverter ollamaOptionsConverter = (options, toolCallbacks) -> {
                var builder = OllamaChatOptions.builder()
                        .model(BaseUnitTest.MODEL)
                        .format("json")
                        .temperature(options.getTemperature() != null ? options.getTemperature() : 0.0);

                if (!toolCallbacks.isEmpty()) {
                    builder.toolCallbacks();
                }
                if (options.getTemperature() != null) {
                    builder.temperature(options.getTemperature());
                }
                if (options.getTopP() != null) {
                    builder.topP(options.getTopP());
                }
                if (options.getTopK() != null) {
                    builder.topK(options.getTopK());
                }
                if (options.getMaxTokens() != null) {
                    builder.numPredict(options.getMaxTokens());
                }
                if (options.getFrequencyPenalty() != null) {
                    builder.frequencyPenalty(options.getFrequencyPenalty());
                }
                if (options.getPresencePenalty() != null) {
                    builder.presencePenalty(options.getPresencePenalty());
                }
                return builder.build();
            };

            return new SpringAiLlmService(BaseUnitTest.MODEL, "Ollama", chatModel, ollamaOptionsConverter);
        }
    }
}
