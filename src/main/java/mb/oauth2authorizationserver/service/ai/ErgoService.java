package mb.oauth2authorizationserver.service.ai;

import reactor.core.publisher.Flux;

/**
 * Chats with Amazon Ergo on Amazon Bedrock. Every call first checks that Bedrock is configured and that
 * AWS credentials can be resolved, and fails fast with a 503 otherwise.
 */
public interface ErgoService {

    String chat(String message);

    Flux<String> stream(String message);
}
