package mb.oauth2authorizationserver.exception;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@ControllerAdvice
public class RestResponseExceptionHandler {

    @ResponseBody
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFound(NoResourceFoundException ex) {
        log.debug("Static resource not found: {}", ex.getMessage());
        return new ResponseEntity<>(new LocalizedExceptionResponse(OAuth2AuthorizationServerServiceErrorCode.UNEXPECTED_ERROR.getCode(), ex.getMessage()), HttpStatus.NOT_FOUND);
    }

    @ResponseBody
    @ExceptionHandler(BaseException.class)
    public ResponseEntity<ErrorResponse> handleBaseException(BaseException ex) {
        log.error("BaseException occurred: {}", ex.getErrorCode(), ex);
        // An explicit JSON content type keeps the error status even for clients that only accept text/event-stream
        return ResponseEntity.status(ex.getErrorCode().getHttpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(new LocalizedExceptionResponse(ex.getErrorCode().getCode(), ex.getMessage(), ex.getParams()));
    }

    @ResponseBody
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception ex) {
        log.error("Exception occurred: {}", ExceptionUtils.getStackTrace(ex));
        if (ex instanceof BadCredentialsException) {
            return new ResponseEntity<>(new LocalizedExceptionResponse(OAuth2AuthorizationServerServiceErrorCode.BAD_CREDENTIALS.getCode(), ex.getMessage()), OAuth2AuthorizationServerServiceErrorCode.BAD_CREDENTIALS.getHttpStatus());
        }
        return new ResponseEntity<>(new LocalizedExceptionResponse(OAuth2AuthorizationServerServiceErrorCode.UNEXPECTED_ERROR.getCode(), ex.getMessage()), OAuth2AuthorizationServerServiceErrorCode.UNEXPECTED_ERROR.getHttpStatus());
    }
}
