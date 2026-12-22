package mb.oauth2authorizationserver.data.repository;

import mb.oauth2authorizationserver.data.entity.ApprovalRequestEntity;
import mb.oauth2authorizationserver.model.enums.ApprovalDecision;
import mb.oauth2authorizationserver.model.enums.ApprovalStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Every status change is one conditional UPDATE ("compare and set"). The returned count is 1 only when the row was
 * still in the expected state, so two concurrent decisions cannot both win. Each update runs in its own transaction.
 */
public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequestEntity, String> {

    List<ApprovalRequestEntity> findByStatusOrderByCreatedAtDesc(ApprovalStatus status);

    List<ApprovalRequestEntity> findByStatusAndExpiresAtBefore(ApprovalStatus status, Instant now);

    /**
     * PENDING to APPROVED or DENIED. Fails (returns 0) when the request is no longer pending or its deadline passed.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update ApprovalRequestEntity a
               set a.status = :to, a.decision = :decision, a.decidedBy = :decidedBy,
                   a.decisionComment = :comment, a.decidedAt = :now
             where a.id = :id and a.expiresAt > :now
               and a.status = mb.oauth2authorizationserver.model.enums.ApprovalStatus.PENDING
            """)
    int decide(@Param("id") String id,
               @Param("to") ApprovalStatus to,
               @Param("decision") ApprovalDecision decision,
               @Param("decidedBy") String decidedBy,
               @Param("comment") String comment,
               @Param("now") Instant now);

    /**
     * Moves a request from one status to another, for example PENDING to EXPIRED.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update ApprovalRequestEntity a set a.status = :to where a.id = :id and a.status = :from")
    int changeStatus(@Param("id") String id,
                     @Param("from") ApprovalStatus from,
                     @Param("to") ApprovalStatus to);

    /**
     * APPROVED to EXECUTED or FAILED, with the result or a short failure message.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update ApprovalRequestEntity a
               set a.status = :to, a.resultJson = :resultJson, a.failureMessage = :failureMessage
             where a.id = :id and a.status = mb.oauth2authorizationserver.model.enums.ApprovalStatus.APPROVED
            """)
    void finish(@Param("id") String id,
                @Param("to") ApprovalStatus to,
                @Param("resultJson") String resultJson,
                @Param("failureMessage") String failureMessage);
}
