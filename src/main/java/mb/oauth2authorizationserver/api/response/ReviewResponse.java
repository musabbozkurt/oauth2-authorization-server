package mb.oauth2authorizationserver.api.response;

import mb.oauth2authorizationserver.model.committee.Panel;
import mb.oauth2authorizationserver.model.enums.Verdict;

/**
 * Outcome of a review step. {@code status} is COMPLETED, PAUSED_FOR_ORGANIZER or RESOLVED;
 * {@code panel} is only present when the reviewers ran in this call.
 */
public record ReviewResponse(String topic, String runId, String status, Verdict verdict, Panel panel) {

}
