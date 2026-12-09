package mb.oauth2authorizationserver.api.controller.ai;

import mb.oauth2authorizationserver.config.LgtmStackTestConfiguration;
import mb.oauth2authorizationserver.config.RedisTestConfiguration;
import mb.oauth2authorizationserver.config.TestSecurityConfig;
import org.junit.jupiter.api.Disabled;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@Disabled("For local testing only")
@SpringBootTest(
        properties = "spring.ai.acp.harness.runtime=qwen-code",
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        classes = {TestSecurityConfig.class, RedisTestConfiguration.class, LgtmStackTestConfiguration.class}
)
class AcpRegistryHarnessIntegrationTest extends AbstractAcpHarnessIntegrationTest {

    // qwen-code only authenticates through the OPENAI_* variables, which the registry adapter does not derive.
    @DynamicPropertySource
    static void qwenCodeEnv(DynamicPropertyRegistry registry) {
        registry.add("spring.ai.acp.harness.runtimes.qwen-code.env.OPENAI_API_KEY", () -> "ollama");
        registry.add("spring.ai.acp.harness.runtimes.qwen-code.env.OPENAI_BASE_URL", AbstractAcpHarnessIntegrationTest::ollamaOpenAiEndpoint);
        registry.add("spring.ai.acp.harness.runtimes.qwen-code.env.OPENAI_MODEL", () -> "llama3.2:1b");
    }

    @Override
    String expectedRuntimeId() {
        return "qwen-code";
    }
}
