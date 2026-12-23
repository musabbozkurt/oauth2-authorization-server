package mb.oauth2authorizationserver.service.mfa;

import com.jayway.jsonpath.JsonPath;
import mb.oauth2authorizationserver.config.RedisTestConfiguration;
import mb.oauth2authorizationserver.data.entity.Client;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.data.repository.ClientRepository;
import mb.oauth2authorizationserver.data.repository.UserRepository;
import mb.oauth2authorizationserver.model.enums.FactorType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.web.servlet.ModelAndView;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The MFA flow end to end: 2FA (one factor), MFA (two factors), wrong and reused codes, tickets and the browser page.
 */
@AutoConfigureMockMvc
@Import(MfaFlowIntegrationTest.CodeCapture.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = RedisTestConfiguration.class)
class MfaFlowIntegrationTest {

    private static final String PASSWORD = "S3cret!pass";
    private static final String TWO_FACTOR = "{\"mfa.factors\":\"SMS_OTP,EMAIL_OTP\",\"mfa.required\":1}";
    private static final String MULTI_FACTOR = "{\"mfa.factors\":\"SMS_OTP,EMAIL_OTP\",\"mfa.required\":2}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private UserRepository userRepository;

    private String username;
    private String clientId;

    private static RequestPostProcessor validateScope() {
        return jwt().authorities(new SimpleGrantedAuthority("SCOPE_mfa.validate"));
    }

    private void givenClientAndUser(String clientSettings) {
        String unique = UUID.randomUUID().toString().substring(0, 8);
        username = "user-" + unique;
        clientId = "client-" + unique;
        userRepository.save(SecurityUser.builder()
                .firstName("Test").lastName("User").username(username)
                .password(new BCryptPasswordEncoder().encode(PASSWORD))
                .email(unique + "@example.com").phoneNumber("+90" + unique).build());
        Client client = new Client();
        client.setId(UUID.randomUUID().toString());
        client.setClientId(clientId);
        client.setClientName(clientId);
        client.setClientAuthenticationMethods("client_secret_basic");
        client.setClientSettings(clientSettings);
        clientRepository.save(client);
    }

