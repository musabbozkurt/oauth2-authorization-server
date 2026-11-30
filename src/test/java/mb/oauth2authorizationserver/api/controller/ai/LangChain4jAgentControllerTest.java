package mb.oauth2authorizationserver.api.controller.ai;

import mb.oauth2authorizationserver.service.ai.impl.AssistantAgent;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LangChain4jAgentControllerTest {

    private final AssistantAgent agent = mock(AssistantAgent.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new LangChain4jAgentController(agent)).build();

    @Test
    void chat_ShouldReturnAgentAnswer_WhenPromptIsProvided() throws Exception {
        // Arrange
        when(agent.chat("c1", "Weather in Istanbul?")).thenReturn("Sunny, 24°C");

        // Act
        // Assertions
        mockMvc.perform(get("/langchain4j/agent/chat").param("prompt", "Weather in Istanbul?").param("conversationId", "c1"))
                .andExpect(status().isOk())
                .andExpect(content().string("Sunny, 24°C"));
    }

    @Test
    void chat_ShouldUseDefaultConversationId_WhenNotProvided() throws Exception {
        // Arrange
        when(agent.chat("default", "hi")).thenReturn("hello");

        // Act
        mockMvc.perform(get("/langchain4j/agent/chat").param("prompt", "hi")).andExpect(status().isOk());

        // Assertions
        verify(agent).chat("default", "hi");
    }

    @Test
    void chat_ShouldReturnBadRequest_WhenPromptIsMissing() throws Exception {
        // Arrange
        // Act
        // Assertions
        mockMvc.perform(get("/langchain4j/agent/chat")).andExpect(status().isBadRequest());
    }
}
