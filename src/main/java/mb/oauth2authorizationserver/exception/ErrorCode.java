package mb.oauth2authorizationserver.exception;

import org.springframework.http.HttpStatus;
import tools.jackson.databind.annotation.JsonDeserialize;

@JsonDeserialize(as = OAuth2AuthorizationServerServiceErrorCode.class)
public interface ErrorCode {

    HttpStatus getHttpStatus();

    String getCode();
}
