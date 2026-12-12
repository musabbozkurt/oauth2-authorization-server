package mb.oauth2authorizationserver.service.ai.tool;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.data.entity.Client;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.data.repository.ClientRepository;
import mb.oauth2authorizationserver.data.repository.UserLoginAttemptRepository;
import mb.oauth2authorizationserver.data.repository.UserRepository;
import mb.oauth2authorizationserver.model.committee.db.ClientSummary;
import mb.oauth2authorizationserver.model.committee.db.LoginAttemptSummary;
import mb.oauth2authorizationserver.model.committee.db.UserSummary;
import org.apache.commons.lang3.StringUtils;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Fixed, read-only database lookups for agents. Every method is parameterized, capped at {@link #MAX_ROWS} rows
 * and returns summaries that never contain passwords, client secrets or tokens.
 */
@Component
@RequiredArgsConstructor
public class DatabaseTools {

    static final int MAX_ROWS = 20;

    private final UserRepository userRepository;
    private final ClientRepository clientRepository;
    private final UserLoginAttemptRepository loginAttemptRepository;

    private static Pageable page() {
        return PageRequest.of(0, DatabaseTools.MAX_ROWS);
    }

    private static String blankToEmpty(String value) {
        return StringUtils.isBlank(value) ? "" : value.trim();
    }

    private static UserSummary toSummary(SecurityUser user) {
        List<String> authorities = Optional.of(user.getAuthorities()).stream()
                .flatMap(java.util.Collection::stream)
                .map(GrantedAuthority::getAuthority)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
        return new UserSummary(user.getId(), user.getUsername(), user.getFirstName(), user.getLastName(), user.getEmail(),
                user.isEnabled(), user.isAccountNonLocked(), authorities);
    }

    private static ClientSummary toSummary(Client client) {
        return new ClientSummary(client.getClientId(), client.getClientName(), client.getAuthorizationGrantTypes(), client.getScopes(),
                client.getAccessTokenValidity(), client.getRefreshTokenValidity());
    }

    @Tool(description = "Finds one user by exact username. Returns the user's profile, enabled/locked state and authorities, or null when not found.")
    @Transactional(readOnly = true)
    public UserSummary findUser(@ToolParam(description = "Exact username") String username) {
        return userRepository.findByUsername(username).map(DatabaseTools::toSummary).orElse(null);
    }

    @Tool(description = "Searches users by part of first name and last name (case-insensitive). Leave a part empty to ignore it. Returns at most 20 users.")
    @Transactional(readOnly = true)
    public List<UserSummary> searchUsers(@ToolParam(description = "Part of the first name") String firstName,
                                         @ToolParam(description = "Part of the last name") String lastName) {
        return userRepository.findByFirstNameContainingIgnoreCaseAndLastNameContainingIgnoreCase(blankToEmpty(firstName), blankToEmpty(lastName), page())
                .map(DatabaseTools::toSummary)
                .getContent();
    }

    @Tool(description = "Finds one OAuth2 client by exact client id. Returns its name, grant types, scopes and token validity, or null when not found.")
    @Transactional(readOnly = true)
    public ClientSummary findClient(@ToolParam(description = "Exact client id") String clientId) {
        return clientRepository.findByClientId(clientId).map(DatabaseTools::toSummary).orElse(null);
    }

    @Tool(description = "Lists the most recent login attempts (status and date) of a user id, newest first.")
    @Transactional(readOnly = true)
    public List<LoginAttemptSummary> loginAttempts(@ToolParam(description = "User id") Long userId,
                                                   @ToolParam(description = "Maximum number of attempts, 1 to 20") Integer limit) {
        int size = Math.clamp(Optional.ofNullable(limit).orElse(MAX_ROWS), 1, MAX_ROWS);
        return loginAttemptRepository.findByUserId(userId, PageRequest.of(0, size, Sort.by(Sort.Direction.DESC, "loginDate"))).stream()
                .map(attempt -> new LoginAttemptSummary(String.valueOf(attempt.getLoginStatus()), attempt.getLoginDate()))
                .toList();
    }
}
