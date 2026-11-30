package mb.oauth2authorizationserver.config.ai.factory;

import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import mb.oauth2authorizationserver.config.ai.factory.ChatModelFactory.Settings;
import mb.oauth2authorizationserver.model.enums.ChatModelProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class ChatModelFactoryTest {

    private static Settings settings(String openAi, String anthropic, String gemini) {
        return new Settings(openAi, "gpt-4o-mini", anthropic, "claude-haiku-4-5", gemini, "gemini-2.5-flash", "http://localhost:11434", "qwen3:0.6b");
    }

    @ParameterizedTest
    @CsvSource(value = {
            "oa, an, ge, OPENAI",
            "'', an, ge, ANTHROPIC",
            "'  ', '  ', ge, GEMINI",
            "'', '', '', OLLAMA",
            "NULL, NULL, NULL, OLLAMA"
    }, nullValues = "NULL")
    void resolveProvider_ShouldPickFirstAvailableKey_WhenKeysAreSetOrBlank(String openAi, String anthropic, String gemini, ChatModelProvider expected) {
        // Arrange
        var settings = settings(openAi, anthropic, gemini);

        // Act
        ChatModelProvider provider = ChatModelFactory.resolveProvider(settings);

        // Assertions
        assertThat(provider).isEqualTo(expected);
    }

    @Test
    void create_ShouldReturnOpenAiModel_WhenOpenAiKeyIsPresent() {
        assertThat(ChatModelFactory.create(settings("key", "", ""))).isInstanceOf(OpenAiChatModel.class);
    }

    @Test
    void create_ShouldReturnAnthropicModel_WhenOnlyAnthropicKeyIsPresent() {
        assertThat(ChatModelFactory.create(settings("", "key", ""))).isInstanceOf(AnthropicChatModel.class);
    }

    @Test
    void create_ShouldReturnGeminiModel_WhenOnlyGeminiKeyIsPresent() {
        assertThat(ChatModelFactory.create(settings("", "", "key"))).isInstanceOf(GoogleAiGeminiChatModel.class);
    }

    @Test
    void create_ShouldFallBackToOllama_WhenNoKeyIsPresent() {
        assertThat(ChatModelFactory.create(settings("", "", ""))).isInstanceOf(OllamaChatModel.class);
    }
}
