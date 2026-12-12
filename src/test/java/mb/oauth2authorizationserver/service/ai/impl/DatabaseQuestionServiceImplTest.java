package mb.oauth2authorizationserver.service.ai.impl;

import mb.oauth2authorizationserver.api.response.DatabaseAnswerResponse;
import mb.oauth2authorizationserver.model.committee.db.UserSummary;
import mb.oauth2authorizationserver.service.ai.tool.DatabaseTools;
import mb.oauth2authorizationserver.service.ai.tool.SqlQueryTool;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.ai.agent.test.ScriptedChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DatabaseQuestionServiceImplTest {

    private final DatabaseTools databaseTools = mock(DatabaseTools.class);

    @Test
    void ask_ShouldAnswerFromToolResult_WhenModelCallsDatabaseTool() {
        // Arrange
        when(databaseTools.findUser("alice")).thenReturn(new UserSummary(7L, "alice", "Alice", "Smith", "alice@example.com", true, true, List.of("ROLE_USER")));
        ScriptedChatModel model = new ScriptedChatModel()
                .replyWithToolCall("findUser", "{\"username\":\"alice\"}")
                .reply("Alice Smith (id 7) is enabled.");

        // Act
        DatabaseAnswerResponse response = service(model, null).ask("Is alice enabled?");

        // Assertions
        verify(databaseTools).findUser("alice");
        assertThat(response.question()).isEqualTo("Is alice enabled?");
        assertThat(response.answer()).isEqualTo("Alice Smith (id 7) is enabled.");
        assertThat(model.getPrompts()).hasSize(2);
        assertThat(model.lastPrompt().getInstructions().toString()).contains("alice@example.com");
    }

    @Test
    void ask_ShouldTellModelToAnswerOnlyFromTools_WhenQuestionIsAsked() {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().reply("No data found.");

        // Act
        DatabaseAnswerResponse response = service(model, null).ask("Who is the CEO?");

        // Assertions
        assertThat(response.answer()).isEqualTo("No data found.");
        assertThat(model.lastPrompt().getInstructions().toString()).contains("answer only from their results").contains("No data found");
    }

    @Test
    void ask_ShouldOfferOnlyFixedTools_WhenSqlToolIsDisabled() {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().reply("ok");

        // Act
        service(model, null).ask("Anything?");

        // Assertions
        assertThat(toolNames(model)).containsExactlyInAnyOrder("findUser", "searchUsers", "findClient", "loginAttempts");
    }

    @Test
    void ask_ShouldOfferSqlTool_WhenSqlToolIsEnabled() {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().reply("ok");

        // Act
        service(model, new SqlQueryTool(new org.springframework.jdbc.core.JdbcTemplate(mock(javax.sql.DataSource.class)), 10, 1)).ask("Anything?");

        // Assertions
        assertThat(toolNames(model)).contains("query", "findUser");
    }

    private List<String> toolNames(ScriptedChatModel model) {
        var options = (ToolCallingChatOptions) model.lastPrompt().getOptions();
        return Optional.ofNullable(options)
                .map(o -> Optional.ofNullable(o.getToolCallbacks())
                        .stream().flatMap(Collection::stream)
                        .map(callback -> callback.getToolDefinition().name()).toList())
                .orElse(List.of());
    }

    @SuppressWarnings("unchecked")
    private DatabaseQuestionServiceImpl service(ScriptedChatModel model, SqlQueryTool sqlQueryTool) {
        ObjectProvider<SqlQueryTool> provider = mock(ObjectProvider.class);
        Mockito.doAnswer(invocation -> {
            if (sqlQueryTool != null) {
                invocation.<java.util.function.Consumer<SqlQueryTool>>getArgument(0).accept(sqlQueryTool);
            }
            return null;
        }).when(provider).ifAvailable(org.mockito.ArgumentMatchers.any());
        return new DatabaseQuestionServiceImpl(ChatClient.builder(model), databaseTools, provider);
    }
}
