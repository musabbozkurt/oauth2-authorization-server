package mb.oauth2authorizationserver.service.ai.impl;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AgentToolsTest {

    @Test
    void add_ShouldReturnSumAndRecordInvocation_WhenCalled() {
        // Arrange
        var tools = new AgentTools();

        // Act
        int result = tools.add(2, 3);

        // Assertions
        assertThat(result).isEqualTo(5);
        assertThat(tools.invocations()).containsExactly("add");
    }

    @Test
    void multiply_ShouldReturnProductAndRecordInvocation_WhenCalled() {
        // Arrange
        var tools = new AgentTools();

        // Act
        int result = tools.multiply(6, 7);

        // Assertions
        assertThat(result).isEqualTo(42);
        assertThat(tools.invocations()).containsExactly("multiply");
    }
}
