package mb.oauth2authorizationserver.service.ai.harness;

import com.embabel.agent.api.invocation.AgentInvocation;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ProcessOptions;
import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import org.springframework.stereotype.Service;

/**
 * Central dispatcher that routes incoming domain requests to the appropriate
 * Embabel {@code @Agent} registered in {@link AgentHarnessPlatform} using {@code Focused} execution mode.
 *
 * <p>Using {@code AgentInvocation} with distinct domain request records ensures deterministic
 * agent routing across multiple engineering teams without GOAP goal collisions.
 */
@Service
@RequiredArgsConstructor
public class AgentHarnessDispatcherService {

    private final AgentPlatform agentPlatform;

    /**
     * Executes the {@link AgentHarnessPlatform.ProductApprovalAgent} workflow for the given request.
     *
     * @param request Strongly typed product approval payload
     * @return Terminal {@link WorkflowOutcome} produced by the agent's {@code @AchievesGoal} action
     */
    public WorkflowOutcome dispatchProductApproval(ProductApprovalRequest request) {
        return AgentInvocation.builder(agentPlatform)
                .options(ProcessOptions.DEFAULT)
                .build(WorkflowOutcome.class)
                .invoke(request);
    }
}
