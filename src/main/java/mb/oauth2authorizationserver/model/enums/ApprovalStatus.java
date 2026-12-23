package mb.oauth2authorizationserver.model.enums;

/**
 * Lifecycle of an approval request.
 *
 * <pre>
 * PENDING --approve--> APPROVED --> EXECUTED | FAILED
 *    |--deny----> DENIED   (terminal)
 *    |--timeout-> EXPIRED  (terminal)
 * </pre>
 * <p>
 * Moving out of {@code PENDING} is a single compare-and-set in the database, so only one decision can win.
 */
public enum ApprovalStatus {
    PENDING,
    APPROVED,
    DENIED,
    EXPIRED,
    EXECUTED,
    FAILED
}
