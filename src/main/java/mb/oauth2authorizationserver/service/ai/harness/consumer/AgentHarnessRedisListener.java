package mb.oauth2authorizationserver.service.ai.harness.consumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessDispatcherService;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import org.springframework.data.redis.annotation.RedisListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

/**
 * Annotation-driven Redis Pub/Sub listener using Spring Data Redis 4.1+ {@link RedisListener}
 * to consume product submission events and execute {@link AgentHarnessDispatcherService} workflows.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentHarnessRedisListener {

    private final AgentHarnessDispatcherService agentHarnessDispatcherService;

    /**
     * Consumes JSON messages published to the {@code product.submission.requests} Redis Pub/Sub
     * channel and dispatches the Product Approval Agent workflow safely.
     *
     * @param request Deserialized {@link ProductApprovalRequest} payload
     */
    @RedisListener(topic = "${harness.redis.pubsub.product-submissions:product.submission.requests}", consumes = "application/json")
    public void onProductSubmission(@Payload ProductApprovalRequest request) {
        try {
            log.info("Dispatching ProductApprovalAgent from @RedisListener for productId={}", request.productId());
            WorkflowOutcome outcome = agentHarnessDispatcherService.dispatchProductApproval(request);
            log.info("Completed ProductApprovalAgent for productId={} with status={}", outcome.entityId(), outcome.finalStatus());
        } catch (Exception e) {
            log.error("Failed to execute ProductApprovalAgent for productId={}", request.productId(), e);
        }
    }
}
