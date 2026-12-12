package mb.oauth2authorizationserver.service.impl;

import mb.oauth2authorizationserver.data.entity.Authority;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.data.repository.AuthorityRepository;
import mb.oauth2authorizationserver.data.repository.UserRepository;
import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    private final Pageable pageable = PageRequest.of(0, 10);

    @Mock
    private UserRepository userRepository;

    @Mock
    private AuthorityRepository authorityRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @InjectMocks
    private UserServiceImpl userService;

    @Test
    void getAllUsers_ShouldReturnPage_WhenUsersExist() {
        // Arrange
        Page<SecurityUser> page = new PageImpl<>(List.of(new SecurityUser()));
        when(userRepository.findAll(pageable)).thenReturn(page);

        // Act
        Page<SecurityUser> result = userService.getAllUsers(pageable);

        // Assertions
        assertThat(result).isSameAs(page);
    }

    @Test
    void findAllByEnabledTrue_ShouldReturnEnabledUsers_WhenEnabledUsersExist() {
        // Arrange
        Page<SecurityUser> page = new PageImpl<>(List.of(new SecurityUser()));
        when(userRepository.findByEnabledTrue(pageable)).thenReturn(page);

        // Act
        Page<SecurityUser> result = userService.findAllByEnabledTrue(pageable);

        // Assertions
        assertThat(result).isSameAs(page);
    }

    @Test
    void findByNameAndLastName_ShouldReturnMatchingUsers_WhenNamesMatch() {
        // Arrange
        Page<SecurityUser> page = new PageImpl<>(List.of(new SecurityUser()));
        when(userRepository.findByFirstNameContainingIgnoreCaseAndLastNameContainingIgnoreCase("a", "b", pageable)).thenReturn(page);

        // Act
        Page<SecurityUser> result = userService.findByNameAndLastName("a", "b", pageable);

        // Assertions
        assertThat(result).isSameAs(page);
    }

    @Test
    void findByNameAndLastNameAndEnabledTrue_ShouldReturnMatchingEnabledUsers_WhenNamesMatch() {
        // Arrange
        Page<SecurityUser> page = new PageImpl<>(List.of(new SecurityUser()));
        when(userRepository.findByFirstNameContainingIgnoreCaseAndLastNameContainingIgnoreCaseAndEnabledTrue("a", "b", pageable)).thenReturn(page);

        // Act
        Page<SecurityUser> result = userService.findByNameAndLastNameAndEnabledTrue("a", "b", pageable);

        // Assertions
        assertThat(result).isSameAs(page);
    }

    @Test
    void findById_ShouldReturnUser_WhenUserExists() {
        // Arrange
        SecurityUser user = new SecurityUser();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        // Act
        SecurityUser result = userService.findById(1L);

        // Assertions
        assertThat(result).isSameAs(user);
    }

    @Test
    void findById_ShouldThrowUserNotFound_WhenUserDoesNotExist() {
        // Arrange
        when(userRepository.findById(1L)).thenReturn(Optional.empty());

        // Act
        // Assertions
        assertThatThrownBy(() -> userService.findById(1L))
                .isInstanceOf(BaseException.class)
                .extracting(e -> ((BaseException) e).getErrorCode())
                .isEqualTo(OAuth2AuthorizationServerServiceErrorCode.USER_NOT_FOUND);
    }

    @Test
    void existsByUsername_ShouldReturnTrue_WhenUserExists() {
        // Arrange
        when(userRepository.findByUsername("john")).thenReturn(Optional.of(new SecurityUser()));

        // Act
        // Assertions
        assertThat(userService.existsByUsername("john")).isTrue();
    }

    @Test
    void existsByUsername_ShouldReturnFalse_WhenUserDoesNotExist() {
        // Arrange
        when(userRepository.findByUsername("john")).thenReturn(Optional.empty());

        // Act
        // Assertions
        assertThat(userService.existsByUsername("john")).isFalse();
    }

    @Test
    void save_ShouldEncodePasswordAndAssignDefaultAuthorities_WhenPasswordSetAndNoAuthorities() {
        // Arrange
        SecurityUser user = new SecurityUser();
        user.setPassword("plain");
        Set<Authority> defaults = Set.of(new Authority());
        when(passwordEncoder.encode("plain")).thenReturn("encoded");
        when(authorityRepository.findAllByDefaultAuthorityIsTrue()).thenReturn(defaults);
        when(userRepository.save(user)).thenReturn(user);

        // Act
        SecurityUser result = userService.save(user);

        // Assertions
        assertThat(result.getPassword()).isEqualTo("encoded");
        assertThat(result.getAuthorities()).isEqualTo(defaults);
    }

    @Test
    void save_ShouldKeepPasswordAndAuthorities_WhenPasswordBlankAndAuthoritiesPresent() {
        // Arrange
        SecurityUser user = new SecurityUser();
        user.setPassword(" ");
        Set<Authority> authorities = Set.of(new Authority());
        user.setAuthorities(authorities);
        when(userRepository.save(user)).thenReturn(user);

        // Act
        SecurityUser result = userService.save(user);

        // Assertions
        assertThat(result.getPassword()).isEqualTo(" ");
        assertThat(result.getAuthorities()).isEqualTo(authorities);
        verify(passwordEncoder, never()).encode(org.mockito.ArgumentMatchers.anyString());
        verify(authorityRepository, never()).findAllByDefaultAuthorityIsTrue();
    }

    @Test
    void update_ShouldSaveNewUser_WhenUserIsUpdated() {
        // Arrange
        SecurityUser oldUser = new SecurityUser();
        SecurityUser newUser = new SecurityUser();

        // Act
        userService.update(oldUser, newUser);

        // Assertions
        verify(userRepository).save(newUser);
    }

    @Test
    void delete_ShouldDeleteUser_WhenUserIsGiven() {
        // Arrange
        SecurityUser user = new SecurityUser();

        // Act
        userService.delete(user);

        // Assertions
        verify(userRepository).delete(user);
    }

    @Test
    void createUser_ShouldSaveUser_WhenUserIsGiven() {
        // Arrange
        SecurityUser user = new SecurityUser();
        when(userRepository.save(user)).thenReturn(user);

        // Act
        // Assertions
        assertThat(userService.createUser(user)).isSameAs(user);
    }

    @Test
    void updateUserById_ShouldSaveUser_WhenUserIsGiven() {
        // Arrange
        SecurityUser user = new SecurityUser();
        when(userRepository.save(user)).thenReturn(user);

        // Act
        // Assertions
        assertThat(userService.updateUserById(user)).isSameAs(user);
    }

    @Test
    void getUserById_ShouldThrow_WhenUserDoesNotExist() {
        // Arrange
        when(userRepository.findById(5L)).thenReturn(Optional.empty());

        // Act
        // Assertions
        assertThatThrownBy(() -> userService.getUserById(5L)).isInstanceOf(BaseException.class);
    }

    @Test
    void deleteUserById_ShouldDeleteById_WhenUserExists() {
        // Arrange
        SecurityUser user = new SecurityUser();
        user.setId(7L);
        when(userRepository.findById(7L)).thenReturn(Optional.of(user));

        // Act
        userService.deleteUserById(7L);

        // Assertions
        verify(userRepository).deleteById(7L);
    }

    @Test
    void deleteUserById_ShouldNotDelete_WhenUserDoesNotExist() {
        // Arrange
        when(userRepository.findById(7L)).thenReturn(Optional.empty());

        // Act
        // Assertions
        assertThatThrownBy(() -> userService.deleteUserById(7L)).isInstanceOf(BaseException.class);
        verify(userRepository, never()).deleteById(org.mockito.ArgumentMatchers.anyLong());
    }
}
