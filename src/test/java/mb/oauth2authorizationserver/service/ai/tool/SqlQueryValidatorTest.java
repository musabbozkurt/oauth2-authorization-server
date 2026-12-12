package mb.oauth2authorizationserver.service.ai.tool;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqlQueryValidatorTest {

    private final SqlQueryValidator validator = new SqlQueryValidator();

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT username, email FROM users WHERE enabled = 1",
            "select count(*) from users",
            "SELECT u.username, a.authority FROM users u JOIN users_authorities ua ON ua.users_id = u.id JOIN authorities a ON a.id = ua.authorities_id",
            "SELECT client_id, scopes FROM oauth2_authorization_server.client",
            "SELECT login_status, COUNT(id) FROM `user_login_attempts` GROUP BY login_status"
    })
    void validate_ShouldReturnSql_WhenQueryIsAllowed(String sql) {
        // Arrange
        // Act
        String result = validator.validate(sql);

        // Assertions
        assertThat(result).isEqualTo(sql);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void validate_ShouldThrow_WhenSqlIsBlank(String sql) {
        // Arrange
        // Act
        // Assertions
        assertThatThrownBy(() -> validator.validate(sql)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "DELETE FROM users",
            "UPDATE users SET enabled = 0",
            "DROP TABLE users",
            "INSERT INTO users(id) VALUES (1)"
    })
    void validate_ShouldThrow_WhenStatementIsNotSelect(String sql) {
        // Arrange
        // Act
        // Assertions
        assertThatThrownBy(() -> validator.validate(sql)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("SELECT");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT username FROM users; DROP TABLE users",
            "SELECT username FROM users -- comment",
            "SELECT username FROM users /* comment */",
            "SELECT username FROM users # comment"
    })
    void validate_ShouldThrow_WhenQueryHasMultipleStatementsOrComments(String sql) {
        // Arrange
        // Act
        // Assertions
        assertThatThrownBy(() -> validator.validate(sql)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("comments");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT password FROM users",
            "SELECT username, PASSWORD FROM users",
            "SELECT client_secret FROM client",
            "SELECT access_token_value FROM client",
            "SELECT username FROM users WHERE password LIKE 'a%'",
            "SELECT username INTO OUTFILE '/tmp/x' FROM users",
            "SELECT SLEEP(10) FROM users"
    })
    void validate_ShouldThrow_WhenQueryMentionsSensitiveOrDangerousWord(String sql) {
        // Arrange
        // Act
        // Assertions
        assertThatThrownBy(() -> validator.validate(sql)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("forbidden");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SELECT * FROM users", "SELECT u.* FROM users u"})
    void validate_ShouldThrow_WhenQuerySelectsStar(String sql) {
        // Arrange
        // Act
        // Assertions
        assertThatThrownBy(() -> validator.validate(sql)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("explicit columns");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT id FROM authorization",
            "SELECT id FROM vector_store",
            "SELECT id FROM users JOIN information_schema.tables ON 1 = 1",
            "SELECT id FROM oauth2_authorization_server.authorization"
    })
    void validate_ShouldThrow_WhenTableIsNotAllowed(String sql) {
        // Arrange
        // Act
        // Assertions
        assertThatThrownBy(() -> validator.validate(sql)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not allowed");
    }

    @Test
    void validate_ShouldThrow_WhenQueryReadsNoTable() {
        // Arrange
        // Act
        // Assertions
        assertThatThrownBy(() -> validator.validate("SELECT 1")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("allowed table");
    }
}
