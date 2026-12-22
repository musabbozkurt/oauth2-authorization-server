package mb.oauth2authorizationserver.api.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.data.entity.ApprovalRequestEntity;
import mb.oauth2authorizationserver.model.enums.ApprovalDecision;
import mb.oauth2authorizationserver.model.enums.ApprovalEngine;
import mb.oauth2authorizationserver.model.enums.ApprovalStatus;
import mb.oauth2authorizationserver.service.ApprovalService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Approval API: start a flow, read approval requests, approve or deny. The requester and the approver are the JWT
 * subjects, so nobody can approve their own request.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1")
public class ApprovalController {

    private final ApprovalService approvalService;

    @PostMapping("/flows/{flowType}")
    public ResponseEntity<ApprovalResponse> start(@PathVariable String flowType,
                                                  @RequestParam(defaultValue = "GRAPH") ApprovalEngine engine,
                                                  @RequestBody(required = false) JsonNode input,
                                                  @AuthenticationPrincipal Jwt jwt) {
        ApprovalRequestEntity request = approvalService.start(flowType, engine, input, jwt.getSubject());
        return ResponseEntity.accepted()
                .location(URI.create("/api/v1/approvals/" + request.getId()))
                .body(ApprovalResponse.from(request));
    }

    @GetMapping("/approvals")
    public List<ApprovalResponse> list(@RequestParam(defaultValue = "PENDING") ApprovalStatus status) {
        return approvalService.list(status).stream().map(ApprovalResponse::from).toList();
    }

    @GetMapping("/approvals/{id}")
    public ApprovalResponse get(@PathVariable UUID id) {
        return ApprovalResponse.from(approvalService.get(id));
    }

    @PostMapping("/approvals/{id}/decision")
    public ApprovalResponse decide(@PathVariable UUID id,
                                   @Valid @RequestBody DecisionRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        return ApprovalResponse.from(approvalService.decide(id, jwt.getSubject(), request.decision(), request.comment()));
    }

    public record DecisionRequest(@NotNull ApprovalDecision decision, @Size(max = 1000) String comment) {
    }

    /**
     * View of an approval request. {@code proposal} is the exact JSON that was hashed and that gets executed.
     */
    public record ApprovalResponse(UUID approvalId, String flowType, ApprovalEngine engine, ApprovalStatus status,
                                   String requestedBy, String decidedBy, ApprovalDecision decision,
                                   String decisionComment, JsonNode proposal, JsonNode result, String failureMessage,
                                   Instant createdAt, Instant expiresAt, Instant decidedAt) {

        private static final JsonMapper JSON = JsonMapper.builder().build();

        static ApprovalResponse from(ApprovalRequestEntity r) {
            return new ApprovalResponse(
                    UUID.fromString(r.getId()),
                    r.getFlowType(),
                    r.getEngine(),
                    r.getStatus(),
                    r.getRequestedBy(),
                    r.getDecidedBy(),
                    r.getDecision(),
                    r.getDecisionComment(),
                    tree(r.getProposalJson()),
                    tree(r.getResultJson()),
                    r.getFailureMessage(),
                    r.getCreatedAt(),
                    r.getExpiresAt(),
                    r.getDecidedAt()
            );
        }

        private static JsonNode tree(String value) {
            return value == null ? null : JSON.readTree(value);
        }
    }
}
