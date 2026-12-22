package mb.oauth2authorizationserver.model.approval;

import java.util.UUID;

/**
 * Passed to {@code ApprovalFlow#onDenied}. Nothing is executed for a denied proposal.
 *
 * @param approvalId id of the approval request
 * @param flowType   flow type that produced the proposal
 * @param proposal   the denied proposal
 * @param deniedBy   subject of the approver
 * @param comment    optional comment from the approver
 * @param <P>        proposal type
 */
public record DeniedProposal<P>(UUID approvalId, String flowType, P proposal, String deniedBy, String comment) {
}
