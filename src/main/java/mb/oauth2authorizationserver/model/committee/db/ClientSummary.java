package mb.oauth2authorizationserver.model.committee.db;

/**
 * Non-sensitive view of an OAuth2 client for AI tools. Never carries the client secret.
 */
public record ClientSummary(String clientId, String clientName, String authorizationGrantTypes, String scopes,
                            Integer accessTokenValidity, Integer refreshTokenValidity) {

}
