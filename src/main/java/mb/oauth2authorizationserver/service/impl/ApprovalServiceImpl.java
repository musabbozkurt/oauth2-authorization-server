package mb.oauth2authorizationserver.service.impl;

import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.data.entity.ApprovalRequestEntity;
import mb.oauth2authorizationserver.data.repository.ApprovalRequestRepository;
import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.model.approval.ApprovedProposal;
import mb.oauth2authorizationserver.model.approval.DeniedProposal;
import mb.oauth2authorizationserver.model.enums.ApprovalDecision;
import mb.oauth2authorizationserver.model.enums.ApprovalEngine;
import mb.oauth2authorizationserver.model.enums.ApprovalStatus;
import mb.oauth2authorizationserver.service.ApprovalService;
import mb.oauth2authorizationserver.service.approval.ApprovalFlow;
import mb.oauth2authorizationserver.service.approval.ApprovalFlowEngine;
import mb.oauth2authorizationserver.service.approval.ApprovalFlowRegistry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Approval rules. The engines only pause and resume the flow; the database decides who wins.
 *
 * <p>A decision is one compare-and-set from {@code PENDING}, so a request can be decided only once. The flow and the
 * engine are resolved before the decision is written, so a bad request never leaves a half-decided row behind.</p>
 */
@Slf4j
@Service
public class ApprovalServiceImpl implements ApprovalService {

    private static final int MAX_COMMENT_LENGTH = 1000;
    private static final String EXECUTION_FAILED = "Flow execution failed, see the server log";
    private static final String RESUME_FAILED = "Flow could not be resumed, see the server log";

    private final ApprovalRequestRepository repository;
    private final ApprovalFlowRegistry registry;
    private final Map<ApprovalEngine, ApprovalFlowEngine> engines = new EnumMap<>(ApprovalEngine.class);
    private final Duration pendingTtl;
    private final JsonMapper json = JsonMapper.builder().build();

