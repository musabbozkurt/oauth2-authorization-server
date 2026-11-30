package mb.oauth2authorizationserver.service.ai.impl;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Simple arithmetic tools the agent can call.
 * Every call is recorded so tests can check that the model really used a tool.
 */
public class AgentTools {

    private final List<String> invocations = new CopyOnWriteArrayList<>();

    @Tool("Adds two integers and returns the sum")
    public int add(@P("first number") int a, @P("second number") int b) {
        invocations.add("add");
        return a + b;
    }

    @Tool("Multiplies two integers and returns the product")
    public int multiply(@P("first number") int a, @P("second number") int b) {
        invocations.add("multiply");
        return a * b;
    }

    /**
     * Names of the tools called so far, in call order.
     */
    public List<String> invocations() {
        return List.copyOf(invocations);
    }
}
