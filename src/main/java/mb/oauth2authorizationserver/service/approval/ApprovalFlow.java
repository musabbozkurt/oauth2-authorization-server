package mb.oauth2authorizationserver.service.approval;

import mb.oauth2authorizationserver.model.approval.ApprovedProposal;
import mb.oauth2authorizationserver.model.approval.DeniedProposal;

/**
 * A generic approve/deny flow. Implement this interface as a Spring bean and the approval API can start it,
 * pause it at the approval gate, and run its side effect after an approval.
 *
 * <p>Lifecycle:</p>
 * <ol>
 *   <li>{@link #propose(Object)} runs the agent step and returns the proposal (no side effects).</li>
 *   <li>The flow pauses at its approval gate. The proposal is stored as a pending approval request.</li>
 *   <li>A human approves or denies through {@code POST /api/v1/approvals/{id}/decision}.</li>
 *   <li>On approve, {@link #execute(ApprovedProposal)} runs the side effect (it may trigger another agent).</li>
 *   <li>On deny, {@link #onDenied(DeniedProposal)} runs instead. Nothing is executed.</li>
 * </ol>
 *
 * @param <I> input type of the flow (JSON in the start request)
 * @param <P> proposal type shown to the approver
 * @param <R> result type returned after execution
 */
public interface ApprovalFlow<I, P, R> {

    /**
     * Unique flow type used in the API path variable, for example {@code trip-booking}.
     */
    String type();

    Class<I> inputType();

    Class<P> proposalType();

    /**
     * Agent step: builds the proposal that needs approval. Must not have side effects.
     */
    P propose(I input);

    /**
     * Runs only after the proposal was approved, and at most once per approval request.
     */
    R execute(ApprovedProposal<P> approved);

    /**
     * Optional hook after a denial. Nothing is executed.
     */
    default void onDenied(DeniedProposal<P> denied) {
        // no-op by default
    }
}
