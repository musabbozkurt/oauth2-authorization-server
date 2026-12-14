package mb.oauth2authorizationserver.api.controller.ai;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.service.ai.ErgoService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * Amazon Ergo on Amazon Bedrock. Returns 503 when AWS credentials are not present.
 * References:
 * <p>
 * - [Amazon Bedrock](<a href="https://docs.spring.io/spring-ai/reference/api/bedrock.html">...</a>)
 * <p>
 * - [Amazon Ergo](<a href="https://www.aboutamazon.com/amazon-ergo">...</a>)
 * <p>
 * - [Amazon Ergo + Spring AI](<a href="https://www.youtube.com/watch?v=S3zLNSg8vb0">...</a>)
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/ergo")
public class ErgoController {

    private static final String DEFAULT_MESSAGE = "Tell me a fun fact about Java";

    private final ErgoService ergoService;

    @GetMapping("/chat")
    public String chat(@RequestParam(defaultValue = DEFAULT_MESSAGE) String message) {
        return ergoService.chat(message);
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> stream(@RequestParam(defaultValue = DEFAULT_MESSAGE) String message) {
        return ergoService.stream(message);
    }
}
