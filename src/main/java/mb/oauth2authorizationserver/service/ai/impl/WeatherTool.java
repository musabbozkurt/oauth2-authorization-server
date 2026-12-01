package mb.oauth2authorizationserver.service.ai.impl;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Deterministic in-memory weather lookup so the agent can be exercised without an external weather API.
 */
public class WeatherTool {

    private static final Map<String, String> WEATHER_BY_CITY = Map.of(
            "istanbul", "Sunny, 24°C",
            "london", "Rainy, 12°C",
            "berlin", "Cloudy, 15°C",
            "paris", "Partly cloudy, 18°C");

    private final List<String> requestedCities = new CopyOnWriteArrayList<>();

    /**
     * Looks up the weather for a city, ignoring case and surrounding spaces.
     *
     * @return the weather text, or a "not available" message for unknown cities
     */
    @Tool("Returns the current weather for a city")
    public String getWeather(@P("city name, e.g. Istanbul") String city) {
        String normalized = city == null ? "" : city.strip().toLowerCase(Locale.ROOT);
        requestedCities.add(normalized);
        return WEATHER_BY_CITY.getOrDefault(normalized, "Weather data is not available for " + city);
    }

    /**
     * Normalized city names requested so far, in call order.
     */
    public List<String> requestedCities() {
        return List.copyOf(requestedCities);
    }
}
