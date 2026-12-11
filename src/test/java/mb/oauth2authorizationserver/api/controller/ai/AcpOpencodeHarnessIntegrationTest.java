package mb.oauth2authorizationserver.api.controller.ai;

import mb.oauth2authorizationserver.config.LgtmStackTestConfiguration;
import mb.oauth2authorizationserver.config.RedisTestConfiguration;
import mb.oauth2authorizationserver.config.TestSecurityConfig;
import org.junit.jupiter.api.Disabled;
import org.springframework.boot.test.context.SpringBootTest;

@Disabled("For local testing only")
@SpringBootTest(
        properties = "spring.ai.acp.harness.runtime=opencode",
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {TestSecurityConfig.class, RedisTestConfiguration.class, LgtmStackTestConfiguration.class}
)
class AcpOpencodeHarnessIntegrationTest extends AbstractAcpHarnessIntegrationTest {

    @Override
    String expectedRuntimeId() {
        return "opencode";
    }
}
