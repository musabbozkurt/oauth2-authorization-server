package mb.oauth2authorizationserver.api.controller;

import mb.oauth2authorizationserver.config.security.pqc.PqcKeyService;
import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PqcJwksControllerTest {

    @TempDir
    Path keyDirectory;

    @Test
    void getJwks_ShouldReturnPublicKeySet_WhenKeyServiceIsConfigured() {
        // Arrange
        PqcKeyService keyService = new PqcKeyService(PqcAlgorithm.ML_DSA_65, keyDirectory);
        PqcJwksController controller = new PqcJwksController(keyService);

        // Act
        Map<String, Object> jwks = controller.jwks();

        // Assertions
        assertEquals(List.of(keyService.toPublicJwk()), jwks.get("keys"));
    }
}
