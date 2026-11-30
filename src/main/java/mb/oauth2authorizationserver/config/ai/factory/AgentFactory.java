package mb.oauth2authorizationserver.config.ai.factory;

import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.service.AiServices;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import mb.oauth2authorizationserver.service.ai.impl.AssistantAgent;

import java.time.Duration;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AgentFactory {

    private static final int MEMORY_WINDOW = 20;

    public static ChatModel ollamaChatModel(String baseUrl, String modelName) {
        return OllamaChatModel.builder()
                .baseUrl(baseUrl)
                .modelName(modelName)
                .temperature(0.0)
                .timeout(Duration.ofMinutes(3))
                .build();
    }

    public static AssistantAgent create(ChatModel chatModel, Object... tools) {
        return AiServices.builder(AssistantAgent.class)
                .chatModel(chatModel)
                .tools(tools)
                .chatMemoryProvider(_ -> MessageWindowChatMemory.withMaxMessages(MEMORY_WINDOW))
                .build();
    }
}
