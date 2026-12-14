package mb.oauth2authorizationserver.api.controller.ai;

import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.exception.RestResponseExceptionHandler;
import mb.oauth2authorizationserver.service.ai.ErgoService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ErgoControllerTest {

    private static final String DEFAULT_MESSAGE = "Tell me a fun fact about Java";

    private final ErgoService ergoService = mock(ErgoService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ErgoController(ergoService))
            .setControllerAdvice(new RestResponseExceptionHandler())
            .build();

    @Test
    void chat_ShouldReturnErgoReply_WhenMessageIsGiven() throws Exception {
        // Arrange
        when(ergoService.chat("What is a record?")).thenReturn("A record is an immutable data carrier.");

        // Act
        // Assertions
        mockMvc.perform(get("/api/ergo/chat").param("message", "What is a record?"))
                .andExpect(status().isOk())
                .andExpect(content().string("A record is an immutable data carrier."));
    }

    @Test
    void chat_ShouldUseDefaultMessage_WhenMessageIsMissing() throws Exception {
        // Arrange
        when(ergoService.chat(DEFAULT_MESSAGE)).thenReturn("Java was first called Oak.");

        // Act
        // Assertions
        mockMvc.perform(get("/api/ergo/chat"))
                .andExpect(status().isOk())
                .andExpect(content().string("Java was first called Oak."));
        verify(ergoService).chat(DEFAULT_MESSAGE);
    }

    @Test
    void chat_ShouldReturnServiceUnavailable_WhenErgoIsNotAvailable() throws Exception {
        // Arrange
        when(ergoService.chat(DEFAULT_MESSAGE)).thenThrow(notAvailable());

        // Act
        // Assertions
        mockMvc.perform(get("/api/ergo/chat"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.errorCode").value(OAuth2AuthorizationServerServiceErrorCode.AMAZON_ERGO_NOT_AVAILABLE.getCode()));
    }

    @Test
    void stream_ShouldStreamErgoReplyAsServerSentEvents_WhenMessageIsGiven() throws Exception {
        // Arrange
        when(ergoService.stream("Hi")).thenReturn(Flux.just("Hello", " there"));

        // Act
        MvcResult result = mockMvc.perform(get("/api/ergo/stream").param("message", "Hi").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();

        // Assertions
        mockMvc.perform(asyncDispatch(result))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andExpect(content().string("data: Hello\n\ndata:  there\n\n"));
    }

    @Test
    void stream_ShouldUseDefaultMessage_WhenMessageIsMissing() throws Exception {
        // Arrange
        when(ergoService.stream(DEFAULT_MESSAGE)).thenReturn(Flux.just("Oak"));

        // Act
        MvcResult result = mockMvc.perform(get("/api/ergo/stream").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();

        // Assertions
        mockMvc.perform(asyncDispatch(result)).andExpect(status().isOk());
        verify(ergoService).stream(DEFAULT_MESSAGE);
    }

    @Test
    void stream_ShouldReturnServiceUnavailable_WhenErgoIsNotAvailable() throws Exception {
        // Arrange
        when(ergoService.stream(DEFAULT_MESSAGE)).thenThrow(notAvailable());

        // Act
        // Assertions
        mockMvc.perform(get("/api/ergo/stream").accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncNotStarted())
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.errorCode").value(OAuth2AuthorizationServerServiceErrorCode.AMAZON_ERGO_NOT_AVAILABLE.getCode()));
    }

    private BaseException notAvailable() {
        return new BaseException(OAuth2AuthorizationServerServiceErrorCode.AMAZON_ERGO_NOT_AVAILABLE, "Amazon Ergo is not available", List.of("no credentials"));
    }
}
