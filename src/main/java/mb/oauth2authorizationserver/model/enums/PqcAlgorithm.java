package mb.oauth2authorizationserver.model.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

/**
 * Supported ML-DSA parameter sets (NIST FIPS 204).
 *
 * <p>The same name is used as the JOSE {@code alg} value (RFC 9964) and as the JDK {@link java.security.Signature}
 * / {@link java.security.KeyPairGenerator} algorithm name (available since JDK 24, JEP 497).</p>
 *
 * <p>Larger parameter sets are stronger but produce larger signatures, which makes the JWT larger:</p>
 * <ul>
 *   <li>{@code ML-DSA-44}: signature 2420 bytes, JWT about 3.5 KB</li>
 *   <li>{@code ML-DSA-65}: signature 3309 bytes, JWT about 4.7 KB (default)</li>
 *   <li>{@code ML-DSA-87}: signature 4627 bytes, JWT about 6.5 KB</li>
 * </ul>
 */
@Getter
@RequiredArgsConstructor
public enum PqcAlgorithm {

    ML_DSA_44("ML-DSA-44"),
    ML_DSA_65("ML-DSA-65"),
    ML_DSA_87("ML-DSA-87");

    /**
     * Algorithm name, used both as JOSE {@code alg} and as JDK algorithm name.
     */
    private final String algorithmName;

    /**
     * Resolves an algorithm by its name, ignoring case.
     *
     * @param name the configured name, for example {@code ML-DSA-65}
     * @return the matching algorithm
     * @throws IllegalArgumentException if the name is not a supported ML-DSA parameter set
     */
    public static PqcAlgorithm fromName(String name) {
        return Arrays.stream(values())
                .filter(algorithm -> algorithm.algorithmName.equalsIgnoreCase(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unsupported PQC algorithm: %s. Supported: ML-DSA-44, ML-DSA-65, ML-DSA-87".formatted(name)));
    }
}
