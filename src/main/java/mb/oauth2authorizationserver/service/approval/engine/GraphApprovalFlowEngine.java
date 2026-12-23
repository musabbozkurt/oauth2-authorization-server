package mb.oauth2authorizationserver.service.approval.engine;

import mb.oauth2authorizationserver.model.enums.ApprovalDecision;
import mb.oauth2authorizationserver.model.enums.ApprovalEngine;
import mb.oauth2authorizationserver.service.approval.ApprovalFlow;
import mb.oauth2authorizationserver.service.approval.ApprovalFlowEngine;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.InteractionRequiredException;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spring AI engine. The flow is a small graph: {@code propose -> approval (interrupt) -> end}.
 * The interrupt node pauses the run and the checkpoint store keeps it until the decision arrives.
 */
@Component
public class GraphApprovalFlowEngine implements ApprovalFlowEngine {

    private final CheckpointStore checkpointStore;
    private final Map<String, Agent<Object, ApprovalDecision>> agents = new ConcurrentHashMap<>();

    public GraphApprovalFlowEngine(CheckpointStore checkpointStore) {
        this.checkpointStore = checkpointStore;
    }

    private static RunIdentification run(ApprovalFlow<?, ?, ?> flow, String runId) {
        return new RunIdentification(flow.type(), runId);
    }

    @Override
    public ApprovalEngine type() {
        return ApprovalEngine.GRAPH;
    }

    @Override
    public Pause start(ApprovalFlow<Object, Object, Object> flow, Object input) {
        String runId = UUID.randomUUID().toString();
        try {
            agentFor(flow).result(input, run(flow, runId));
        } catch (InteractionRequiredException paused) {
            return new Pause(runId, paused.getPayload());
        }
        throw new IllegalStateException("Flow " + flow.type() + " finished without waiting for approval");
    }

    @Override
    public void resume(ApprovalFlow<Object, Object, Object> flow, String runId, boolean approved) {
        ApprovalDecision answer = approved ? ApprovalDecision.APPROVE : ApprovalDecision.DENY;
        agentFor(flow).resumeResult(run(flow, runId), answer);
    }

    private Agent<Object, ApprovalDecision> agentFor(ApprovalFlow<Object, Object, Object> flow) {
        return agents.computeIfAbsent(flow.type(), _ -> build(flow));
    }

    private Agent<Object, ApprovalDecision> build(ApprovalFlow<Object, Object, Object> flow) {
        Node<Object, Object> propose = AgentNodes.builder("propose")
                .inputType(flow.inputType())
                .outputType(Object.class)
                .action(flow::propose)
                .build();
        Node<Object, ApprovalDecision> approval = AgentNodes.interrupt(
                "approval", Object.class, ApprovalDecision.class, proposal -> proposal);

        Graph<Object, ApprovalDecision> graph = Graph.builder()
                .inputType(Object.class)
                .outputType(ApprovalDecision.class)
                .build(g -> g
                        .edge(g.start, propose)
                        .edge(propose, approval)
                        .edge(approval, g.end));
        return GraphAgent.builder(graph).enable(new CheckpointFeature(checkpointStore)).build();
    }
}
