package mb.oauth2authorizationserver.api.controller.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.session.CreateSessionRequest;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.Session;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Conversation memory endpoints backed by the Spring AI Session API
 * ({@link SessionService}), the replacement for the deprecated ChatMemory API.
 * Conversations are kept in the configured {@link SessionService} repository.
 */
@RestController
@RequestMapping("/api/redis")
public class RedisChatMemoryController {

    private static final String CONVERSATION_ID = "conversationId";
    private static final String SOURCE_KEY = "source";
    private static final String SOURCE_VALUE = "redis-chat-controller";
    private static final int MAX_MESSAGES = 20;

    private final ChatClient chatClient;
    private final SessionService sessionService;

    public RedisChatMemoryController(OpenAiChatModel chatModel, SessionService sessionService) {
        this.sessionService = sessionService;
        this.chatClient = ChatClient.builder(chatModel)
                .defaultAdvisors(SessionAdvisors.builder(sessionService)
                        .memory(memory -> memory.eventFilter(EventFilter.lastN(MAX_MESSAGES)))
                        .build())
                .build();
    }

    /**
     * Chat with conversation memory.
     */
    @PostMapping("/chat/{conversationId}")
    public Map<String, Object> chat(@PathVariable String conversationId, @RequestBody ChatRequest request) {
        sessionService.findOrCreate(CreateSessionRequest.builder()
                .id(conversationId)
                .metadata(SOURCE_KEY, SOURCE_VALUE)
                .build());

        String response = chatClient.prompt()
                .user(request.message())
                .advisors(SessionAdvisors.session(conversationId))
                .call()
                .content();

        return Map.of(CONVERSATION_ID, conversationId, "response", Objects.requireNonNullElse(response, "No response from chat API"));
    }

    /**
     * Get conversation history for a specific conversation.
     */
    @GetMapping("/history/{conversationId}")
    public Map<String, Object> getHistory(@PathVariable String conversationId) {
        List<SessionEvent> events = sessionService.findById(conversationId) == null ? List.of() : sessionService.getEvents(conversationId);
        List<Map<String, String>> history = (events).stream()
                .filter(SessionEvent::hasMessage)
                .map(SessionEvent::getMessage)
                .map(msg -> Map.of("type", msg.getMessageType().name(), "content", Objects.requireNonNullElse(msg.getText(), "")))
                .toList();

        return Map.of(CONVERSATION_ID, conversationId, "messageCount", history.size(), "messages", history);
    }

    /**
     * List all conversation IDs created through this controller.
     */
    @GetMapping("/conversations")
    public Map<String, Object> listConversations() {
        List<String> conversationIds = sessionService.findByMetadata(SOURCE_KEY, SOURCE_VALUE).stream()
                .map(Session::id)
                .toList();

        return Map.of("count", conversationIds.size(), "conversationIds", conversationIds);
    }

    /**
     * Delete a conversation.
     */
    @DeleteMapping("/history/{conversationId}")
    public Map<String, Object> deleteHistory(@PathVariable String conversationId) {
        sessionService.delete(conversationId);
        return Map.of(CONVERSATION_ID, conversationId, "deleted", true);
    }

    public record ChatRequest(String message) {
    }
}
