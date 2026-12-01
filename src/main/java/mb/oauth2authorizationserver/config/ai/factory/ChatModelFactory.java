package mb.oauth2authorizationserver.config.ai.factory;

import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import mb.oauth2authorizationserver.model.enums.ChatModelProvider;
import org.apache.commons.lang3.StringUtils;

/**
 * Picks the first provider that has an API key (OpenAI, Anthropic, Gemini) and falls back to Ollama.
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class ChatModelFactory {

    public static ChatModelProvider resolveProvider(Settings settings) {
        if (StringUtils.isNotBlank(settings.openAiApiKey())) {
            return ChatModelProvider.OPENAI;
        }
        if (StringUtils.isNotBlank(settings.anthropicApiKey())) {
            return ChatModelProvider.ANTHROPIC;
        }
        if (StringUtils.isNotBlank(settings.geminiApiKey())) {
            return ChatModelProvider.GEMINI;
        }
        return ChatModelProvider.OLLAMA;
    }

    public static ChatModel create(Settings settings) {
        return switch (resolveProvider(settings)) {
            case OPENAI -> OpenAiChatModel.builder()
                    .apiKey(settings.openAiApiKey().strip())
                    .modelName(settings.openAiModel())
                    .temperature(0.0)
                    .build();
            case ANTHROPIC -> AnthropicChatModel.builder()
                    .apiKey(settings.anthropicApiKey().strip())
                    .modelName(settings.anthropicModel())
                    .temperature(0.0)
                    .build();
            case GEMINI -> GoogleAiGeminiChatModel.builder()
                    .apiKey(settings.geminiApiKey().strip())
                    .modelName(settings.geminiModel())
                    .temperature(0.0)
                    .build();
            case OLLAMA -> AgentFactory.ollamaChatModel(settings.ollamaBaseUrl(), settings.ollamaModel());
        };
    }

    public record Settings(String openAiApiKey, String openAiModel,
                           String anthropicApiKey, String anthropicModel,
                           String geminiApiKey, String geminiModel,
                           String ollamaBaseUrl, String ollamaModel) {
    }
}
