package mb.oauth2authorizationserver.api.controller.ai.harness;

import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessDispatcherService;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ApprovalMode;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ManualApprovalDecision;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Standalone MockMvc unit tests for {@link AgentHarnessRestController} covering synchronous
 * auto/manual product approvals, asynchronous queueing, and human reviewer resolution.
 */
class AgentHarnessRestControllerTest {

    private AgentHarnessDispatcherService dispatcherService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        dispatcherService = mock(AgentHarnessDispatcherService.class);
        var controller = new AgentHarnessRestController(dispatcherService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void approveProduct_ShouldReturnApprovedOutcome_WhenValidAutoRequestSubmitted() throws Exception {
        // Arrange
        String requestBody = """
                {
                  "productId": "prod-101",
                  "payloadJson": "{\\"sku\\":\\"SKU-101\\",\\"price\\":49.99}",
                  "submittedBy": "engineer@example.com",
                  "approvalMode": "AUTO"
                }
                """;
        var expectedRequest = new ProductApprovalRequest(
                "prod-101",
                "{\"sku\":\"SKU-101\",\"price\":49.99}",
                "engineer@example.com",
                ApprovalMode.AUTO
        );
        when(dispatcherService.dispatchProductApproval(expectedRequest)).thenReturn(new WorkflowOutcome("prod-101", "APPROVED", "Valid SKU and pricing"));

        // Act
        // Assertions
        mockMvc.perform(post("/api/v1/harness/products/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entityId").value("prod-101"))
                .andExpect(jsonPath("$.finalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.auditSummary").value("Valid SKU and pricing"));

        verify(dispatcherService).dispatchProductApproval(expectedRequest);
    }

    @Test
    void approveProduct_ShouldReturnRejectedOutcome_WhenSubmissionViolatesPolicy() throws Exception {
        // Arrange
        String requestBody = """
                {
                  "productId": "prod-202",
                  "payloadJson": "{\\"name\\":\\"Counterfeit Watch\\",\\"price\\":-10}",
                  "submittedBy": "user@example.com"
                }
                """;
        var expectedRequest = new ProductApprovalRequest(
                "prod-202",
                "{\"name\":\"Counterfeit Watch\",\"price\":-10}",
                "user@example.com",
                null
        );
        when(dispatcherService.dispatchProductApproval(expectedRequest)).thenReturn(new WorkflowOutcome("prod-202", "REJECTED", "Prohibited keyword detected"));

        // Act
        // Assertions
        mockMvc.perform(post("/api/v1/harness/products/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entityId").value("prod-202"))
                .andExpect(jsonPath("$.finalStatus").value("REJECTED"))
                .andExpect(jsonPath("$.auditSummary").value("Prohibited keyword detected"));

        verify(dispatcherService).dispatchProductApproval(expectedRequest);
    }

    @Test
    void approveProduct_ShouldReturnPendingManualReviewOutcome_WhenApprovalModeIsManual() throws Exception {
        // Arrange
        String requestBody = """
                {
                  "productId": "prod-303",
                  "payloadJson": "{\\"sku\\":\\"SKU-303\\",\\"price\\":2500.00}",
                  "submittedBy": "vendor@example.com",
                  "approvalMode": "MANUAL"
                }
                """;
        var expectedRequest = new ProductApprovalRequest(
                "prod-303",
                "{\"sku\":\"SKU-303\",\"price\":2500.00}",
                "vendor@example.com",
                ApprovalMode.MANUAL
        );
        when(dispatcherService.dispatchProductApproval(expectedRequest)).thenReturn(new WorkflowOutcome("prod-303", "PENDING_MANUAL_REVIEW", "Manual review required (mode=MANUAL)"));

        // Act
        // Assertions
        mockMvc.perform(post("/api/v1/harness/products/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entityId").value("prod-303"))
                .andExpect(jsonPath("$.finalStatus").value("PENDING_MANUAL_REVIEW"))
                .andExpect(jsonPath("$.auditSummary").value("Manual review required (mode=MANUAL)"));

        verify(dispatcherService).dispatchProductApproval(expectedRequest);
    }

    @Test
    void approveProduct_ShouldReturnBadRequest_WhenRequestBodyIsMalformedJson() throws Exception {
        // Arrange
        String malformedJson = "{invalid-json";

        // Act
        // Assertions
        mockMvc.perform(post("/api/v1/harness/products/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(malformedJson))
                .andExpect(status().isBadRequest());

        verify(dispatcherService, never()).dispatchProductApproval(any());
    }

    @Test
    void approveProductAsync_ShouldReturnAcceptedWithQueuedOutcome_WhenValidRequestSubmitted() throws Exception {
        // Arrange
        String requestBody = """
                {
                  "productId": "prod-404",
                  "payloadJson": "{\\"sku\\":\\"SKU-404\\",\\"price\\":19.99}",
                  "submittedBy": "batch-importer@example.com",
                  "approvalMode": "AUTO"
                }
                """;
        var expectedRequest = new ProductApprovalRequest(
                "prod-404",
                "{\"sku\":\"SKU-404\",\"price\":19.99}",
                "batch-importer@example.com",
                ApprovalMode.AUTO
        );
        when(dispatcherService.enqueueProductApproval(expectedRequest)).thenReturn(new WorkflowOutcome("prod-404", "QUEUED", "Submitted to product.submission.requests"));

        // Act
        // Assertions
        mockMvc.perform(post("/api/v1/harness/products/approve/async")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.entityId").value("prod-404"))
                .andExpect(jsonPath("$.finalStatus").value("QUEUED"))
                .andExpect(jsonPath("$.auditSummary").value("Submitted to product.submission.requests"));

        verify(dispatcherService).enqueueProductApproval(expectedRequest);
    }

    @Test
    void resolveManualApproval_ShouldReturnApprovedOutcome_WhenHumanReviewerApproves() throws Exception {
        // Arrange
        String requestBody = """
                {
                  "productId": "prod-303",
                  "approved": true,
                  "reviewedBy": "admin@example.com",
                  "comment": "Supplier invoice verified"
                }
                """;
        var expectedDecision = new ManualApprovalDecision(
                "prod-303",
                true,
                "admin@example.com",
                "Supplier invoice verified"
        );
        when(dispatcherService.dispatchManualApproval(expectedDecision)).thenReturn(new WorkflowOutcome("prod-303", "APPROVED", "Reviewed by admin@example.com: Supplier invoice verified"));

        // Act
        // Assertions
        mockMvc.perform(post("/api/v1/harness/products/manual-approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entityId").value("prod-303"))
                .andExpect(jsonPath("$.finalStatus").value("APPROVED"))
                .andExpect(jsonPath("$.auditSummary").value("Reviewed by admin@example.com: Supplier invoice verified"));

        verify(dispatcherService).dispatchManualApproval(expectedDecision);
    }

    @Test
    void resolveManualApproval_ShouldReturnRejectedOutcome_WhenHumanReviewerRejects() throws Exception {
        // Arrange
        String requestBody = """
                {
                  "productId": "prod-303",
                  "approved": false,
                  "reviewedBy": "admin@example.com",
                  "comment": "Duplicate listing"
                }
                """;
        var expectedDecision = new ManualApprovalDecision(
                "prod-303",
                false,
                "admin@example.com",
                "Duplicate listing"
        );
        when(dispatcherService.dispatchManualApproval(expectedDecision)).thenReturn(new WorkflowOutcome("prod-303", "REJECTED", "Reviewed by admin@example.com: Duplicate listing"));

        // Act
        // Assertions
        mockMvc.perform(post("/api/v1/harness/products/manual-approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entityId").value("prod-303"))
                .andExpect(jsonPath("$.finalStatus").value("REJECTED"))
                .andExpect(jsonPath("$.auditSummary").value("Reviewed by admin@example.com: Duplicate listing"));

        verify(dispatcherService).dispatchManualApproval(expectedDecision);
    }
}
