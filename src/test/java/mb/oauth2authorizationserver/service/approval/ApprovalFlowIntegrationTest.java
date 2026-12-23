package mb.oauth2authorizationserver.service.approval;

import com.jayway.jsonpath.JsonPath;
import mb.oauth2authorizationserver.config.RedisTestConfiguration;
import mb.oauth2authorizationserver.model.enums.ApprovalEngine;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.Arrays;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the approval flow end to end on both engines: start (202), approve or deny, four-eyes, repeat decision,
 * and the scope and authentication checks of the dedicated security chain.
 */
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = RedisTestConfiguration.class, properties = "approval.example.enabled=true")
class ApprovalFlowIntegrationTest {

    private static final String FLOW_PATH = "/api/v1/flows/" + "reimbursement";
    private static final String START_SCOPE = "SCOPE_approval.start";
    private static final String DECIDE_SCOPE = "SCOPE_approval.decide";
    private static final String REQUESTER = "alice";
    private static final String APPROVER = "bob";
    private static final String START_BODY = "{\"employee\":\"alice\",\"amount\":100}";
    private static final String APPROVE_BODY = "{\"decision\":\"APPROVE\"}";
    private static final String DENY_BODY = "{\"decision\":\"DENY\",\"comment\":\"over budget\"}";

    @Autowired
    private MockMvc mockMvc;

    private static RequestPostProcessor jwtWithScopes(String subject, String... scopes) {
        List<GrantedAuthority> authorities = Arrays.stream(scopes).<GrantedAuthority>map(SimpleGrantedAuthority::new).toList();
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(jwt -> jwt.subject(subject))
                .authorities(authorities);
    }

    @ParameterizedTest
    @EnumSource(ApprovalEngine.class)
    void approve_ShouldExecuteOnce_WhenApproverIsSomeoneElse(ApprovalEngine engine) throws Exception {
        // Arrange
        String approvalId = startFlow(engine);

        // Act
        decide(approvalId, APPROVER, APPROVE_BODY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXECUTED"))
                .andExpect(jsonPath("$.result").value("paid:100"));

        // Assertions
    }

    @ParameterizedTest
    @EnumSource(ApprovalEngine.class)
    void deny_ShouldRunDenyHookOnly_WhenApproverDenies(ApprovalEngine engine) throws Exception {
        // Arrange
        String approvalId = startFlow(engine);

        // Act
        decide(approvalId, APPROVER, DENY_BODY)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DENIED"))
                .andExpect(jsonPath("$.decisionComment").value("over budget"));

        // Assertions
    }

    @ParameterizedTest
    @EnumSource(ApprovalEngine.class)
    void decide_ShouldReturnForbidden_WhenRequesterApprovesOwnRequest(ApprovalEngine engine) throws Exception {
        // Arrange
        String approvalId = startFlow(engine);

        // Act
        decide(approvalId, REQUESTER, APPROVE_BODY)
                .andExpect(status().isForbidden());

        // Assertions
    }

    @ParameterizedTest
    @EnumSource(ApprovalEngine.class)
    void decide_ShouldReturnConflict_WhenDecisionIsRepeated(ApprovalEngine engine) throws Exception {
        // Arrange
        String approvalId = startFlow(engine);
        decide(approvalId, APPROVER, APPROVE_BODY).andExpect(status().isOk());

        // Act
        decide(approvalId, APPROVER, APPROVE_BODY)
                .andExpect(status().isConflict());

        // Assertions
    }

    @Test
    void start_ShouldReturnUnauthorized_WhenNoTokenIsSent() throws Exception {
        // Arrange
        // Act
        // Assertions
        mockMvc.perform(post(FLOW_PATH)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(START_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void start_ShouldReturnForbidden_WhenStartScopeIsMissing() throws Exception {
        // Arrange
        // Act
        // Assertions
        mockMvc.perform(post(FLOW_PATH)
                        .with(jwtWithScopes(REQUESTER, DECIDE_SCOPE))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(START_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void decide_ShouldReturnForbidden_WhenDecideScopeIsMissing() throws Exception {
        // Arrange
        String approvalId = startFlow(ApprovalEngine.GRAPH);

        // Act
        // Assertions
        decideWith(approvalId, jwtWithScopes(APPROVER, START_SCOPE), APPROVE_BODY)
                .andExpect(status().isForbidden());
    }

    @Test
    void start_ShouldReturnNotFound_WhenFlowTypeIsUnknown() throws Exception {
        // Arrange
        // Act
        // Assertions
        mockMvc.perform(post("/api/v1/flows/does-not-exist")
                        .with(jwtWithScopes(REQUESTER, START_SCOPE))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(START_BODY))
                .andExpect(status().isNotFound());
    }

    private String startFlow(ApprovalEngine engine) throws Exception {
        MvcResult result = mockMvc.perform(post(FLOW_PATH)
                        .param("engine", engine.name())
                        .with(jwtWithScopes(REQUESTER, START_SCOPE))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(START_BODY))
                .andExpect(status().isAccepted())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.proposal.amount").value(100))
                .andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.approvalId");
    }

    private ResultActions decide(String approvalId, String approver, String body) throws Exception {
        return decideWith(approvalId, jwtWithScopes(approver, DECIDE_SCOPE), body);
    }

    private ResultActions decideWith(String approvalId, RequestPostProcessor auth, String body) throws Exception {
        return mockMvc.perform(post("/api/v1/approvals/{id}/decision", approvalId)
                .with(auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}
