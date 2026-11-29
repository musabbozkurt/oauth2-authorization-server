package mb.oauth2authorizationserver.api.controller.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.session.EventFilter;
import org.springframework.ai.session.SessionEvent;
import org.springframework.ai.session.SessionService;
import org.springframework.ai.session.advisor.SessionAdvisors;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class ShortTermMemoryController {

    private static final int MAX_MESSAGES = 10;

    private final ChatClient chatClient;
    private final SessionService sessionService;

    public ShortTermMemoryController(ChatClient.Builder builder, SessionService sessionService) {
        this.chatClient = builder
                .defaultAdvisors(SessionAdvisors.builder(sessionService)
                        .memory(memory -> memory.eventFilter(EventFilter.lastN(MAX_MESSAGES)))
                        .build())
                .build();
        this.sessionService = sessionService;
    }

    @GetMapping("/short-term")
    public String memory(@RequestParam String prompt, @RequestParam(defaultValue = "default") String conversationId) {
        return chatClient.prompt()
                .user(prompt)
                .advisors(SessionAdvisors.session(conversationId))
                .call()
                .content();
    }

    @GetMapping("/history")
    public List<Message> history(@RequestParam(defaultValue = "default") String conversationId) {
        return recentMessages(conversationId);
    }

    @GetMapping("/short-history")
    public List<String> shortHistory(@RequestParam(defaultValue = "default") String conversationId) {
        return recentMessages(conversationId).stream()
                .map(m -> m.getMessageType() + ": " + m.getText())
                .toList();
    }

    @GetMapping("/clear")
    public void clear(@RequestParam(defaultValue = "default") String conversationId) {
        sessionService.delete(conversationId);
    }

    private List<Message> recentMessages(String conversationId) {
        if (sessionService.findById(conversationId) == null) {
            return List.of();
        }
        return sessionService.getEvents(conversationId, EventFilter.lastN(MAX_MESSAGES)).stream()
                .filter(SessionEvent::hasMessage)
                .map(SessionEvent::getMessage)
                .toList();
    }
}
