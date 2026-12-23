package mb.oauth2authorizationserver.service.ai.example;

import mb.oauth2authorizationserver.service.ai.example.TripPlanner.Approval;
import mb.oauth2authorizationserver.service.ai.example.TripPlanner.Forecast;
import mb.oauth2authorizationserver.service.ai.example.TripPlanner.PackingList;
import mb.oauth2authorizationserver.service.ai.example.TripPlanner.Trip;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.agent.checkpoint.InMemoryCheckpointStore;
import org.springframework.ai.agent.test.ScriptedChatModel;
import org.springframework.ai.chat.messages.ToolResponseMessage;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the real graph of the trip planner offline: the model is a scripted double, so every model call is known.
 * Script: tool call, forecast (forecast step), then the packing list (pack step).
 */
class TripPlannerIntegrationTest {

    private static final Trip TRIP = new Trip("Lisbon", 4);
    private static final String TOOL_CALL = "{\"city\":\"Lisbon\",\"days\":4}";
    private static final String FORECAST_JSON = "{\"summary\":\"Sunny all week\",\"rainExpected\":false}";
    private static final String PACKING_JSON = "{\"items\":[\"sunglasses\",\"sunscreen\"]}";

    private ScriptedChatModel model;
    private TripPlanner planner;
    private String runId;

    @BeforeEach
    void setUp() {
        model = new ScriptedChatModel()
                .replyWithToolCall("forecastFor", TOOL_CALL)
                .reply(FORECAST_JSON);
        planner = new TripPlanner(model, new InMemoryCheckpointStore());
        runId = UUID.randomUUID().toString();
    }

    @Test
    void start_ShouldPauseWithForecast_WhenModelUsesWeatherTool() {
        // Arrange
        // Act
        Forecast forecast = planner.start(TRIP, runId);

        // Assertions
        assertEquals(new Forecast("Sunny all week", false), forecast);
        assertEquals(2, model.getPrompts().size());
        boolean toolResultSent = model.lastPrompt().getInstructions().stream().anyMatch(ToolResponseMessage.class::isInstance);
        assertTrue(toolResultSent, "the result of the weather tool must be sent back to the model");
    }

    @Test
    void resume_ShouldPackFromStoredForecast_WhenTripIsApproved() {
        // Arrange
        model.reply(PACKING_JSON);
        planner.start(TRIP, runId);

        // Act
        PackingList list = planner.resume(runId, new Approval(true, "Looks good"));

        // Assertions
        assertEquals(List.of("sunglasses", "sunscreen"), list.items());
        assertEquals(3, model.getPrompts().size(), "the forecast must not be computed again on resume");
        assertTrue(model.lastPrompt().getContents().contains("Sunny all week"), "pack must use the forecast kept in storage");
    }

    @Test
    void resume_ShouldReturnEmptyListWithoutModelCall_WhenTripIsRejected() {
        // Arrange
        planner.start(TRIP, runId);

        // Act
        PackingList list = planner.resume(runId, new Approval(false, "Too risky"));

        // Assertions
        assertTrue(list.items().isEmpty());
        assertEquals(2, model.getPrompts().size(), "a rejected trip must not call the model again");
    }

    @Test
    void resume_ShouldUseOwnForecast_WhenTwoTripsWaitForApproval() {
        // Arrange
        model.replyWithToolCall("forecastFor", "{\"city\":\"Oslo\",\"days\":2}")
                .reply("{\"summary\":\"Rain on day two\",\"rainExpected\":true}")
                .reply(PACKING_JSON)
                .reply("{\"items\":[\"umbrella\"]}");
        String otherRunId = UUID.randomUUID().toString();
        planner.start(TRIP, runId);
        Forecast other = planner.start(new Trip("Oslo", 2), otherRunId);

        // Act
        PackingList first = planner.resume(runId, new Approval(true, "ok"));
        String firstPrompt = model.lastPrompt().getContents();
        PackingList second = planner.resume(otherRunId, new Approval(true, "ok"));
        String secondPrompt = model.lastPrompt().getContents();

        // Assertions
        assertTrue(other.rainExpected());
        assertEquals(List.of("sunglasses", "sunscreen"), first.items());
        assertEquals(List.of("umbrella"), second.items());
        assertTrue(firstPrompt.contains("Sunny all week") && !firstPrompt.contains("Rain on day two"));
        assertTrue(secondPrompt.contains("Rain on day two") && !secondPrompt.contains("Sunny all week"));
    }
}
