package mb.oauth2authorizationserver.service.ai.harness;

import com.embabel.agent.test.unit.FakeOperationContext;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.AuditedMutationService;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.PolicyEvaluation;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalAgent;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.SafeFileService;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.SafeShellService;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.VerificationReport;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import mb.oauth2authorizationserver.service.ai.harness.consumer.AgentHarnessRedisListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit test suite for {@link ProductApprovalAgent}, {@link AgentHarnessRedisListener},
 * and the underlying sandboxed platform services.
 */
class ProductApprovalAgentTest {

    @TempDir
    Path tempWorkspace;

    private SafeFileService fileService;
    private SafeShellService shellService;
    private JdbcTemplate jdbcTemplate;
    private StringRedisTemplate redisTemplate;
    private AuditedMutationService mutationService;
    private ProductApprovalAgent agent;

    @BeforeEach
    void setUp() throws IOException {
        fileService = new SafeFileService(tempWorkspace);
        shellService = new SafeShellService(tempWorkspace);
        jdbcTemplate = mock(JdbcTemplate.class);
        redisTemplate = mock(StringRedisTemplate.class);

        mutationService = new AuditedMutationService(jdbcTemplate, redisTemplate);
        agent = new ProductApprovalAgent(fileService, shellService, mutationService);

        fileService.writeFile("policies/product-policy.md", "All products must include a non-empty SKU.");
    }

    @Test
    void evaluateProduct_ShouldIncludePolicyRulesAndIsolateTools_WhenInvokedWithValidRequest() {
        // Arrange
        var context = new FakeOperationContext();
        var expectedEvaluation = new PolicyEvaluation(true, "LOW", "Valid SKU and pricing", "{\"sku\":\"SKU-99\",\"price\":49.99}");
        context.expectResponse(expectedEvaluation);

        var request = new ProductApprovalRequest("prod-101", "{\"sku\":\"SKU-99\",\"price\":49.99}", "engineer@example.com");

        // Act
        PolicyEvaluation actualEvaluation = agent.evaluateProduct(request, context.ai());

        // Assertions
        assertEquals(expectedEvaluation, actualEvaluation);
        var invocation = context.getLlmInvocations().getFirst();
        assertTrue(invocation.getPrompt().contains("non-empty SKU"));
        assertTrue(invocation.getPrompt().contains("prod-101"));
        assertTrue(invocation.getInteraction().getToolGroups().isEmpty());
    }

    @Test
    void verifyStagedPayload_ShouldWriteFileAndPassVerification_WhenPolicyIsApproved() throws Exception {
        // Arrange
        var request = new ProductApprovalRequest("prod-101", "{\"sku\":\"SKU-99\"}", "engineer@example.com");
        var approvedEvaluation = new PolicyEvaluation(true, "LOW", "Approved", "{\"sku\":\"SKU-99\",\"price\":49.99}");

        // Act
        VerificationReport report = agent.verifyStagedPayload(request, approvedEvaluation);

        // Assertions
        assertTrue(report.passed());
        assertEquals("validated:staged/prod-101.json", report.details());
        assertEquals("{\"sku\":\"SKU-99\",\"price\":49.99}", fileService.readFile("staged/prod-101.json"));
    }

    @Test
    void verifyStagedPayload_ShouldSkipStagingAndFailVerification_WhenPolicyIsRejected() throws Exception {
        // Arrange
        var request = new ProductApprovalRequest("prod-202", "{\"price\":10}", "user@example.com");
        var rejectedEvaluation = new PolicyEvaluation(false, "HIGH", "Missing required SKU", "{}");

        // Act
        VerificationReport report = agent.verifyStagedPayload(request, rejectedEvaluation);

        // Assertions
        assertFalse(report.passed());
        assertFalse(Files.exists(tempWorkspace.resolve("staged/prod-202.json")));
    }

