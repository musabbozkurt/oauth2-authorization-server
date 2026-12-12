package mb.oauth2authorizationserver.config.ai;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.google.genai.Client;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Scope;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

@Configuration
public class OpenAIConfig {

    /**
     * PRIMARY builder used by any controller that injects ChatClient.Builder
     * (e.g., SafeGuardrailChatController). This causes ChatClientAutoConfiguration
     * to back off, avoiding the "4 ChatModel beans found" conflict.
     * <p>
     * It must stay unconditional: {@code @ConditionalOnBean} in a user configuration is
     * evaluated before the model auto-configurations register their beans, so the
     * condition would never match and the auto-configured builder would win.
     */
    @Bean
    @Primary
    @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
    public ChatClient.Builder chatClientBuilder(OpenAiChatModel chatModel) {
        return ChatClient.builder(chatModel);
    }

    @Bean
    @ConditionalOnBean(OpenAiChatModel.class)
    public ChatClient openAIChatClient(OpenAiChatModel chatModel) {
        return ChatClient.create(chatModel);
    }

    @Bean
    @ConditionalOnBean(OllamaChatModel.class)
    public ChatClient ollamaChatClient(OllamaChatModel chatModel) {
        return ChatClient.create(chatModel);
    }

    @Bean
    @ConditionalOnBean(OpenAiChatModel.class)
    public ChatClient gemma3ChatClient(OpenAiChatModel chatModel) {
        return ChatClient.create(chatModel);
    }

    @Bean
    @ConditionalOnBean({OpenAiChatModel.class, VectorStore.class})
    public ChatClient vectorStoreChatClient(OpenAiChatModel chatModel, VectorStore vectorStore) {
        return ChatClient.builder(chatModel)
                .defaultAdvisors(QuestionAnswerAdvisor.builder(vectorStore).build())
                .build();
    }

    @Bean
    @ConditionalOnBean(GoogleGenAiChatModel.class)
    public ChatClient googleGenAiChatClient(GoogleGenAiChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }

    @Bean
    @ConditionalOnBean(AnthropicChatModel.class)
    public ChatClient anthropicChatClient(AnthropicChatModel chatModel) {
        return ChatClient.builder(chatModel).build();
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(AnthropicChatModel.class)
    public AnthropicClient anthropicClient(@Value("${spring.ai.anthropic.api-key}") String apiKey) {
        return AnthropicOkHttpClient.builder().apiKey(apiKey).build();
    }

    @Bean
    @Primary
    @ConditionalOnMissingBean(EmbeddingModel.class)
    public EmbeddingModel embeddingModel(ObjectProvider<OllamaApi> ollamaApi) {
        return OllamaEmbeddingModel.builder()
                .ollamaApi(ollamaApi.getIfAvailable(() -> OllamaApi.builder().build()))
                .build();
    }

    /*
     * Needed a longer timeout for the Anthropic Skills API demos
     */
    @Bean
    public RestClient.Builder restClientBuilder() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(30_000);  // 30 seconds
        factory.setReadTimeout(600_000);    // 10 minutes
        return RestClient.builder().requestFactory(factory);
    }

    @Bean
    public GoogleGenAiChatModel googleGenAiChatModel(@Value("${spring.ai.google.genai.api-key}") String apiKey) {
        return GoogleGenAiChatModel.builder()
                .genAiClient(Client.builder().apiKey(apiKey).build())
                .options(GoogleGenAiChatOptions.builder().model("gemini-2.0-flash").build())
                .build();
    }

    @Bean
    @ConditionalOnMissingBean
    public OpenAIClient openAIClient(@Value("${spring.ai.openai.api-key}") String apiKey) {
        return OpenAIOkHttpClient.builder().apiKey(apiKey).build();
    }
}
