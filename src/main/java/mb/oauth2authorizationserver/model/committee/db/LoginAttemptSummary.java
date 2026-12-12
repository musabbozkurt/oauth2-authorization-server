package mb.oauth2authorizationserver.model.committee.db;

import java.time.LocalDateTime;

public record LoginAttemptSummary(String status, LocalDateTime loginDate) {

}
