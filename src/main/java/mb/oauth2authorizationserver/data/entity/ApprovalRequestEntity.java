package mb.oauth2authorizationserver.data.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import mb.oauth2authorizationserver.model.enums.ApprovalDecision;
import mb.oauth2authorizationserver.model.enums.ApprovalEngine;
import mb.oauth2authorizationserver.model.enums.ApprovalStatus;

import java.time.Instant;

/**
 * One approval request: the proposal of a flow that waits for an approve or deny decision.
 */
@Getter
@Setter
@Entity
@NoArgsConstructor
@Table(name = "approval_request")
public class ApprovalRequestEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(length = 100)
    private String flowType;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ApprovalEngine engine;

    @Column(length = 255)
    private String engineRunId;

    @Lob
    @Column(length = 4000)
    private String proposalJson;

    @Column(length = 64)
    private String proposalHash;

    @Column
    private String requestedBy;

    @Column
    private String decidedBy;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ApprovalDecision decision;

    @Column(length = 1000)
    private String decisionComment;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ApprovalStatus status;

    @Lob
    @Column(length = 4000)
    private String resultJson;

    @Column(length = 1000)
    private String failureMessage;

    private Instant createdAt;

    private Instant expiresAt;

    private Instant decidedAt;
}
