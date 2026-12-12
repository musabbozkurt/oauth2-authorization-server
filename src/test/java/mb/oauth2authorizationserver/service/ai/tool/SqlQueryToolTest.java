package mb.oauth2authorizationserver.service.ai.tool;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqlQueryToolTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(JdbcTemplate.class, () -> new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:sqltool;DB_CLOSE_DELAY=-1", "sa", "")))
            .withUserConfiguration(SqlQueryTool.class);

    @Test
    void context_ShouldNotCreateSqlQueryTool_WhenPropertyIsMissing() {
        // Arrange
        // Act
        // Assertions
        runner.run(context -> assertThat(context).doesNotHaveBean(SqlQueryTool.class));
    }

    @Test
    void context_ShouldNotCreateSqlQueryTool_WhenPropertyIsFalse() {
        // Arrange
        // Act
        // Assertions
        runner.withPropertyValues("app.committee.sql-tool.enabled=false").run(context -> assertThat(context).doesNotHaveBean(SqlQueryTool.class));
    }

    @Test
    void context_ShouldCreateSqlQueryTool_WhenPropertyIsTrue() {
        // Arrange
        // Act
        // Assertions
        runner.withPropertyValues("app.committee.sql-tool.enabled=true").run(context -> assertThat(context).hasSingleBean(SqlQueryTool.class));
    }

    @Test
    void query_ShouldThrow_WhenSqlIsNotAllowed() {
        // Arrange
        SqlQueryTool tool = new SqlQueryTool(new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:sqltool3", "sa", "")), 10, 5);

        // Act
        // Assertions
        assertThatThrownBy(() -> tool.query("delete from users")).isInstanceOf(IllegalArgumentException.class);
    }
}
