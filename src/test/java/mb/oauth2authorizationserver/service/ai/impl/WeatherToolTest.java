package mb.oauth2authorizationserver.service.ai.impl;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class WeatherToolTest {

    @ParameterizedTest
    @CsvSource({
            "Istanbul, 'Sunny, 24°C'",
            "  LONDON , 'Rainy, 12°C'",
            "berlin, 'Cloudy, 15°C'"
    })
    void getWeather_ShouldReturnWeather_WhenCityIsKnown(String city, String expected) {
        // Arrange
        var tool = new WeatherTool();

        // Act
        String result = tool.getWeather(city);

        // Assertions
        assertThat(result).isEqualTo(expected);
    }

    @Test
    void getWeather_ShouldReturnNotAvailable_WhenCityIsUnknown() {
        // Arrange
        var tool = new WeatherTool();

        // Act
        String result = tool.getWeather("Atlantis");

        // Assertions
        assertThat(result).isEqualTo("Weather data is not available for Atlantis");
    }

    @Test
    void getWeather_ShouldRecordNormalizedCity_WhenCalled() {
        // Arrange
        var tool = new WeatherTool();

        // Act
        tool.getWeather(" Paris ");

        // Assertions
        assertThat(tool.requestedCities()).containsExactly("paris");
    }

    @Test
    void getWeather_ShouldNotFail_WhenCityIsNull() {
        // Arrange
        var tool = new WeatherTool();

        // Act
        String result = tool.getWeather(null);

        // Assertions
        assertThat(result).isEqualTo("Weather data is not available for null");
    }
}
