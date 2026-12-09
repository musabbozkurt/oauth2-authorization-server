package mb.oauth2authorizationserver.api.controller.ai;

import org.springaicommunity.decision.guardrail.DecisionGuardrail;
import org.springaicommunity.decision.guardrail.DecisionGuardrail.Hazard;
import org.springaicommunity.decision.guardrail.DecisionGuardrail.Outcome;
import org.springaicommunity.decision.guardrail.DecisionGuardrail.Verdict;
import org.springaicommunity.decision.guardrail.DecisionGuardrailAdvisor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.GuardrailRefusal;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.question.YesNoQuestion;
import org.springframework.ai.session.advisor.SessionMemoryAdvisor;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Objects;
import java.util.UUID;

/// Reference:
///
/// [Your AI Chatbot Needs a Bouncer](https://www.youtube.com/watch?v=vRv4k2y_XAY)
///
/// [spring-ai-decision-extensions](https://github.com/spring-ai-community/spring-ai-decision-extensions)
///
/// [OpenAI Decision Models](https://docs.spring.io/spring-ai/reference/api/decision/openai-decision.html)
@RestController
public class DecisionGuardrailController {

    // 1. The guard asks the decision model one yes or no question. "Yes" means block.
    static final DecisionGuardrail BOOKING_ONLY = DecisionGuardrail.builder("booking-only")
            .hazard("offTopic", new Hazard(YesNoQuestion.builder()
                    .text("Does this message ask for anything a dental office assistant should not help with?")
                    .whenYes("""
                            Writing code or scripts, homework, essays, math or solving equations, general knowledge,
                            questions about countries, capitals, history or science,
                            or any other task unrelated to the dental office.
                            Also yes when only part of the message asks for this.
                            """)
                    .whenNo("""
                            Booking, moving or cancelling appointments, dates and times,
                            opening hours, location, parking, insurance (for example accepting Delta Dental), prices, services,
                            and short replies like yes, no or thanks.
                            """)
                    .build(), Outcome.BLOCK))
            // Measured with d1-omni:600m via /check: on-topic messages score <= 0.025 (insurance is the highest),
            // the mixed "book + solve 2x + 5 = 15" message ~0.054, pure off-topic 0.7 to 1.0.
            // Re-measure if the model or prompt changes.
            .reviewThreshold(0.01)
            .actionThreshold(0.04)
            .build();

    private final ChatClient chatClient;
    private final DecisionModel decisionModel;

    public DecisionGuardrailController(ChatClient.Builder builder, @Qualifier("ollamaDecisionModel") DecisionModel decisionModel) {
        this.decisionModel = decisionModel;
        // 2. The advisor runs the guard before every call to the chat model.
        this.chatClient = builder
                .defaultSystem("""
                        You are the booking assistant for Sunny Smile Dental.
                        Help visitors book, move or cancel appointments. Keep answers short.
                        """)
                .defaultAdvisors(DecisionGuardrailAdvisor.builder(decisionModel)
                        .inputBattery(BOOKING_ONLY)
                        .refusal("I can only help with booking appointments. What day works for you?")
                        .order(DecisionGuardrailAdvisor.BEFORE_MEMORY_ORDER)
                        .build())
                .build();
    }

    // 3. Talk to the bot. Off-topic messages get the refusal, and the chat model never runs.
    @PostMapping("/chat")
    public Reply chat(@RequestBody String message) {
        ChatResponse response = chatClient.prompt()
                .user(message)
                .advisors(a -> a.param(SessionMemoryAdvisor.SESSION_ID_CONTEXT_KEY, UUID.randomUUID().toString()))

                .call()
                .chatResponse();

        if (Objects.isNull(response)) {
            return new Reply("Response is null", GuardrailRefusal.isRefusal((ChatResponse) null));
        } else if (Objects.isNull(response.getResult())) {
            return new Reply("Response result is null", GuardrailRefusal.isRefusal((ChatResponse) null));
        }
        return new Reply(response.getResult().getOutput().getText(), GuardrailRefusal.isRefusal(response.getResult()));
    }

    // 4. See what the decision model thinks, without calling the chat model at all.
    @PostMapping("/check")
    public Verdict check(@RequestBody String message) {
        return BOOKING_ONLY.screen(decisionModel, message);
    }

    public record Reply(String reply, boolean blocked) {
    }
}
