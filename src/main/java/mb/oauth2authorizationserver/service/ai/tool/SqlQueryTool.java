package mb.oauth2authorizationserver.service.ai.tool;

import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Lets an agent run its own SELECT. Disabled unless {@code app.committee.sql-tool.enabled=true}.
 * Statements are checked by {@link SqlQueryValidator}; rows and time are capped.
 */
@Component
@ConditionalOnProperty(name = "app.committee.sql-tool.enabled", havingValue = "true")
public class SqlQueryTool {

    private final JdbcTemplate jdbcTemplate;
    private final SqlQueryValidator validator = new SqlQueryValidator();

    public SqlQueryTool(JdbcTemplate jdbcTemplate,
                        @Value("${app.committee.sql-tool.max-rows:50}") int maxRows,
                        @Value("${app.committee.sql-tool.timeout-seconds:5}") int timeoutSeconds) {
        if (Objects.isNull(jdbcTemplate.getDataSource())) {
            throw new BaseException(OAuth2AuthorizationServerServiceErrorCode.UNEXPECTED_ERROR, "JdbcTemplate must have a DataSource");
        }
        this.jdbcTemplate = new JdbcTemplate(jdbcTemplate.getDataSource());
        this.jdbcTemplate.setMaxRows(maxRows);
        this.jdbcTemplate.setQueryTimeout(timeoutSeconds);
    }

    @Tool(description = """
            Runs one read-only SQL SELECT and returns the rows. Tables: users(id, first_name, last_name, username, email, enabled, account_non_locked),
            authorities(id, authority), users_authorities(users_id, authorities_id), client(client_id, client_name, scopes, authorization_grant_types),
            user_login_attempts(id, user_id, login_status, login_date). Select explicit columns, never *. Passwords and secrets are not available.
            """)
    @Transactional(readOnly = true)
    public List<Map<String, Object>> query(@ToolParam(description = "A single SELECT statement") String sql) {
        return jdbcTemplate.queryForList(validator.validate(sql));
    }
}
