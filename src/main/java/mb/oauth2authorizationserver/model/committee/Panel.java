package mb.oauth2authorizationserver.model.committee;

import java.util.List;

public record Panel(List<ReviewerScore> scores) {

    public double averageScore() {
        return scores.stream().mapToInt(s -> s.review().score()).average().orElse(0.0);
    }
}
