package mb.oauth2authorizationserver.api.controller.ai.harness;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessDispatcherService;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ManualApprovalDecision;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST API entry point allowing internal admin tools or engineers
 * to trigger {@link mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform} workflows.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/harness")
public class AgentHarnessRestController {

    private final AgentHarnessDispatcherService agentHarnessDispatcherService;

    @PostMapping("/products/approve")
    public ResponseEntity<WorkflowOutcome> approveProduct(@RequestBody ProductApprovalRequest request) {
        return ResponseEntity.ok(agentHarnessDispatcherService.dispatchProductApproval(request));
    }

    @PostMapping("/products/approve/async")
    public ResponseEntity<WorkflowOutcome> approveProductAsync(@RequestBody ProductApprovalRequest request) {
        return ResponseEntity.accepted().body(agentHarnessDispatcherService.enqueueProductApproval(request));
    }

    @PostMapping("/products/manual-approve")
    public ResponseEntity<WorkflowOutcome> resolveManualApproval(@RequestBody ManualApprovalDecision decision) {
        return ResponseEntity.ok(agentHarnessDispatcherService.dispatchManualApproval(decision));
    }
}
