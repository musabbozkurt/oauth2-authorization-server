package mb.oauth2authorizationserver.service.approval;

import mb.oauth2authorizationserver.model.enums.ApprovalEngine;

/**
 * Runs the agent part of an approval flow: propose, then pause at the approval gate until a decision arrives.
 * An engine knows nothing about the database or the approval rules. It only pauses and resumes.
 */
public interface ApprovalFlowEngine {

    ApprovalEngine type();

    /**
     * Runs {@link ApprovalFlow#propose(Object)} and pauses at the approval gate.
     */
    Pause start(ApprovalFlow<Object, Object, Object> flow, Object input);

    /**
     * Resumes a paused run. {@code approved=false} ends the run without going past the gate (deny or expiry).
     */
    void resume(ApprovalFlow<Object, Object, Object> flow, String runId, boolean approved);

    /**
     * A run that waits at the approval gate.
     *
     * @param runId    engine specific id used to resume the run
     * @param proposal what the approver is asked to approve
     */
    record Pause(String runId, Object proposal) {
    }
}
