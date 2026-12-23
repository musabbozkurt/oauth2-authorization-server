package mb.oauth2authorizationserver.config;

import mb.oauth2authorizationserver.service.mfa.OtpSender;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Replaces OTP delivery in tests so the code of "username:FACTOR" can be read back.
 */
@TestConfiguration(proxyBeanMethods = false)
public class MfaCodeCaptureTestConfiguration {

    public static final Map<String, String> CODES = new ConcurrentHashMap<>();

    @Bean
    @Primary
    OtpSender capturingOtpSender() {
        return (user, factor, code) -> CODES.put(user.getUsername() + ":" + factor, code);
    }
}
