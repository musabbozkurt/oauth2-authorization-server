package mb.oauth2authorizationserver.service.ai;

import mb.oauth2authorizationserver.api.response.DatabaseAnswerResponse;

public interface DatabaseQuestionService {

    /**
     * Answers a question using only what the read-only database tools return.
     */
    DatabaseAnswerResponse ask(String question);
}
