package mb.oauth2authorizationserver.model.committee;

/**
 * Structured answer of one reviewer agent.
 */
public record Review(int score, String strength, String concern) {

}
