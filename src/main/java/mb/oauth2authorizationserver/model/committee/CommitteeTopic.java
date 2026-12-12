package mb.oauth2authorizationserver.model.committee;

import mb.oauth2authorizationserver.model.enums.Verdict;

import java.util.List;

/**
 * A reviewable topic (talk, pull request, job application, ...) described as data:
 * who reviews it, what they know about the domain and where the accept/reject thresholds are.
 */
public record CommitteeTopic(String id, String name, String context, double acceptAt, double rejectAt,
                             List<ReviewerSpec> reviewers) {

    public Decision decide(Panel panel) {
        double average = panel.averageScore();
        Verdict verdict = Verdict.ORGANIZER_DECIDES;
        if (average >= acceptAt) {
            verdict = Verdict.ACCEPTED;
        } else if (average <= rejectAt) {
            verdict = Verdict.REJECTED;
        }
        return new Decision(verdict, panel);
    }
}