    public ApprovalServiceImpl(ApprovalRequestRepository repository,
                               ApprovalFlowRegistry registry,
                               List<ApprovalFlowEngine> engineBeans,
                               @Value("${approval.pending-ttl:PT24H}") Duration pendingTtl) {
        this.repository = repository;
        this.registry = registry;
        this.pendingTtl = pendingTtl;
        engineBeans.forEach(engine -> engines.put(engine.type(), engine));
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static String truncate(String value) {
        return value == null || value.length() <= MAX_COMMENT_LENGTH ? value : value.substring(0, MAX_COMMENT_LENGTH);
    }

    @Override
    public ApprovalRequestEntity start(String flowType, ApprovalEngine engineType, JsonNode input, String requestedBy) {
        ApprovalFlow<Object, Object, Object> flow = registry.require(flowType);
        ApprovalFlowEngine engine = engines.get(engineType);
        Object typedInput = json.convertValue(input, flow.inputType());

        ApprovalFlowEngine.Pause pause = engine.start(flow, typedInput);
        String proposalJson = json.writeValueAsString(pause.proposal());

        Instant now = Instant.now();
        ApprovalRequestEntity request = new ApprovalRequestEntity();
        request.setId(UUID.randomUUID().toString());
        request.setFlowType(flowType);
        request.setEngine(engineType);
        request.setEngineRunId(pause.runId());
        request.setProposalJson(proposalJson);
        request.setProposalHash(hash(proposalJson));
        request.setRequestedBy(requestedBy);
        request.setStatus(ApprovalStatus.PENDING);
        request.setCreatedAt(now);
        request.setExpiresAt(now.plus(pendingTtl));
        try {
            return repository.save(request);
        } catch (RuntimeException e) {
            // Do not leave a paused run behind when the request could not be stored.
            engine.resume(flow, pause.runId(), false);
            throw e;
        }
    }

    @Override
    public ApprovalRequestEntity get(UUID id) {
        expireOverdue();
        return find(id);
    }

    @Override
    public List<ApprovalRequestEntity> list(ApprovalStatus status) {
        expireOverdue();
        return repository.findByStatusOrderByCreatedAtDesc(status);
    }

    @Override
    public ApprovalRequestEntity decide(UUID id, String approver, ApprovalDecision decision, String comment) {
        expireOverdue();
        ApprovalRequestEntity request = find(id);
        ApprovalFlow<Object, Object, Object> flow = registry.require(request.getFlowType());

        if (request.getStatus() == ApprovalStatus.EXPIRED) {
            throw new BaseException(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_EXPIRED, "Approval request has expired");
        }
        if (request.getStatus() != ApprovalStatus.PENDING) {
            throw new BaseException(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_STATE_CONFLICT, "Approval request is already " + request.getStatus());
        }
        if (request.getRequestedBy().equals(approver)) {
            throw new BaseException(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_SELF_DECISION, "The requester cannot decide their own request");
        }

        boolean approved = decision == ApprovalDecision.APPROVE;
        ApprovalStatus target = approved ? ApprovalStatus.APPROVED : ApprovalStatus.DENIED;
        int won = repository.decide(request.getId(), target, decision, approver, truncate(comment), Instant.now());
        if (won != 1) {
            throw new BaseException(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_STATE_CONFLICT, "Approval request was decided or expired meanwhile");
        }

        try {
            engines.get(request.getEngine()).resume(flow, request.getEngineRunId(), approved);
        } catch (RuntimeException e) {
            log.error("Resuming approval {} failed", id, e);
            repository.finish(request.getId(), ApprovalStatus.FAILED, null, RESUME_FAILED);
            return find(id);
        }

        if (approved) {
            execute(flow, find(id));
        } else {
            denied(flow, find(id), comment);
        }
        return find(id);
    }

    private void execute(ApprovalFlow<Object, Object, Object> flow, ApprovalRequestEntity approved) {
        try {
            verifyHash(approved);
            Object proposal = json.readValue(approved.getProposalJson(), flow.proposalType());
            Object result = flow.execute(new ApprovedProposal<>(UUID.fromString(approved.getId()), flow.type(), proposal, approved.getDecidedBy()));
            repository.finish(approved.getId(), ApprovalStatus.EXECUTED, json.writeValueAsString(result), null);
        } catch (BaseException e) {
            repository.finish(approved.getId(), ApprovalStatus.FAILED, null, e.getMessage());
        } catch (RuntimeException e) {
            log.error("Executing approval {} failed", approved.getId(), e);
            repository.finish(approved.getId(), ApprovalStatus.FAILED, null, EXECUTION_FAILED);
        }
    }

    private void denied(ApprovalFlow<Object, Object, Object> flow, ApprovalRequestEntity denied, String comment) {
        try {
            Object proposal = json.readValue(denied.getProposalJson(), flow.proposalType());
            flow.onDenied(new DeniedProposal<>(UUID.fromString(denied.getId()), flow.type(), proposal, denied.getDecidedBy(), comment));
        } catch (RuntimeException e) {
            log.error("onDenied hook of approval {} failed", denied.getId(), e);
        }
    }

    /**
     * Expiry is applied lazily on every read and decision, so no scheduler is needed.
     */
    private void expireOverdue() {
        for (ApprovalRequestEntity due : repository.findByStatusAndExpiresAtBefore(ApprovalStatus.PENDING, Instant.now())) {
            if (repository.changeStatus(due.getId(), ApprovalStatus.PENDING, ApprovalStatus.EXPIRED) == 1) {
                cancelRun(due);
            }
        }
    }

    private void cancelRun(ApprovalRequestEntity request) {
        try {
            engines.get(request.getEngine()).resume(registry.require(request.getFlowType()), request.getEngineRunId(), false);
        } catch (RuntimeException e) {
            log.warn("Could not cancel the paused run of expired approval {}", request.getId(), e);
        }
    }

    private ApprovalRequestEntity find(UUID id) {
        return repository.findById(id.toString())
                .orElseThrow(() -> new BaseException(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_NOT_FOUND, "Approval request not found: " + id));
    }

    private void verifyHash(ApprovalRequestEntity request) {
        if (!hash(request.getProposalJson()).equals(request.getProposalHash())) {
            throw new BaseException(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_INTEGRITY_FAILED, "Stored proposal does not match its hash");
        }
    }
}