    @Test
    void finalizeProductApproval_ShouldApproveInDbAndPublishRedisPubSubEvent_WhenEvaluationAndVerificationPass() {
        // Arrange
        var request = new ProductApprovalRequest("prod-101", "{}", "engineer@example.com");
        var evaluation = new PolicyEvaluation(true, "LOW", "Valid SKU", "{}");
        var verification = new VerificationReport(true, "OK");

        // Act
        WorkflowOutcome outcome = agent.finalizeProductApproval(request, evaluation, verification);

        // Assertions
        assertEquals("APPROVED", outcome.finalStatus());
        assertEquals("prod-101", outcome.entityId());
        verify(jdbcTemplate).update(contains("UPDATE products SET status = ?"), eq("APPROVED"), eq("prod-101"));
        verify(redisTemplate).convertAndSend(eq("product.approval.events"), contains("\"status\":\"APPROVED\""));
    }

    @Test
    void finalizeProductApproval_ShouldRejectInDbAndPublishRedisPubSubEvent_WhenVerificationFails() {
        // Arrange
        var request = new ProductApprovalRequest("prod-303", "{}", "engineer@example.com");
        var evaluation = new PolicyEvaluation(true, "LOW", "Valid SKU", "{}");
        var failedVerification = new VerificationReport(false, "Lint error");

        // Act
        WorkflowOutcome outcome = agent.finalizeProductApproval(request, evaluation, failedVerification);

        // Assertions
        assertEquals("REJECTED", outcome.finalStatus());
        verify(jdbcTemplate).update(contains("UPDATE products SET status = ?"), eq("REJECTED"), eq("prod-303"));
        verify(redisTemplate).convertAndSend(eq("product.approval.events"), contains("\"status\":\"REJECTED\""));
    }

    @Test
    void onProductSubmission_ShouldDispatchWorkflow_WhenValidRequestReceived() {
        // Arrange
        AgentHarnessDispatcherService dispatcher = mock(AgentHarnessDispatcherService.class);
        AgentHarnessRedisListener listener = new AgentHarnessRedisListener(dispatcher);
        var request = new ProductApprovalRequest("prod-101", "{\"sku\":\"SKU-99\"}", "engineer@example.com");

        when(dispatcher.dispatchProductApproval(request)).thenReturn(new WorkflowOutcome("prod-101", "APPROVED", "Valid SKU"));

        // Act
        assertDoesNotThrow(() -> listener.onProductSubmission(request));

        // Assertions
        verify(dispatcher).dispatchProductApproval(request);
    }

    @Test
    void onProductSubmission_ShouldSwallowException_WhenDispatcherThrowsException() {
        // Arrange
        AgentHarnessDispatcherService dispatcher = mock(AgentHarnessDispatcherService.class);
        AgentHarnessRedisListener listener = new AgentHarnessRedisListener(dispatcher);
        var request = new ProductApprovalRequest("prod-101", "{\"sku\":\"SKU-99\"}", "engineer@example.com");

        when(dispatcher.dispatchProductApproval(request)).thenThrow(new RuntimeException("LLM provider timeout"));

        // Act
        assertDoesNotThrow(() -> listener.onProductSubmission(request));

        // Assertions
        verify(dispatcher).dispatchProductApproval(request);
    }

    @Test
    void readFile_ShouldThrowSecurityException_WhenPathTraversesOutsideWorkspace() {
        // Arrange
        String maliciousPath = "../../etc/passwd";

        // Act
        // Assertions
        assertThrows(SecurityException.class, () -> fileService.readFile(maliciousPath));
    }

    @Test
    void run_ShouldThrowSecurityException_WhenCommandIsNotAllowlisted() {
        // Arrange
        List<String> disallowedCommand = List.of("rm", "-rf", "/");

        // Act
        // Assertions
        assertThrows(SecurityException.class, () -> shellService.run(disallowedCommand));
    }

    @Test
    void updateStatusAndPublish_ShouldThrowIllegalArgumentException_WhenTableIsNotAllowlisted() {
        // Arrange
        String unauthorizedTable = "admin_users";

        // Act
        // Assertions
        assertThrows(IllegalArgumentException.class, () -> mutationService.updateStatusAndPublish(unauthorizedTable, "1", "APPROVED", "topic", "{}"));
    }
}
