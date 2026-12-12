package mb.oauth2authorizationserver.api.request;

import jakarta.validation.constraints.NotBlank;

public record DatabaseQuestionRequest(@NotBlank String question) {

}
