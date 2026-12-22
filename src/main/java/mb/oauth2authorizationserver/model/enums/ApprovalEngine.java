package mb.oauth2authorizationserver.model.enums;

/**
 * Agent engine that runs an approval flow. Both engines pause the flow at the approval gate and resume it with the
 * decision, so the approval rules do not depend on the engine.
 */
public enum ApprovalEngine {
    /**
     * Spring AI {@code GraphAgent} with an interrupt node and a checkpoint store.
     */
    GRAPH,
    /**
     * Embabel agent process with a {@code WaitFor.confirmation} gate.
     */
    EMBABEL
}
