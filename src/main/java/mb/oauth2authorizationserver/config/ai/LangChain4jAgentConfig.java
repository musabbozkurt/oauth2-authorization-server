package mb.oauth2authorizationserver.config.ai;

import dev.langchain4j.model.chat.ChatModel;
import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.config.ai.factory.AgentFactory;
import mb.oauth2authorizationserver.config.ai.factory.ChatModelFactory;
import mb.oauth2authorizationserver.service.ai.impl.AgentTools;
import mb.oauth2authorizationserver.service.ai.impl.AssistantAgent;
import mb.oauth2authorizationserver.service.ai.impl.WeatherTool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Slf4j
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "langchain4j.agent.enabled", havingValue = "true")
public class LangChain4jAgentConfig {

    @Bean
    ChatModelFactory.Settings langChain4jSettings(@Value("${langchain4j.agent.openai.api-key:${OPENAI_API_KEY:}}") String openAiApiKey,
                                                  @Value("${langchain4j.agent.openai.model:gpt-4o-mini}") String openAiModel,
                                                  @Value("${langchain4j.agent.anthropic.api-key:${ANTHROPIC_API_KEY:}}") String anthropicApiKey,
                                                  @Value("${langchain4j.agent.anthropic.model:claude-haiku-4-5}") String anthropicModel,
                                                  @Value("${langchain4j.agent.gemini.api-key:${GEMINI_API_KEY:}}") String geminiApiKey,
                                                  @Value("${langchain4j.agent.gemini.model:gemini-2.5-flash}") String geminiModel,
                                                  @Value("${langchain4j.agent.ollama.base-url:http://localhost:11434}") String ollamaBaseUrl,
                                                  @Value("${langchain4j.agent.ollama.model:qwen3:0.6b}") String ollamaModel) {
        return new ChatModelFactory.Settings(openAiApiKey, openAiModel, anthropicApiKey, anthropicModel, geminiApiKey, geminiModel, ollamaBaseUrl, ollamaModel);
    }

    @Bean
    ChatModel langChain4jChatModel(ChatModelFactory.Settings settings) {
        log.info("LangChain4j agent provider: {}", ChatModelFactory.resolveProvider(settings));
        return ChatModelFactory.create(settings);
    }

    @Bean
    AssistantAgent assistantAgent(ChatModel langChain4jChatModel) {
        return AgentFactory.create(langChain4jChatModel, new AgentTools(), new WeatherTool());
    }
}
