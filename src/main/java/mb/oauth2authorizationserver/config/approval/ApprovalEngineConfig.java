package mb.oauth2authorizationserver.config.approval;

import com.embabel.agent.spi.support.springai.SpringAiLlmService;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wiring for the Embabel engine of the approval flows. Embabel needs at least one {@code LlmService} bean to start,
 * so the application's existing OpenAI chat model is exposed to it.
 */
@Configuration
public class ApprovalEngineConfig {

    @Bean
    SpringAiLlmService approvalEmbabelLlmService(OpenAiChatModel chatModel) {
        return new SpringAiLlmService("openai-chat", "openai", chatModel);
    }
}
