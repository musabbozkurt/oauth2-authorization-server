package mb.oauth2authorizationserver.service.ai.example;

import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.InteractionRequiredException;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.graph.ModelGraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.agent.graph.builtins.ToolCallLoop;
import org.springframework.ai.agent.serialization.SerializableStorage.Key;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.util.List;

/**
 * Trip assistant from the Spring AI "Inside ModelGraphAgent" post: one {@link ModelGraphAgent} whose graph is
 * {@code forecast (tool loop) -> remember -> approve (human) -> pack}.
 *
 * <ol>
 *   <li><b>forecast</b>: a tool-calling loop, the model calls {@link WeatherTools} and answers with a {@link Forecast}.</li>
 *   <li><b>remember</b>: keeps the forecast in the typed run storage, so a later node can use it.</li>
 *   <li><b>approve</b>: an interrupt node. The run pauses with the forecast as the question until a human answers.</li>
 *   <li><b>pack</b>: asks the model for a {@link PackingList}, using the stored forecast. Nothing is asked when the
 *       human rejected the trip.</li>
 * </ol>
 *
 * <p>The checkpoint store keeps the paused run, so the answer can arrive minutes or days later, even after a restart
 * (with a durable store). The forecast is not computed again when the run resumes.</p>
 */
public class TripPlanner {

    private static final String AGENT_NAME = "trip-planner";
    private static final Key<Forecast> FORECAST = Key.of("forecast", Forecast.class);

    private final Agent<Trip, PackingList> agent;

    public TripPlanner(ChatModel chatModel, CheckpointStore checkpointStore) {
        this.agent = ModelGraphAgent.builder(graph(), chatModel)
                .tools(new WeatherTools())
                .instructions("You help travelers plan trips")
                .enable(new CheckpointFeature(checkpointStore))
                .build();
    }

    private static RunIdentification run(String runId) {
        return new RunIdentification(AGENT_NAME, runId);
    }

    private static Graph<Trip, PackingList> graph() {
        Graph<Trip, Forecast> forecast = ToolCallLoop.builder()
                .inputType(Trip.class, trip -> "Forecast the weather in " + trip.city() + " for " + trip.days() + " days")
                .outputType(Forecast.class)
                .build();

        Node<Forecast, Forecast> remember = AgentNodes.builder("remember")
                .inputType(Forecast.class).outputType(Forecast.class)
                .action((value, ctx) -> {
                    ctx.getStorage().set(FORECAST, value);
                    return value;
                })
                .build();

        Node<Forecast, Approval> approve = AgentNodes.interrupt("approve", Forecast.class, Approval.class, value -> value);

        Node<Approval, PackingList> pack = AgentNodes.builder("pack")
                .inputType(Approval.class).outputType(PackingList.class)
                .actionWithModel((approval, ctx) -> approval.approved() ? ctx.callStructured(new UserMessage("Packing list for " + ctx.getStorage().get(FORECAST)), PackingList.class).value() : new PackingList(List.of()))
                .build();

        return Graph.sequence(AgentNodes.subgraph("forecast", forecast))
                .then(remember)
                .then(approve)
                .then(pack)
                .build();
    }

    /**
     * Runs the trip up to the approval step.
     *
     * @return the forecast the human is asked to approve
     */
    public Forecast start(Trip trip, String runId) {
        try {
            agent.result(trip, run(runId));
        } catch (InteractionRequiredException question) {
            return (Forecast) question.getPayload();
        }
        throw new IllegalStateException("The trip planner finished without asking for approval");
    }

    /**
     * Answers the approval question and finishes the run. The packing list is empty when the trip was rejected.
     */
    public PackingList resume(String runId, Approval approval) {
        return agent.resumeResult(run(runId), approval).output();
    }

    public record Trip(String city, int days) {
    }

    public record Forecast(String summary, boolean rainExpected) {
    }

    public record Approval(boolean approved, String comment) {
    }

    public record PackingList(List<String> items) {
    }

    /**
     * Tool the model can call. It is deterministic on purpose: a real one would call a weather service.
     */
    public static class WeatherTools {

        @Tool(description = "Weather forecast for a city over a number of days")
        public String forecastFor(@ToolParam(description = "City name") String city,
                                  @ToolParam(description = "Number of days") int days) {
            return days + " days in " + city + ": sunny, 22 degrees, no rain";
        }
    }
}
