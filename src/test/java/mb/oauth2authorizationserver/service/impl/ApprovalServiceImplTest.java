package mb.oauth2authorizationserver.service.impl;

import mb.oauth2authorizationserver.data.entity.ApprovalRequestEntity;
import mb.oauth2authorizationserver.data.repository.ApprovalRequestRepository;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.model.approval.ApprovedProposal;
import mb.oauth2authorizationserver.model.enums.ApprovalDecision;
import mb.oauth2authorizationserver.model.enums.ApprovalEngine;
import mb.oauth2authorizationserver.model.enums.ApprovalStatus;
import mb.oauth2authorizationserver.service.approval.ApprovalFlow;
import mb.oauth2authorizationserver.service.approval.ApprovalFlowEngine;
import mb.oauth2authorizationserver.service.approval.ApprovalFlowRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ApprovalServiceImplTest {

    private static final String FLOW_TYPE = "reimbursement";
    private static final String RUN_ID = "run-1";
    private static final String PROPOSAL_JSON = "{\"amount\":100}";

    private ApprovalRequestRepository repository;
    private ApprovalFlow<Object, Object, Object> flow;
    private ApprovalFlowEngine engine;
    private ApprovalServiceImpl service;
    private UUID id;

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        repository = mock(ApprovalRequestRepository.class);
        flow = mock(ApprovalFlow.class);
        engine = mock(ApprovalFlowEngine.class);
        ApprovalFlowRegistry registry = mock(ApprovalFlowRegistry.class);
        when(registry.require(FLOW_TYPE)).thenReturn(flow);
        when(flow.type()).thenReturn(FLOW_TYPE);
        doReturn(Map.class).when(flow).proposalType();
        when(engine.type()).thenReturn(ApprovalEngine.GRAPH);
        service = new ApprovalServiceImpl(repository, registry, List.of(engine), Duration.ofHours(1));
        id = UUID.randomUUID();
    }

    @Test
    void decide_ShouldRejectRequester_WhenRequesterDecidesOwnRequest() {
        // Arrange
        given(ApprovalStatus.PENDING, Instant.now().plusSeconds(600));

        // Act
        BaseException exception = assertThrows(BaseException.class, () -> service.decide(id, "alice", ApprovalDecision.APPROVE, null));

        // Assertions
        assertEquals(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_SELF_DECISION, exception.getErrorCode());
        verify(repository, never()).decide(anyString(), any(), any(), any(), any(), any());
    }

    @Test
    void decide_ShouldReturnExpired_WhenRequestExpired() {
        // Arrange
        given(ApprovalStatus.EXPIRED, Instant.now().minusSeconds(1));

        // Act
        BaseException exception = assertThrows(BaseException.class, () -> service.decide(id, "bob", ApprovalDecision.APPROVE, null));

        // Assertions
        assertEquals(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_EXPIRED, exception.getErrorCode());
        verify(repository, never()).decide(anyString(), any(), any(), any(), any(), any());
    }

    @Test
    void decide_ShouldReturnConflict_WhenRequestIsAlreadyDecided() {
        // Arrange
        given(ApprovalStatus.APPROVED, Instant.now().plusSeconds(600));

        // Act
        BaseException exception = assertThrows(BaseException.class, () -> service.decide(id, "bob", ApprovalDecision.DENY, null));

        // Assertions
        assertEquals(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_STATE_CONFLICT, exception.getErrorCode());
        verify(engine, never()).resume(any(), anyString(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void decide_ShouldReturnConflict_WhenAnotherDecisionWonTheRace() {
        // Arrange
        given(ApprovalStatus.PENDING, Instant.now().plusSeconds(600));
        when(repository.decide(eq(id.toString()), eq(ApprovalStatus.APPROVED), eq(ApprovalDecision.APPROVE), eq("bob"), any(), any())).thenReturn(0);

        // Act
        BaseException exception = assertThrows(BaseException.class, () -> service.decide(id, "bob", ApprovalDecision.APPROVE, null));

        // Assertions
        assertEquals(OAuth2AuthorizationServerServiceErrorCode.APPROVAL_STATE_CONFLICT, exception.getErrorCode());
        verify(flow, never()).execute(any());
    }

    @Test
    void decide_ShouldExecuteFlowOnce_WhenApproved() {
        // Arrange
        given(ApprovalStatus.PENDING, Instant.now().plusSeconds(600));
        when(repository.decide(eq(id.toString()), eq(ApprovalStatus.APPROVED), eq(ApprovalDecision.APPROVE), eq("bob"), any(), any())).thenReturn(1);
        when(flow.execute(any())).thenReturn("paid:100");

        // Act
        service.decide(id, "bob", ApprovalDecision.APPROVE, null);

        // Assertions
        verify(engine).resume(flow, RUN_ID, true);
        verify(flow).execute(any(ApprovedProposal.class));
        verify(repository).finish(id.toString(), ApprovalStatus.EXECUTED, "\"paid:100\"", null);
    }

    @Test
    void decide_ShouldMarkFailed_WhenStoredProposalWasTampered() {
        // Arrange
        ApprovalRequestEntity request = given(ApprovalStatus.PENDING, Instant.now().plusSeconds(600));
        request.setProposalHash(sha256("{\"amount\":1}"));
        when(repository.decide(eq(id.toString()), eq(ApprovalStatus.APPROVED), eq(ApprovalDecision.APPROVE), eq("bob"), any(), any())).thenReturn(1);

        // Act
        service.decide(id, "bob", ApprovalDecision.APPROVE, null);

        // Assertions
        verify(flow, never()).execute(any());
        verify(repository).finish(eq(id.toString()), eq(ApprovalStatus.FAILED), eq(null), anyString());
    }

    @Test
    void decide_ShouldRunDenyHookOnly_WhenDenied() {
        // Arrange
        given(ApprovalStatus.PENDING, Instant.now().plusSeconds(600));
        when(repository.decide(eq(id.toString()), eq(ApprovalStatus.DENIED), eq(ApprovalDecision.DENY), eq("bob"), eq("no"), any())).thenReturn(1);

        // Act
        service.decide(id, "bob", ApprovalDecision.DENY, "no");

        // Assertions
        verify(engine).resume(flow, RUN_ID, false);
        verify(flow).onDenied(any());
        verify(flow, never()).execute(any());
    }

    private ApprovalRequestEntity given(ApprovalStatus status, Instant expiresAt) {
        ApprovalRequestEntity request = new ApprovalRequestEntity();
        request.setId(id.toString());
        request.setFlowType(FLOW_TYPE);
        request.setEngine(ApprovalEngine.GRAPH);
        request.setEngineRunId(RUN_ID);
        request.setProposalJson(ApprovalServiceImplTest.PROPOSAL_JSON);
        request.setProposalHash(sha256(ApprovalServiceImplTest.PROPOSAL_JSON));
        request.setRequestedBy("alice");
        request.setStatus(status);
        request.setExpiresAt(expiresAt);
        when(repository.findById(id.toString())).thenReturn(Optional.of(request));
        return request;
    }
}
