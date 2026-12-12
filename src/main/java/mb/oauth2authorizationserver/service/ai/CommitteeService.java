package mb.oauth2authorizationserver.service.ai;

import mb.oauth2authorizationserver.api.response.ReviewResponse;
import mb.oauth2authorizationserver.model.committee.Submission;

public interface CommitteeService {

    /**
     * Runs the topic's reviewers in parallel; a close call pauses the run until {@link #decide}.
     */
    ReviewResponse review(String topicId, String runId, Submission submission);

    /**
     * Answers a paused run as the organizer. No reviewer is asked again.
     */
    ReviewResponse decide(String topicId, String runId, boolean accept);
}
