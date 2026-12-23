package mb.oauth2authorizationserver.model.enums;

/**
 * A way to prove who the user is after the password. A new factor (for example TOTP) is one more value here.
 */
public enum FactorType {

    SMS_OTP,
    EMAIL_OTP
}
