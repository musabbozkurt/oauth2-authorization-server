package mb.oauth2authorizationserver.service.mfa;

import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.model.enums.FactorType;

/**
 * Delivers a one-time code to the user. Replace {@link LoggingOtpSender} with a real SMS or email sender by
 * providing your own bean.
 */
public interface OtpSender {

    void send(SecurityUser user, FactorType factor, String code);
}
