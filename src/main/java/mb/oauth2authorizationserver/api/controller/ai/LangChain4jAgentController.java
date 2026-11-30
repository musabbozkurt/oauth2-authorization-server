package mb.oauth2authorizationserver.api.controller.ai;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.service.ai.impl.AssistantAgent;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/langchain4j/agent")
@ConditionalOnBean(AssistantAgent.class)
public class LangChain4jAgentController {

    private final AssistantAgent assistantAgent;

    @GetMapping("/chat")
    public String chat(@RequestParam String prompt, @RequestParam(defaultValue = "default") String conversationId) {
        return assistantAgent.chat(conversationId, prompt);
    }
}
