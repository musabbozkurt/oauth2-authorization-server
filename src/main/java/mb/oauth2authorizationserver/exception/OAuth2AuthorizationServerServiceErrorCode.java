package mb.oauth2authorizationserver.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.io.Serializable;

@Getter
public enum OAuth2AuthorizationServerServiceErrorCode implements Serializable, ErrorCode {

    UNEXPECTED_ERROR(HttpStatus.BAD_REQUEST),
    UNKNOWN_ERROR(HttpStatus.BAD_REQUEST),
    INVALID_VALUE(HttpStatus.BAD_REQUEST),
    USER_NOT_FOUND(HttpStatus.NOT_FOUND),
    COMMITTEE_TOPIC_NOT_FOUND(HttpStatus.NOT_FOUND),
    AMAZON_ERGO_NOT_AVAILABLE(HttpStatus.SERVICE_UNAVAILABLE),
    BAD_CREDENTIALS(HttpStatus.FORBIDDEN),
    ACCESS_DENIED(HttpStatus.FORBIDDEN),
    TOKEN_EXPIRED(HttpStatus.FORBIDDEN),
    EMPTY_OR_NULL_COLLECTION(HttpStatus.BAD_REQUEST),
    CAN_NOT_BE_ENCODED(HttpStatus.BAD_REQUEST),
    CAN_NOT_BE_DECODED(HttpStatus.BAD_REQUEST),

    // Approval flows
    APPROVAL_NOT_FOUND(HttpStatus.NOT_FOUND),
    FLOW_TYPE_NOT_FOUND(HttpStatus.NOT_FOUND),
    APPROVAL_STATE_CONFLICT(HttpStatus.CONFLICT),
    APPROVAL_EXPIRED(HttpStatus.CONFLICT),
    APPROVAL_SELF_DECISION(HttpStatus.FORBIDDEN),
    APPROVAL_INTEGRITY_FAILED(HttpStatus.CONFLICT),

    // MFA flow
    MFA_NOT_REQUIRED(HttpStatus.BAD_REQUEST),
    MFA_FACTOR_NOT_ALLOWED(HttpStatus.BAD_REQUEST),
    MFA_CODE_INVALID(HttpStatus.UNAUTHORIZED),
    MFA_CODE_EXPIRED(HttpStatus.UNAUTHORIZED),
    MFA_TOO_MANY_ATTEMPTS(HttpStatus.TOO_MANY_REQUESTS),
    MFA_RESEND_TOO_SOON(HttpStatus.TOO_MANY_REQUESTS),
    MFA_CHALLENGE_INVALID(HttpStatus.UNAUTHORIZED),
    MFA_TICKET_INVALID(HttpStatus.UNAUTHORIZED);

    private final HttpStatus httpStatus;

    private String message;

    OAuth2AuthorizationServerServiceErrorCode(HttpStatus httpStatus) {
        this.httpStatus = httpStatus;
    }

    @Override
    public String getCode() {
        return this.name();
    }
}
