package mb.oauth2authorizationserver.service.ai.impl;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;

/**
 * LangChain4j AI service: the agent the controller talks to.
 * LangChain4j generates the implementation at runtime and wires in the chat model, tools and memory.
 */
public interface AssistantAgent {

    /**
     * Sends a message to the agent.
     *
     * @param conversationId identifies the conversation; each id has its own chat memory
     * @param message        the user's message
     * @return the agent's answer, after calling any tools it needed
     */
    @SystemMessage("You are a concise assistant. Use the provided tools for arithmetic and for weather questions instead of answering yourself.")
    String chat(@MemoryId String conversationId, @UserMessage String message);
}
