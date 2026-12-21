package mb.oauth2authorizationserver;

import mb.oauth2authorizationserver.config.RedisTestConfiguration;
import mb.oauth2authorizationserver.config.security.pqc.PqcProperties;
import mb.oauth2authorizationserver.constants.PqcConstants;
import mb.oauth2authorizationserver.constants.ServiceConstants;
import mb.oauth2authorizationserver.data.entity.Client;
import mb.oauth2authorizationserver.data.repository.ClientRepository;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.result.MockMvcResultMatchers;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end test of the post-quantum flow with {@code pqc.enabled=true}.
 *
 * <p>It also proves the existing {@code custom_password} flow still issues RSA tokens next to it.</p>
 */
@AutoConfigureMockMvc
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = RedisTestConfiguration.class, properties = "pqc.enabled=true")
class PqcPasswordFlowIntegrationTest {

    private static final String CLIENT_ID = "client";
    private static final String SECRET = "secret";
    private static final String USER = "User";
    private static final String PASSWORD = "password";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Autowired
    private PqcProperties pqcProperties;

    private String originalGrantTypes;

    @DynamicPropertySource
    static void pqcProperties(DynamicPropertyRegistry registry) throws IOException {
        Path keyDirectory = Files.createTempDirectory("pqc-it-keys");
        registry.add("pqc.key-directory", keyDirectory::toString);
    }

    @BeforeEach
    void allowPqcGrantForClient() {
        Client client = clientRepository.findByClientId(CLIENT_ID).orElseThrow();
        originalGrantTypes = client.getAuthorizationGrantTypes();
        client.setAuthorizationGrantTypes(originalGrantTypes + "," + PqcConstants.GRANT_TYPE);
        clientRepository.save(client);
    }

    @AfterEach
    void restoreClient() {
        Client client = clientRepository.findByClientId(CLIENT_ID).orElseThrow();
        client.setAuthorizationGrantTypes(originalGrantTypes);
        clientRepository.save(client);
    }

    @Test
    void getPqcGrantToken_ShouldSucceed_WhenUsernameAndPasswordAreValid() throws Exception {
        // Arrange
        // Act
        String response = mockMvc.perform(tokenRequest(PqcConstants.GRANT_TYPE))
                .andExpect(status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.access_token").isNotEmpty())
                .andExpect(MockMvcResultMatchers.jsonPath("$.token_type").value("Bearer"))
                .andReturn().getResponse().getContentAsString();
        String token = new JSONObject(response).getString("access_token");

        Jwt jwt = jwtDecoder.decode(token);

        mockMvc.perform(MockMvcRequestBuilders.post("/oauth2/introspect")
                        .header("Authorization", basicAuth())
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .param("token", token))
                .andExpect(status().isOk())
                .andExpect(MockMvcResultMatchers.jsonPath("$.active").value(true));

        // Assertions
        assertEquals("ML-DSA-65", header(token).getString("alg"));
        assertEquals(USER, jwt.getClaimAsString("user_name"));
        assertEquals(CLIENT_ID, jwt.getClaimAsString("client_id"));
    }

    @Test
    void getCustomPasswordGrantToken_ShouldIssueRs256Token_WhenPqcIsAlsoEnabled() throws Exception {
        // Arrange
        // Act
        String response = mockMvc.perform(tokenRequest(ServiceConstants.CUSTOM_PASSWORD))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String token = new JSONObject(response).getString("access_token");

        // Assertions
        assertEquals("RS256", header(token).getString("alg"));
        assertEquals(USER, jwtDecoder.decode(token).getClaimAsString("user_name"));
    }

    @Test
    void getPqcGrantToken_ShouldReturnUnauthorizedClient_WhenClientLacksPqcGrant() throws Exception {
        // Arrange
        restoreClient();

        // Act
        mockMvc.perform(tokenRequest(PqcConstants.GRANT_TYPE))
                // Assertions
                .andExpect(status().is4xxClientError())
                .andExpect(MockMvcResultMatchers.jsonPath("$.error").value("unauthorized_client"));
    }

    @Test
    void getPqcGrantToken_ShouldFail_WhenPasswordIsWrong() throws Exception {
        // Arrange
        // Act
        mockMvc.perform(MockMvcRequestBuilders.post("/oauth2/token")
                        .param("grant_type", PqcConstants.GRANT_TYPE)
                        .param("username", USER)
                        .param("password", "wrong-password")
                        .header("Authorization", basicAuth()))
                // Assertions
                .andExpect(status().is4xxClientError());
    }

    @Test
    void getPqcJwks_ShouldPublishMlDsaKeyAndKeepRsaJwksSeparate_WhenPqcIsEnabled() throws Exception {
        // Arrange
        // Act
        String pqcJwks = mockMvc.perform(MockMvcRequestBuilders.get(pqcProperties.getJwksPath()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JSONObject key = new JSONObject(pqcJwks).getJSONArray("keys").getJSONObject(0);

        String rsaJwks = mockMvc.perform(MockMvcRequestBuilders.get("/oauth2/jwks"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // Assertions
        assertEquals("AKP", key.getString("kty"));
        assertEquals("ML-DSA-65", key.getString("alg"));
        assertFalse(key.has("priv"));
        assertEquals(1952, Base64.getUrlDecoder().decode(key.getString("pub")).length);
        assertTrue(rsaJwks.contains("\"kty\":\"RSA\""));
        assertFalse(rsaJwks.contains("AKP"));
    }

    private RequestBuilder tokenRequest(String grantType) {
        return MockMvcRequestBuilders.post("/oauth2/token")
                .param("grant_type", grantType)
                .param("username", USER)
                .param("password", PASSWORD)
                .header("Authorization", basicAuth());
    }

    private String basicAuth() {
        return "Basic " + Base64.getEncoder().encodeToString((CLIENT_ID + ":" + SECRET).getBytes());
    }

    private JSONObject header(String jwt) {
        return new JSONObject(new String(Base64.getUrlDecoder().decode(jwt.split("\\.")[0])));
    }
}
