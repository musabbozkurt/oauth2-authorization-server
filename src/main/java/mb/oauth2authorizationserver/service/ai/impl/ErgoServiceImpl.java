package mb.oauth2authorizationserver.service.ai.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.service.ai.ErgoService;
import org.springframework.ai.bedrock.converse.BedrockProxyChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;

import java.util.List;

/**
 * The Bedrock model is looked up lazily so the application starts (and every other endpoint works)
 * when Bedrock is disabled or no AWS credentials are present.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ErgoServiceImpl implements ErgoService {

    private final ObjectProvider<BedrockProxyChatModel> chatModel;
    private final ObjectProvider<AwsCredentialsProvider> credentialsProvider;

    @Override
    public String chat(String message) {
        return chatClient().prompt().user(message).call().content();
    }

    @Override
    public Flux<String> stream(String message) {
        return chatClient().prompt().user(message).stream().content();
    }

    private ChatClient chatClient() {
        BedrockProxyChatModel model = chatModel.getIfAvailable();
        AwsCredentialsProvider credentials = credentialsProvider.getIfAvailable();
        if (model == null || credentials == null) {
            throw notAvailable("Amazon Bedrock is not configured");
        }
        try {
            credentials.resolveCredentials();
        } catch (SdkException e) {
            log.warn("Amazon Ergo is not available, AWS credentials could not be resolved: {}", e.getMessage());
            throw notAvailable("AWS credentials are missing or expired, run `aws login`");
        }
        return ChatClient.create(model);
    }

    private BaseException notAvailable(String reason) {
        return new BaseException(OAuth2AuthorizationServerServiceErrorCode.AMAZON_ERGO_NOT_AVAILABLE, "Amazon Ergo is not available: " + reason, List.of(reason));
    }
}
