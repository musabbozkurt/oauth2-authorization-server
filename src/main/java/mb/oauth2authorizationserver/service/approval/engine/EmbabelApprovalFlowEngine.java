package mb.oauth2authorizationserver.service.approval.engine;

import com.embabel.agent.api.common.workflow.control.SimpleAgentBuilder;
import com.embabel.agent.core.Agent;
import com.embabel.agent.core.AgentPlatform;
import com.embabel.agent.core.AgentProcess;
import com.embabel.agent.core.ProcessOptions;
import com.embabel.agent.core.hitl.ConfirmationRequest;
import com.embabel.agent.core.hitl.ConfirmationResponse;
import com.embabel.agent.core.hitl.WaitFor;
import mb.oauth2authorizationserver.model.enums.ApprovalEngine;
import mb.oauth2authorizationserver.service.approval.ApprovalFlow;
import mb.oauth2authorizationserver.service.approval.ApprovalFlowEngine;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Embabel engine. The agent has one action: it proposes and then calls {@code WaitFor.confirmation}, which pauses
 * the process until the confirmation response arrives. Accepting it puts {@link Approved} on the blackboard, which
 * is the goal of the agent, so the action does not run again.
 * Paused processes live in Embabel's in-memory process store, so they do not survive a restart.
 */
@Component
public class EmbabelApprovalFlowEngine implements ApprovalFlowEngine {

    private final AgentPlatform platform;
    private final Map<String, Agent> agents = new ConcurrentHashMap<>();

    public EmbabelApprovalFlowEngine(AgentPlatform platform) {
        this.platform = platform;
    }

    @Override
    public ApprovalEngine type() {
        return ApprovalEngine.EMBABEL;
    }

    @Override
    public Pause start(ApprovalFlow<Object, Object, Object> flow, Object input) {
        Agent agent = agents.computeIfAbsent(flow.type(), _ -> deploy(flow));
        AgentProcess process = platform.createAgentProcessFrom(agent, new ProcessOptions(), new Input(input));
        process.run();
        if (process.lastResult() instanceof ConfirmationRequest<?> request && request.getPayload() instanceof Approved(
                Object proposal
        )) {
            return new Pause(process.getId(), proposal);
        }
        throw new IllegalStateException("Flow " + flow.type() + " finished without waiting for approval");
    }

    @Override
    public void resume(ApprovalFlow<Object, Object, Object> flow, String runId, boolean approved) {
        AgentProcess process = platform.getAgentProcess(runId);
        if (process == null) {
            throw new IllegalStateException("Embabel process " + runId + " is gone (processes do not survive a restart)");
        }
        if (!approved) {
            platform.killAgentProcess(runId);
            return;
        }
        if (!(process.lastResult() instanceof ConfirmationRequest<?> request)) {
            throw new IllegalStateException("Embabel process " + runId + " is not waiting for a confirmation");
        }
        request.onResponse(new ConfirmationResponse(UUID.randomUUID().toString(), request.getId(), true, false, Instant.now()), process);
        process.run();
    }

    private Agent deploy(ApprovalFlow<Object, Object, Object> flow) {
        var scope = SimpleAgentBuilder.returning(Approved.class)
                .consuming(Input.class)
                .running(ctx -> {
                    Object proposal = flow.propose(ctx.getInput().value());
                    return WaitFor.confirmation(new Approved(proposal), "Approve " + flow.type() + "?");
                })
                .build()
                .createAgentScope();
        Agent agent = new Agent("approval-" + flow.type(), "approval", "0.1.0",
                "Proposes and waits for approval: " + flow.type(), scope.getGoals(), scope.getActions());
        platform.deploy(agent);
        return agent;
    }

    /**
     * Process input, wrapped so Embabel can bind it by type.
     */
    public record Input(Object value) {
    }

    /**
     * What the confirmation asks for. Reaching it (after an accepted confirmation) is the goal of the agent.
     */
    public record Approved(Object proposal) {
    }
}
