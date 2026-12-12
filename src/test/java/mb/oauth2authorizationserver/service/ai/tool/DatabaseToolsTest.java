package mb.oauth2authorizationserver.service.ai.tool;

import mb.oauth2authorizationserver.data.entity.Authority;
import mb.oauth2authorizationserver.data.entity.Client;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.data.entity.UserLoginAttempt;
import mb.oauth2authorizationserver.data.repository.ClientRepository;
import mb.oauth2authorizationserver.data.repository.UserLoginAttemptRepository;
import mb.oauth2authorizationserver.data.repository.UserRepository;
import mb.oauth2authorizationserver.model.committee.db.ClientSummary;
import mb.oauth2authorizationserver.model.committee.db.LoginAttemptSummary;
import mb.oauth2authorizationserver.model.committee.db.UserSummary;
import mb.oauth2authorizationserver.model.enums.LoginStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DatabaseToolsTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private ClientRepository clientRepository;

    @Mock
    private UserLoginAttemptRepository loginAttemptRepository;

    @InjectMocks
    private DatabaseTools databaseTools;

    @Test
    void findUser_ShouldReturnSummaryWithoutPassword_WhenUserExists() {
        // Arrange
        when(userRepository.findByUsername("alice")).thenReturn(Optional.of(user()));

        // Act
        UserSummary result = databaseTools.findUser("alice");

        // Assertions
        assertThat(result.username()).isEqualTo("alice");
        assertThat(result.authorities()).containsExactly("ROLE_ADMIN", "ROLE_USER");
        assertThat(result.toString()).doesNotContain("secret-hash");
    }

    @Test
    void findUser_ShouldReturnNull_WhenUserDoesNotExist() {
        // Arrange
        when(userRepository.findByUsername("nobody")).thenReturn(Optional.empty());

        // Act
        UserSummary result = databaseTools.findUser("nobody");

        // Assertions
        assertThat(result).isNull();
    }

    @Test
    void searchUsers_ShouldCapRowsAndTreatNullAsEmpty_WhenNamePartsAreMissing() {
        // Arrange
        Page<SecurityUser> page = new PageImpl<>(List.of(user()));
        when(userRepository.findByFirstNameContainingIgnoreCaseAndLastNameContainingIgnoreCase(eq(""), eq("Smith"), any(Pageable.class))).thenReturn(page);

        // Act
        List<UserSummary> result = databaseTools.searchUsers(null, " Smith ");

        // Assertions
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(userRepository).findByFirstNameContainingIgnoreCaseAndLastNameContainingIgnoreCase(eq(""), eq("Smith"), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(DatabaseTools.MAX_ROWS);
        assertThat(result).extracting(UserSummary::username).containsExactly("alice");
    }

    @Test
    void findClient_ShouldReturnSummaryWithoutSecret_WhenClientExists() {
        // Arrange
        Client client = new Client();
        client.setClientId("web");
        client.setClientName("Web app");
        client.setClientSecret("client-secret-value");
        client.setScopes("read,write");
        when(clientRepository.findByClientId("web")).thenReturn(Optional.of(client));

        // Act
        ClientSummary result = databaseTools.findClient("web");

        // Assertions
        assertThat(result.clientId()).isEqualTo("web");
        assertThat(result.scopes()).isEqualTo("read,write");
        assertThat(result.toString()).doesNotContain("client-secret-value");
    }

    @Test
    void findClient_ShouldReturnNull_WhenClientDoesNotExist() {
        // Arrange
        when(clientRepository.findByClientId("missing")).thenReturn(Optional.empty());

        // Act
        ClientSummary result = databaseTools.findClient("missing");

        // Assertions
        assertThat(result).isNull();
    }

    @Test
    void loginAttempts_ShouldClampLimitToMaxRows_WhenLimitIsTooLarge() {
        // Arrange
        LocalDateTime now = LocalDateTime.now();
        when(loginAttemptRepository.findByUserId(eq(1L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(new UserLoginAttempt(1L, LoginStatus.SUCCESS, 1L, now))));

        // Act
        List<LoginAttemptSummary> result = databaseTools.loginAttempts(1L, 1000);

        // Assertions
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(loginAttemptRepository).findByUserId(eq(1L), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(DatabaseTools.MAX_ROWS);
        assertThat(pageable.getValue().getSort().getOrderFor("loginDate")).isNotNull();
        Sort.Order loginDate = pageable.getValue().getSort().getOrderFor("loginDate");
        assertThat(loginDate).isNotNull();
        assertThat(loginDate.isDescending()).isTrue();
        assertThat(result).containsExactly(new LoginAttemptSummary("SUCCESS", now));
    }

    @Test
    void loginAttempts_ShouldUseMaxRows_WhenLimitIsMissing() {
        // Arrange
        when(loginAttemptRepository.findByUserId(eq(1L), any(Pageable.class))).thenReturn(Page.empty());

        // Act
        List<LoginAttemptSummary> result = databaseTools.loginAttempts(1L, null);

        // Assertions
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(loginAttemptRepository).findByUserId(eq(1L), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(DatabaseTools.MAX_ROWS);
        assertThat(result).isEmpty();
    }

    private SecurityUser user() {
        Authority admin = new Authority();
        admin.setAuthority("ROLE_ADMIN");
        Authority basic = new Authority();
        basic.setAuthority("ROLE_USER");
        return SecurityUser.builder().id(1L).username("alice").firstName("Alice").lastName("Smith").email("alice@example.com").password("secret-hash").authorities(Set.of(basic, admin)).build();
    }
}
