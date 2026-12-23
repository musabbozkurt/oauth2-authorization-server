package mb.oauth2authorizationserver.service.mfa;

import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.model.enums.FactorType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Default sender: logs that a code was sent. The code itself is only logged when {@code mfa.log-codes=true},
 * which is meant for local development. A real sender bean can be marked {@code @Primary}.
 */
@Slf4j
@Component
public class LoggingOtpSender implements OtpSender {

    private final boolean logCodes;

    public LoggingOtpSender(@Value("${mfa.log-codes:true}") boolean logCodes) {
        this.logCodes = logCodes;
    }

    @Override
    public void send(SecurityUser user, FactorType factor, String code) {
        log.info("MFA code sent. user: {}, factor: {}{}", user.getUsername(), factor, logCodes ? ", code: " + code : "");
    }
}
