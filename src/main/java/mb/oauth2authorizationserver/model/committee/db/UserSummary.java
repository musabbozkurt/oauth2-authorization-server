package mb.oauth2authorizationserver.model.committee.db;

import java.util.List;

/**
 * Non-sensitive view of a user for AI tools. Never carries the password.
 */
public record UserSummary(Long id, String username, String firstName, String lastName, String email, boolean enabled,
                          boolean accountNonLocked, List<String> authorities) {

}
