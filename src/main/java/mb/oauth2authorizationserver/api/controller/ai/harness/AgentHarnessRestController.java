package mb.oauth2authorizationserver.api.controller.ai.harness;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessDispatcherService;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Synchronous REST API entry point allowing internal admin tools or engineers
 * to trigger {@link mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform} workflows on demand.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/harness")
public class AgentHarnessRestController {

    private final AgentHarnessDispatcherService agentHarnessDispatcherService;

    /**
     * Triggers the Product Approval & Editing agent workflow and returns the audited outcome.
     *
     * @param request Incoming product approval payload
     * @return HTTP 200 with {@link WorkflowOutcome}
     */
    @PostMapping("/products/approve")
    public ResponseEntity<WorkflowOutcome> approveProduct(@RequestBody ProductApprovalRequest request) {
        WorkflowOutcome outcome = agentHarnessDispatcherService.dispatchProductApproval(request);
        return ResponseEntity.ok(outcome);
    }
}
