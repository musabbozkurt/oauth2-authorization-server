package mb.oauth2authorizationserver.config.security.pqc;

import mb.oauth2authorizationserver.constants.PqcConstants;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.server.authorization.authentication.OAuth2ClientAuthenticationToken;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PqcPasswordAuthenticationConverterTest {

    private final PqcPasswordAuthenticationConverter converter = new PqcPasswordAuthenticationConverter();

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        SecurityContextHolder.getContext().setAuthentication(new OAuth2ClientAuthenticationToken("client", ClientAuthenticationMethod.CLIENT_SECRET_BASIC, "secret", null));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void convert_ShouldReturnNull_WhenGrantTypeIsNotPqc() {
        // Arrange
        // Act
        Authentication customPassword = converter.convert(request("custom_password", "alice", "pw"));
        Authentication password = converter.convert(request("password", "alice", "pw"));
        Authentication empty = converter.convert(new MockHttpServletRequest());

        // Assertions
        assertNull(customPassword);
        assertNull(password);
        assertNull(empty);
    }

    @Test
    void convert_ShouldBuildPqcToken_WhenRequestIsValid() {
        // Arrange
        MockHttpServletRequest request = request(PqcConstants.GRANT_TYPE, "alice", "pw");
        request.setParameter("scope", "read write");

        // Act
        Authentication result = converter.convert(request);

        // Assertions
        PqcPasswordAuthenticationToken token = assertInstanceOf(PqcPasswordAuthenticationToken.class, result);
        assertEquals("alice", token.getUsername());
        assertEquals("pw", token.getPassword());
        assertEquals(Set.of("read", "write"), token.getScopes());
        assertEquals(PqcConstants.GRANT_TYPE, token.getGrantType().getValue());
    }

    @Test
    void convert_ShouldRejectRequest_WhenUsernameOrPasswordIsMissing() {
        // Arrange
        MockHttpServletRequest noUser = request(PqcConstants.GRANT_TYPE, null, "pw");
        MockHttpServletRequest noPassword = request(PqcConstants.GRANT_TYPE, "alice", null);

        // Act
        OAuth2AuthenticationException noUserError = assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(noUser));
        OAuth2AuthenticationException noPasswordError = assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(noPassword));

        // Assertions
        assertEquals(OAuth2ErrorCodes.INVALID_REQUEST, noUserError.getError().getErrorCode());
        assertEquals(OAuth2ErrorCodes.INVALID_REQUEST, noPasswordError.getError().getErrorCode());
    }

    @Test
    void convert_ShouldRejectRequest_WhenParameterIsRepeated() {
        // Arrange
        MockHttpServletRequest request = request(PqcConstants.GRANT_TYPE, "alice", "pw");
        request.addParameter("username", "mallory");

        // Act
        OAuth2AuthenticationException exception = assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(request));

        // Assertions
        assertEquals(OAuth2ErrorCodes.INVALID_REQUEST, exception.getError().getErrorCode());
    }

    @Test
    void convert_ShouldRejectRequest_WhenClientIsNotAuthenticated() {
        // Arrange
        SecurityContextHolder.clearContext();
        MockHttpServletRequest httpRequest = request(PqcConstants.GRANT_TYPE, "alice", "pw");

        // Act
        OAuth2AuthenticationException exception = assertThrows(OAuth2AuthenticationException.class, () -> converter.convert(httpRequest));

        // Assertions
        assertEquals(OAuth2ErrorCodes.INVALID_CLIENT, exception.getError().getErrorCode());
    }

    private MockHttpServletRequest request(String grantType, @Nullable String username, @Nullable String password) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("grant_type", grantType);
        if (username != null) {
            request.setParameter("username", username);
        }
        if (password != null) {
            request.setParameter("password", password);
        }
        return request;
    }
}
