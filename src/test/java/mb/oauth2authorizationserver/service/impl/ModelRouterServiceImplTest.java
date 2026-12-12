package mb.oauth2authorizationserver.service.impl;

import mb.oauth2authorizationserver.api.request.RoutingDecision;
import mb.oauth2authorizationserver.model.enums.ModelTier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springaicommunity.typesafe.TypeSafeClient;
import org.springaicommunity.typesafe.response.ChoiceAnswer;
import org.springaicommunity.typesafe.response.SystemOneResponse;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ModelRouterServiceImplTest {

    @Mock
    private TypeSafeClient typeSafeClient;

    @Mock
    private SystemOneResponse response;

    @Test
    void route_ShouldReturnDecisionForChosenTier_WhenModelAnswers() {
        // Arrange
        Map<String, Double> probabilities = Map.of("LUNA", 0.9, "TERRA", 0.1);
        when(typeSafeClient.systemOne(eq("hi"), anyMap())).thenReturn(response);
        when(response.choice("tier")).thenReturn(new ChoiceAnswer("LUNA", probabilities, 0.9));
        ModelRouterServiceImpl service = new ModelRouterServiceImpl(typeSafeClient);

        // Act
        RoutingDecision decision = service.route("hi");

        // Assertions
        assertThat(decision.tier()).isEqualTo(ModelTier.LUNA);
        assertThat(decision.model()).isEqualTo(ModelTier.LUNA.getModelId());
        assertThat(decision.confidence()).isEqualTo(0.9);
        assertThat(decision.probabilities()).isEqualTo(probabilities);
    }

    @Test
    void route_ShouldAskForEveryTier_WhenBuildingTheQuestion() {
        // Arrange
        when(typeSafeClient.systemOne(eq("prove it"), anyMap())).thenReturn(response);
        when(response.choice("tier")).thenReturn(new ChoiceAnswer("ASTRA", Map.of("ASTRA", 1.0), 1.0));
        ModelRouterServiceImpl service = new ModelRouterServiceImpl(typeSafeClient);

        // Act
        service.route("prove it");

        // Assertions
        verify(typeSafeClient).systemOne(eq("prove it"), org.mockito.ArgumentMatchers.argThat(questions -> questions.size() == 1 && questions.containsKey("tier")));
    }

    @Test
    void route_ShouldThrow_WhenModelReturnsUnknownTier() {
        // Arrange
        when(typeSafeClient.systemOne(eq("hi"), anyMap())).thenReturn(response);
        when(response.choice("tier")).thenReturn(new ChoiceAnswer("UNKNOWN", Map.of(), 0.1));
        ModelRouterServiceImpl service = new ModelRouterServiceImpl(typeSafeClient);

        // Act
        // Assertions
        assertThatThrownBy(() -> service.route("hi")).isInstanceOf(IllegalArgumentException.class);
    }
}
