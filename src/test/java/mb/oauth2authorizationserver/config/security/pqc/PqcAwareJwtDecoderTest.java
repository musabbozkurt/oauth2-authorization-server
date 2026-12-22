package mb.oauth2authorizationserver.config.security.pqc;

import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PqcAwareJwtDecoderTest {

    @Mock
    private JwtDecoder pqcDecoder;

    @Mock
    private JwtDecoder rsaDecoder;

    @Test
    void decode_ShouldUsePqcDecoder_WhenAlgIsMlDsa() {
        // Arrange
        Jwt expected = jwt("ML-DSA-65");
        String token = token("ML-DSA-65");
        when(pqcDecoder.decode(token)).thenReturn(expected);
        PqcAwareJwtDecoder decoder = new PqcAwareJwtDecoder(PqcAlgorithm.ML_DSA_65, pqcDecoder, rsaDecoder);

        // Act
        Jwt result = decoder.decode(token);

        // Assertions
        assertSame(expected, result);
        verifyNoInteractions(rsaDecoder);
    }

    @Test
    void decode_ShouldUseRsaDecoder_WhenAlgIsRs256() {
        // Arrange
        Jwt expected = jwt("RS256");
        String token = token("RS256");
        when(rsaDecoder.decode(token)).thenReturn(expected);
        PqcAwareJwtDecoder decoder = new PqcAwareJwtDecoder(PqcAlgorithm.ML_DSA_65, pqcDecoder, rsaDecoder);

        // Act
        Jwt result = decoder.decode(token);

        // Assertions
        assertSame(expected, result);
        verifyNoInteractions(pqcDecoder);
    }

    @Test
    void decode_ShouldFallBackToRsaDecoder_WhenTokenHeaderIsNotReadable() {
        // Arrange
        when(rsaDecoder.decode("garbage")).thenReturn(jwt("RS256"));
        PqcAwareJwtDecoder decoder = new PqcAwareJwtDecoder(PqcAlgorithm.ML_DSA_65, pqcDecoder, rsaDecoder);

        // Act
        decoder.decode("garbage");

        // Assertions
        verify(rsaDecoder).decode("garbage");
        verifyNoInteractions(pqcDecoder);
    }

    private String token(String alg) {
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString(("{\"alg\":\"" + alg + "\"}").getBytes(StandardCharsets.UTF_8));
        return header + ".e30.sig";
    }

    private Jwt jwt(String alg) {
        return Jwt.withTokenValue("t").header("alg", alg).claim("sub", "x").issuedAt(Instant.now()).build();
    }
}
