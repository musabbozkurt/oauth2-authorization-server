package mb.oauth2authorizationserver.service;

import mb.oauth2authorizationserver.data.entity.ApprovalRequestEntity;
import mb.oauth2authorizationserver.model.enums.ApprovalDecision;
import mb.oauth2authorizationserver.model.enums.ApprovalEngine;
import mb.oauth2authorizationserver.model.enums.ApprovalStatus;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

/**
 * The approval mechanism: an agent flow proposes, a human approves or denies, and only an approval runs the flow's
 * execute step.
 */
public interface ApprovalService {

    /**
     * Runs the flow up to its approval gate and stores the proposal as a pending approval request.
     */
    ApprovalRequestEntity start(String flowType, ApprovalEngine engine, JsonNode input, String requestedBy);

    ApprovalRequestEntity get(UUID id);

    List<ApprovalRequestEntity> list(ApprovalStatus status);

    /**
     * Records the decision, resumes the flow, and runs execute (approve) or onDenied (deny).
     * Fails when the request is not pending, has expired, or when the approver is the requester (four-eyes).
     */
    ApprovalRequestEntity decide(UUID id, String approver, ApprovalDecision decision, String comment);
}
