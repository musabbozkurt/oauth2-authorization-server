package mb.oauth2authorizationserver.service.ai.impl;

import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.service.ai.ErgoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.agent.test.ScriptedChatModel;
import org.springframework.ai.bedrock.converse.BedrockChatOptions;
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.content.Content;
import org.springframework.ai.model.bedrock.converse.autoconfigure.BedrockConverseProxyChatAutoConfiguration;
import org.springframework.ai.model.tool.autoconfigure.ToolCallingAutoConfiguration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ErgoServiceImplTest {

    private static final AwsCredentialsProvider VALID_CREDENTIALS = StaticCredentialsProvider.create(AwsBasicCredentials.create("access-key", "secret-key"));
    private static final AwsCredentialsProvider MISSING_CREDENTIALS = () -> {
        throw SdkClientException.create("Unable to load credentials from any of the providers in the chain");
    };

    private final BedrockProxyChatModel chatModel = mock(BedrockProxyChatModel.class);

    @BeforeEach
    void setUp() {
        when(chatModel.getOptions()).thenReturn(BedrockChatOptions.builder().model("us.amazon.ergo-1.0").build());
    }

    @Test
    void chat_ShouldReturnErgoReply_WhenCredentialsResolve() {
        // Arrange
        ScriptedChatModel ergo = new ScriptedChatModel().reply("Java was first called Oak.");
        when(chatModel.call(any(Prompt.class))).thenAnswer(invocation -> ergo.call(invocation.<Prompt>getArgument(0)));

        // Act
        String reply = service(chatModel, VALID_CREDENTIALS).chat("Tell me a fun fact about Java");

        // Assertions
        assertThat(reply).isEqualTo("Java was first called Oak.");
        assertThat(ergo.lastPrompt().getInstructions()).singleElement()
                .isInstanceOf(UserMessage.class)
                .extracting(Content::getText)
                .isEqualTo("Tell me a fun fact about Java");
    }

    @Test
    void stream_ShouldStreamErgoReply_WhenCredentialsResolve() {
        // Arrange
        ScriptedChatModel ergo = new ScriptedChatModel().reply("Duke is Java's mascot.");
        when(chatModel.stream(any(Prompt.class))).thenAnswer(invocation -> ergo.stream(invocation.<Prompt>getArgument(0)));

        // Act
        Flux<String> reply = service(chatModel, VALID_CREDENTIALS).stream("Who is Duke?");

        // Assertions
        assertThat(reply).isNotNull();
        Mono<List<String>> collectList = reply.collectList();
        assertThat(collectList).isNotNull();
        List<String> block = collectList.block();
        assertThat(block).isNotNull();
        assertThat(String.join("", block)).isEqualTo("Duke is Java's mascot.");
        assertThat(ergo.lastPrompt().getContents()).isEqualTo("Who is Duke?");
    }

    @Test
    void chat_ShouldThrowServiceUnavailable_WhenCredentialsAreMissing() {
        // Arrange
        ErgoService service = service(chatModel, MISSING_CREDENTIALS);

        // Act
        // Assertions
        assertNotAvailable(() -> service.chat("Hi"), "AWS credentials are missing or expired");
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void stream_ShouldThrowServiceUnavailableBeforeStreaming_WhenCredentialsAreMissing() {
        // Arrange
        ErgoService service = service(chatModel, MISSING_CREDENTIALS);

        // Act
        // Assertions
        assertNotAvailable(() -> service.stream("Hi"), "AWS credentials are missing or expired");
        verify(chatModel, never()).stream(any(Prompt.class));
    }

    @Test
    void chat_ShouldThrowServiceUnavailable_WhenBedrockIsNotConfigured() {
        // Arrange
        ErgoService service = service(null, null);

        // Act
        // Assertions
        assertNotAvailable(() -> service.chat("Hi"), "Amazon Bedrock is not configured");
    }

    @Test
    void stream_ShouldThrowServiceUnavailable_WhenBedrockIsNotConfigured() {
        // Arrange
        ErgoService service = service(null, null);

        // Act
        // Assertions
        assertNotAvailable(() -> service.stream("Hi"), "Amazon Bedrock is not configured");
    }

    @Test
    void chat_ShouldThrowServiceUnavailable_WhenAppStartsWithBedrockAutoConfigurationAndNoCredentials(@TempDir Path awsDir) throws IOException {
        // Arrange
        Path emptyCredentials = Files.createFile(awsDir.resolve("credentials"));
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ToolCallingAutoConfiguration.class, BedrockConverseProxyChatAutoConfiguration.class))
                .withBean(ErgoServiceImpl.class)
                .withPropertyValues(
                        "spring.ai.bedrock.aws.region=us-east-2",
                        "spring.ai.bedrock.converse.chat.model=us.amazon.ergo-1.0",
                        "spring.ai.bedrock.aws.profile.name=ergo-missing",
                        "spring.ai.bedrock.aws.profile.credentials-path=" + emptyCredentials);

        // Act
        // Assertions
        runner.run(context -> {
            assertThat(context).hasNotFailed().hasSingleBean(BedrockProxyChatModel.class);
            assertNotAvailable(() -> context.getBean(ErgoService.class).chat("Hi"), "AWS credentials are missing or expired");
        });
    }

    @SuppressWarnings("unchecked")
    private ErgoService service(BedrockProxyChatModel chatModel, AwsCredentialsProvider credentials) {
        ObjectProvider<BedrockProxyChatModel> chatModelProvider = mock(ObjectProvider.class);
        ObjectProvider<AwsCredentialsProvider> credentialsProvider = mock(ObjectProvider.class);
        when(chatModelProvider.getIfAvailable()).thenReturn(chatModel);
        when(credentialsProvider.getIfAvailable()).thenReturn(credentials);
        return new ErgoServiceImpl(chatModelProvider, credentialsProvider);
    }

    private void assertNotAvailable(Runnable call, String reason) {
        assertThatThrownBy(call::run)
                .isInstanceOfSatisfying(BaseException.class, e -> assertThat(e.getErrorCode()).isEqualTo(OAuth2AuthorizationServerServiceErrorCode.AMAZON_ERGO_NOT_AVAILABLE))
                .hasMessageContaining(reason);
    }
}
