package mb.oauth2authorizationserver.service.ai.harness.consumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessDispatcherService;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalEvent;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.ProductApprovalRequest;
import mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.WorkflowOutcome;
import org.springframework.data.redis.annotation.RedisListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

import static mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.PRODUCT_APPROVAL_EVENTS;
import static mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.PRODUCT_MANUAL_REVIEW_EVENTS;
import static mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform.PRODUCT_SUBMISSION_REQUESTS;

/**
 * Annotation-driven Redis Pub/Sub listener using Spring Data Redis 4.1+ {@link RedisListener}
 * to handle inbound product submission requests as well as outbound approval and manual-review events.
 *
 * <p><b>Architectural Note:</b> While {@link #onProductApprovalEvent} and
 * {@link #onProductManualReviewRequested} are co-located in this service for self-contained
 * audit logging and local visibility, {@value mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform#PRODUCT_APPROVAL_EVENTS}
 * and {@value mb.oauth2authorizationserver.service.ai.harness.AgentHarnessPlatform#PRODUCT_MANUAL_REVIEW_EVENTS}
 * are outbound integration events intended to be consumed by separate downstream services
 * (such as a Notification Service, Catalog Search Indexer, or Admin Review Portal) in production.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AgentHarnessRedisListener {

    private final AgentHarnessDispatcherService agentHarnessDispatcherService;

    /**
     * Consumes inbound JSON submission requests published to {@code product.submission.requests}
     * and dispatches the Product Approval Agent workflow safely.
     *
     * @param request Deserialized {@link ProductApprovalRequest} payload
     */
    @RedisListener(topic = "${harness.redis.pubsub.product-submissions:" + PRODUCT_SUBMISSION_REQUESTS + "}", consumes = "application/json")
    public void onProductApproval(@Payload ProductApprovalRequest request) {
        try {
            log.info("Dispatching ProductApprovalAgent from @RedisListener for productId={}, mode={}", request.productId(), request.effectiveApprovalMode());
            WorkflowOutcome outcome = agentHarnessDispatcherService.dispatchProductApproval(request);
            log.info("Completed ProductApprovalAgent for productId={} with status={}", outcome.entityId(), outcome.finalStatus());
        } catch (Exception e) {
            log.error("Failed to execute ProductApprovalAgent for productId={}", request.productId(), e);
        }
    }

    /**
     * Consumes terminal approval/rejection domain events published to {@code product.approval.events}.
     *
     * <p>In a multi-service deployment, this listener should live in dedicated downstream services
     * (e.g., catalog search indexing or submitter notification services) rather than the
     * orchestrating harness service itself.
     *
     * @param event Deserialized {@link ProductApprovalEvent} outcome payload
     */
    @RedisListener(topic = "${harness.redis.pubsub.product-approval-events:" + PRODUCT_APPROVAL_EVENTS + "}", consumes = "application/json")
    public void onProductApprovalEvent(@Payload ProductApprovalEvent event) {
        try {
            log.info("Consumed outbound ProductApprovalEvent (target: downstream notification/indexing services): entityId={}, entityType={}, status={}, reason={}", event.entityId(), event.entityType(), event.status(), event.reason());
        } catch (Exception e) {
            log.error("Failed to process ProductApprovalEvent for entityId={}", event.entityId(), e);
        }
    }

    /**
     * Consumes manual-review escalation events published to {@code product.manual-review.requested}
     * when a submission requires human sign-off.
     *
     * <p>In a multi-service deployment, this listener should live in an external Admin Portal
     * or Reviewer Queue service that alerts human operators to invoke
     * {@code POST /api/v1/harness/products/manual-approve}.
     *
     * @param event Deserialized {@link ProductApprovalEvent} escalation payload
     */
    @RedisListener(topic = "${harness.redis.pubsub.product-manual-review-events:" + PRODUCT_MANUAL_REVIEW_EVENTS + "}", consumes = "application/json")
    public void onProductManualReviewRequested(@Payload ProductApprovalEvent event) {
        try {
            log.info("Consumed outbound manual-review escalation (target: external admin/reviewer service): entityId={}, status={}, reason={}", event.entityId(), event.status(), event.reason());
        } catch (Exception e) {
            log.error("Failed to process manual-review escalation for entityId={}", event.entityId(), e);
        }
    }
}
