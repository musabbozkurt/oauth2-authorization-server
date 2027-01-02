package mb.oauth2authorizationserver.service.ai.harness;

import com.embabel.agent.api.invocation.AgentInvocation;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.ProcessOptions;
import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ManualApprovalDecision;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import static mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.PRODUCT_SUBMISSION_REQUESTS;

/**
 * Central dispatcher that routes incoming domain requests to the appropriate
 * Embabel {@code @Agent} registered in {@link AgentHarnessPlatform} either synchronously
 * in {@code Focused} execution mode or asynchronously via Redis Pub/Sub.
 */
@Service
@RequiredArgsConstructor
public class AgentHarnessDispatcherService {

    private final AgentPlatform agentPlatform;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;

    /**
     * Executes the {@link AgentHarnessPlatform.ProductApprovalAgent} workflow synchronously.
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

    /**
     * Publishes a {@link ProductApprovalRequest} to {@link AgentHarnessPlatform#PRODUCT_SUBMISSION_REQUESTS}
     * for asynchronous background execution by {@link mb.oauth2authorizationserver.service.ai.harness.consumer.AgentHarnessRedisListener}.
     *
     * @param request Strongly typed product approval payload
     * @return Immediate {@code QUEUED} {@link WorkflowOutcome} acknowledgement
     */
    public WorkflowOutcome enqueueProductApproval(ProductApprovalRequest request) {
        String payloadJson = objectMapper.writeValueAsString(request);
        redisTemplate.convertAndSend(PRODUCT_SUBMISSION_REQUESTS, payloadJson);
        return new WorkflowOutcome(request.productId(), "QUEUED", "Submitted to " + PRODUCT_SUBMISSION_REQUESTS);
    }

    /**
     * Dispatches a human reviewer's {@link ManualApprovalDecision} to finalize a parked workflow.
     *
     * @param decision Human reviewer decision
     * @return Terminal {@link WorkflowOutcome}
     */
    public WorkflowOutcome dispatchManualApproval(ManualApprovalDecision decision) {
        return AgentInvocation.builder(agentPlatform)
                .options(ProcessOptions.DEFAULT)
                .build(WorkflowOutcome.class)
                .invoke(decision);
    }
}
