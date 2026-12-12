package mb.oauth2authorizationserver.service.ai.impl;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WeatherServiceImplTest {

    private static final String BASE_URL = "https://api.weather.gov";

    private WeatherServiceImpl service;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        service = new WeatherServiceImpl();
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        ReflectionTestUtils.setField(service, "restClient", builder.build());
    }

    @Test
    void getWeatherForecastByLocation_ShouldFormatPeriods_WhenForecastAvailable() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/points/10.5,20.5"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"properties\":{\"forecast\":\"" + BASE_URL + "/gridpoints/X/1,1/forecast\"}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE_URL + "/gridpoints/X/1,1/forecast"))
                .andRespond(withSuccess("""
                        {"properties":{"periods":[{"name":"Tonight","temperature":50,"temperatureUnit":"F",
                        "windSpeed":"5 mph","windDirection":"N","detailedForecast":"Clear skies","extra":"ignored"}]}}
                        """, MediaType.APPLICATION_JSON));

        // Act
        String result = service.getWeatherForecastByLocation(10.5, 20.5);

        // Assertions
        assertThat(result).contains("Tonight:", "Temperature: 50 F", "Wind: 5 mph N", "Forecast: Clear skies");
        server.verify();
    }

    @Test
    void getWeatherForecastByLocation_ShouldThrow_WhenForecastUrlMissing() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/points/1.0,2.0")).andRespond(withSuccess("{\"properties\":{}}", MediaType.APPLICATION_JSON));

        // Act
        // Assertions
        assertThatThrownBy(() -> service.getWeatherForecastByLocation(1.0, 2.0))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("forecast URL");
    }

    @Test
    void getWeatherForecastByLocation_ShouldThrow_WhenPeriodsMissing() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/points/1.0,2.0"))
                .andRespond(withSuccess("{\"properties\":{\"forecast\":\"" + BASE_URL + "/f\"}}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE_URL + "/f")).andRespond(withSuccess("{\"properties\":{}}", MediaType.APPLICATION_JSON));

        // Act
        // Assertions
        assertThatThrownBy(() -> service.getWeatherForecastByLocation(1.0, 2.0))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("forecast periods");
    }

    @Test
    void getWeatherForecastByLocation_ShouldPropagate_WhenApiFails() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/points/1.0,2.0")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        // Act
        // Assertions
        assertThatThrownBy(() -> service.getWeatherForecastByLocation(1.0, 2.0)).isInstanceOf(RestClientException.class);
    }

    @Test
    void getAlerts_ShouldFormatAlerts_WhenAlertsAvailable() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/alerts/active/area/CA"))
                .andRespond(withSuccess("""
                        {"features":[{"properties":{"event":"Flood","areaDesc":"Bay","severity":"Severe",
                        "description":"Heavy rain","instruction":"Stay home"}}]}
                        """, MediaType.APPLICATION_JSON));

        // Act
        String result = service.getAlerts("CA");

        // Assertions
        assertThat(result).contains("Event: Flood", "Area: Bay", "Severity: Severe", "Description: Heavy rain", "Instructions: Stay home");
    }

    @Test
    void getAlerts_ShouldReturnEmpty_WhenNoActiveAlerts() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/alerts/active/area/NY")).andRespond(withSuccess("{\"features\":[]}", MediaType.APPLICATION_JSON));

        // Act
        // Assertions
        assertThat(service.getAlerts("NY")).isEmpty();
    }

    @Test
    void getAlerts_ShouldThrow_WhenFeaturesMissing() {
        // Arrange
        server.expect(requestTo(BASE_URL + "/alerts/active/area/TX")).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        // Act
        // Assertions
        assertThatThrownBy(() -> service.getAlerts("TX"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("TX");
    }
}