    private ResultActions api(String path, String body, RequestPostProcessor... processors) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/v1/mfa/" + path).contentType(MediaType.APPLICATION_JSON).content(body);
        for (RequestPostProcessor processor : processors) {
            request.with(processor);
        }
        return mockMvc.perform(request);
    }

    private ResultActions startRequest() throws Exception {
        return api("start", """
                {"clientId":"%s","username":"%s","password":"%s"}
                """.formatted(clientId, username, PASSWORD));
    }

    private String start() throws Exception {
        String response = startRequest().andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.challengeId");
    }

    private ResultActions sendRequest(String challengeId, FactorType factor) throws Exception {
        return api("send", """
                {"challengeId":"%s","factor":"%s"}
                """.formatted(challengeId, factor));
    }

    private String sendAndRead(String challengeId, FactorType factor) throws Exception {
        sendRequest(challengeId, factor).andExpect(status().isNoContent());
        return CodeCapture.CODES.get(username + ":" + factor);
    }

    private ResultActions verify(String challengeId, FactorType factor, String code) throws Exception {
        return api("verify", """
                {"challengeId":"%s","factor":"%s","code":"%s"}
                """.formatted(challengeId, factor, code));
    }

    private String ticketAfterTwoFactor() throws Exception {
        String challengeId = start();
        String response = verify(challengeId, FactorType.SMS_OTP, sendAndRead(challengeId, FactorType.SMS_OTP))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.ticket");
    }

    private ResultActions validateTicket(String forClient, String ticket, RequestPostProcessor... processors) throws Exception {
        return api("ticket/validate", "{\"clientId\":\"%s\",\"ticket\":\"%s\"}".formatted(forClient, ticket), processors);
    }

    @Test
    void start_ShouldBeRejected_WhenClientDoesNotRequireMfa() throws Exception {
        // Arrange
        givenClientAndUser("{\"settings.client.require-proof-key\":true}");

        // Act
        ResultActions result = startRequest();

        // Assertions
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("MFA_NOT_REQUIRED"));
    }

    @Test
    void start_ShouldFail_WhenPasswordIsWrong() throws Exception {
        // Arrange
        givenClientAndUser(TWO_FACTOR);

        // Act
        ResultActions result = api("start", """
                {"clientId":"%s","username":"%s","password":"wrong"}
                """.formatted(clientId, username));

        // Assertions
        result.andExpect(status().isForbidden()).andExpect(jsonPath("$.errorCode").value("BAD_CREDENTIALS"));
    }

    @Test
    void twoFactor_ShouldIssueSingleUseTicket_WhenCodeIsCorrect() throws Exception {
        // Arrange
        givenClientAndUser(TWO_FACTOR);
        String ticket = ticketAfterTwoFactor();

        // Act
        ResultActions first = validateTicket(clientId, ticket, validateScope());
        ResultActions second = validateTicket(clientId, ticket, validateScope());

        // Assertions
        first.andExpect(status().isOk()).andExpect(jsonPath("$.username").value(username));
        second.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("MFA_TICKET_INVALID"));
    }

    @Test
    void multiFactor_ShouldNeedTwoDifferentFactors_WhenPolicyRequiresTwo() throws Exception {
        // Arrange
        givenClientAndUser(MULTI_FACTOR);
        String challengeId = start();
        String smsCode = sendAndRead(challengeId, FactorType.SMS_OTP);

        // Act
        ResultActions first = verify(challengeId, FactorType.SMS_OTP, smsCode);
        ResultActions sameFactorAgain = sendRequest(challengeId, FactorType.SMS_OTP);
        String emailCode = sendAndRead(challengeId, FactorType.EMAIL_OTP);
        ResultActions second = verify(challengeId, FactorType.EMAIL_OTP, emailCode);

        // Assertions
        first.andExpect(jsonPath("$.done").value(false)).andExpect(jsonPath("$.factors[0]").value("EMAIL_OTP"));
        sameFactorAgain.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("MFA_FACTOR_NOT_ALLOWED"));
        second.andExpect(jsonPath("$.done").value(true)).andExpect(jsonPath("$.ticket").isNotEmpty());
    }

    @Test
    void verify_ShouldRejectWrongCodeAndBlock_WhenAttemptsAreUsedUp() throws Exception {
        // Arrange
        givenClientAndUser(TWO_FACTOR);
        String challengeId = start();
        String code = sendAndRead(challengeId, FactorType.SMS_OTP);
        String wrong = code.equals("000000") ? "000001" : "000000";

        // Act
        ResultActions first = verify(challengeId, FactorType.SMS_OTP, wrong);
        verify(challengeId, FactorType.SMS_OTP, wrong);
        verify(challengeId, FactorType.SMS_OTP, wrong);
        ResultActions blocked = verify(challengeId, FactorType.SMS_OTP, code);
        ResultActions afterBlock = verify(challengeId, FactorType.SMS_OTP, code);

        // Assertions
        first.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("MFA_CODE_INVALID"));
        blocked.andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.errorCode").value("MFA_TOO_MANY_ATTEMPTS"));
        afterBlock.andExpect(jsonPath("$.errorCode").value("MFA_CHALLENGE_INVALID"));
    }

    @Test
    void verify_ShouldRejectReusedFactor_WhenFactorAlreadyPassed() throws Exception {
        // Arrange
        givenClientAndUser(MULTI_FACTOR);
        String challengeId = start();
        String code = sendAndRead(challengeId, FactorType.SMS_OTP);
        verify(challengeId, FactorType.SMS_OTP, code).andExpect(status().isOk());

        // Act
        ResultActions reused = verify(challengeId, FactorType.SMS_OTP, code);

        // Assertions
        reused.andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorCode").value("MFA_FACTOR_NOT_ALLOWED"));
    }

    @Test
    void send_ShouldBeRejected_WhenAskedAgainTooSoon() throws Exception {
        // Arrange
        givenClientAndUser(TWO_FACTOR);
        String challengeId = start();
        sendRequest(challengeId, FactorType.EMAIL_OTP).andExpect(status().isNoContent());

        // Act
        ResultActions again = sendRequest(challengeId, FactorType.EMAIL_OTP);

        // Assertions
        again.andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.errorCode").value("MFA_RESEND_TOO_SOON"));
    }

    @Test
    void validateTicket_ShouldBeRejected_WhenScopeIsMissingOrClientDiffers() throws Exception {
        // Arrange
        givenClientAndUser(TWO_FACTOR);
        String ticket = ticketAfterTwoFactor();

        // Act
        ResultActions withoutToken = validateTicket(clientId, ticket);
        ResultActions otherClient = validateTicket("other", ticket, validateScope());

        // Assertions
        withoutToken.andExpect(status().isUnauthorized());
        otherClient.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.errorCode").value("MFA_TICKET_INVALID"));
    }

    @Test
    void page_ShouldWalkFromPasswordToCodeToDone_WhenClientRequiresTwoFactor() throws Exception {
        // Arrange
        givenClientAndUser(TWO_FACTOR);

        // Act
        ResultActions loginPage = mockMvc.perform(get("/mfa"));
        ResultActions codePage = mockMvc.perform(post("/mfa/start").with(csrf())
                .param("clientId", clientId).param("username", username).param("password", PASSWORD));
        ModelAndView modelAndView = codePage.andReturn().getModelAndView();
        assertNotNull(modelAndView);
        String challengeId = (String) modelAndView.getModel().get("challengeId");
        mockMvc.perform(post("/mfa/send").with(csrf()).param("challengeId", challengeId)
                .param("factors", "SMS_OTP,EMAIL_OTP").param("factor", "SMS_OTP")).andExpect(status().isOk());
        ResultActions donePage = mockMvc.perform(post("/mfa/verify").with(csrf()).param("challengeId", challengeId)
                .param("factors", "SMS_OTP,EMAIL_OTP").param("factor", "SMS_OTP")
                .param("code", CodeCapture.CODES.get(username + ":SMS_OTP")));

        // Assertions
        loginPage.andExpect(status().isOk()).andExpect(model().attribute("step", "login"));
        codePage.andExpect(status().isOk()).andExpect(model().attribute("step", "code"));
        donePage.andExpect(status().isOk()).andExpect(model().attribute("step", "done")).andExpect(model().attributeExists("ticket"));
    }

    @Test
    void page_ShouldShowError_WhenPasswordIsWrong() throws Exception {
        // Arrange
        givenClientAndUser(TWO_FACTOR);

        // Act
        ResultActions result = mockMvc.perform(post("/mfa/start").with(csrf())
                .param("clientId", clientId).param("username", username).param("password", "wrong"));

        // Assertions
        result.andExpect(status().isOk())
                .andExpect(model().attribute("step", "login"))
                .andExpect(model().attribute("error", "BAD_CREDENTIALS"));
    }

    @Test
    void policy_ShouldBeOffOrCapped_WhenKeysAreMissingOrFactorsAreFewerThanRequired() {
        // Arrange
        JsonMapper mapper = new JsonMapper();

        // Act
        MfaPolicy missing = MfaPolicy.of("{\"a\":1}", mapper);
        MfaPolicy capped = MfaPolicy.of("{\"mfa.factors\":\"SMS_OTP\",\"mfa.required\":3}", mapper);

        // Assertions
        assertFalse(missing.enabled());
        assertEquals(1, capped.required());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class CodeCapture {

        static final Map<String, String> CODES = new ConcurrentHashMap<>();

        @Bean
        @Primary
        OtpSender capturingOtpSender() {
            return (user, factor, code) -> CODES.put(user.getUsername() + ":" + factor, code);
        }
    }
}
