package mb.oauth2authorizationserver.model.committee;

/**
 * One reviewer of a topic: a name and the single question it answers.
 */
public record ReviewerSpec(String name, String question) {

}
