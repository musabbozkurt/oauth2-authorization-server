package mb.oauth2authorizationserver.service.ai.impl;

import mb.oauth2authorizationserver.api.response.DatabaseAnswerResponse;
import mb.oauth2authorizationserver.service.ai.DatabaseQuestionService;
import mb.oauth2authorizationserver.service.ai.tool.DatabaseTools;
import mb.oauth2authorizationserver.service.ai.tool.SqlQueryTool;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Answers questions from database results only. The fixed {@link DatabaseTools} are always available;
 * the free-form {@link SqlQueryTool} is added only when it is enabled.
 */
@Service
public class DatabaseQuestionServiceImpl implements DatabaseQuestionService {

    private static final String SYSTEM = """
            You answer questions about the data of an OAuth2 authorization server (users, clients, login attempts).
            Always call the database tools first and answer only from their results.
            Be precise: quote names, ids, counts and dates exactly as returned.
            If the tools return nothing or cannot answer the question, reply exactly: No data found.
            Never guess and never reveal passwords or secrets.
            """;

    private final ChatClient chatClient;

    public DatabaseQuestionServiceImpl(ChatClient.Builder builder, DatabaseTools databaseTools, ObjectProvider<SqlQueryTool> sqlQueryTool) {
        ChatClient.Builder clientBuilder = builder.clone().defaultSystem(SYSTEM).defaultTools(databaseTools);
        sqlQueryTool.ifAvailable(clientBuilder::defaultTools);
        this.chatClient = clientBuilder.build();
    }

    @Override
    public DatabaseAnswerResponse ask(String question) {
        String answer = chatClient.prompt().user(question).call().content();
        return new DatabaseAnswerResponse(question, answer);
    }
}
