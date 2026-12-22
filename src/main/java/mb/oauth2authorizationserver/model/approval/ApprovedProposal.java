package mb.oauth2authorizationserver.model.approval;

import java.util.UUID;

/**
 * Passed to {@code ApprovalFlow#execute}. Only created after the approval was recorded.
 *
 * @param approvalId id of the approval request
 * @param flowType   flow type that produced the proposal
 * @param proposal   the exact proposal that was approved (verified against its stored hash)
 * @param approvedBy subject of the approver
 * @param <P>        proposal type
 */
public record ApprovedProposal<P>(UUID approvalId, String flowType, P proposal, String approvedBy) {
}
