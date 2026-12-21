package mb.oauth2authorizationserver.config.security.pqc;

import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.AsymmetricKey;
import java.security.spec.NamedParameterSpec;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PqcKeyServiceTest {

    @TempDir
    Path keyDirectory;

    @Test
    void constructor_ShouldGenerateAndPersistKeys_WhenNoKeyFilesExist() {
        // Arrange
        // (empty key directory)

        // Act
        PqcKeyService service = new PqcKeyService(PqcAlgorithm.ML_DSA_65, keyDirectory);

        // Assertions
        assertTrue(Files.exists(keyDirectory.resolve("pqc-ml-dsa-65-private.pem")));
        assertTrue(Files.exists(keyDirectory.resolve("pqc-ml-dsa-65-public.pem")));
        AsymmetricKey publicKey = service.getPublicKey();
        assertEquals("ML-DSA-65", ((NamedParameterSpec) publicKey.getParams()).getName());
        assertFalse(service.getKeyId().isBlank());
    }

    @Test
    void constructor_ShouldReloadSameKey_WhenKeyFilesExist() {
        // Arrange
        PqcKeyService first = new PqcKeyService(PqcAlgorithm.ML_DSA_65, keyDirectory);

        // Act
        PqcKeyService second = new PqcKeyService(PqcAlgorithm.ML_DSA_65, keyDirectory);

        // Assertions
        assertEquals(first.getKeyId(), second.getKeyId());
        assertEquals(first.getPublicKey(), second.getPublicKey());
    }

    @Test
    void constructor_ShouldCreateDifferentKeys_WhenKeyDirectoriesDiffer(@TempDir Path otherDirectory) {
        // Arrange
        PqcKeyService first = new PqcKeyService(PqcAlgorithm.ML_DSA_65, keyDirectory);

        // Act
        PqcKeyService second = new PqcKeyService(PqcAlgorithm.ML_DSA_65, otherDirectory);

        // Assertions
        assertNotEquals(first.getKeyId(), second.getKeyId());
    }

    @Test
    void toPublicJwk_ShouldExposeAkpJwkWithoutPrivateKey_WhenKeyExists() {
        // Arrange
        PqcKeyService service = new PqcKeyService(PqcAlgorithm.ML_DSA_44, keyDirectory);

        // Act
        Map<String, Object> jwk = service.toPublicJwk();

        // Assertions
        assertEquals("AKP", jwk.get("kty"));
        assertEquals("ML-DSA-44", jwk.get("alg"));
        assertEquals("sig", jwk.get("use"));
        assertEquals(service.getKeyId(), jwk.get("kid"));
        assertFalse(jwk.containsKey("priv"));
        assertEquals(1312, Base64.getUrlDecoder().decode((String) jwk.get("pub")).length);
    }

    @Test
    void toJwkSet_ShouldWrapJwkInKeysArray_WhenCalled() {
        // Arrange
        PqcKeyService service = new PqcKeyService(PqcAlgorithm.ML_DSA_65, keyDirectory);

        // Act
        Map<String, Object> jwkSet = service.toJwkSet();

        // Assertions
        assertEquals(List.of(service.toPublicJwk()), jwkSet.get("keys"));
    }

    @Test
    void fromName_ShouldResolveMlDsaAlgorithm_WhenNameIgnoresCase() {
        // Arrange
        // Act
        PqcAlgorithm algorithm = PqcAlgorithm.fromName("ml-dsa-87");

        // Assertions
        assertEquals(PqcAlgorithm.ML_DSA_87, algorithm);
    }

    @Test
    void fromName_ShouldThrow_WhenNameIsUnknown() {
        // Arrange
        // Act
        // Assertions
        assertThrows(IllegalArgumentException.class, () -> PqcAlgorithm.fromName("RS256"));
    }
}
