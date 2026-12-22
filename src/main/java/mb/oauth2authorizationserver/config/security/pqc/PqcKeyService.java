package mb.oauth2authorizationserver.config.security.pqc;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import mb.oauth2authorizationserver.constants.PqcConstants;
import mb.oauth2authorizationserver.model.enums.PqcAlgorithm;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Owns the ML-DSA key pair used to sign and verify post-quantum tokens.
 *
 * <p>On start the key pair is loaded from {@code <key-directory>/pqc-<algorithm>-private.pem} and
 * {@code ...-public.pem}. If the files do not exist a new key pair is generated with the JDK built-in provider and
 * written to the same files, so the key (and its {@code kid}) survives restarts. Keys are stored as standard
 * PKCS#8 / X.509 PEM, not as Java serialized objects.</p>
 *
 * <p>The {@code kid} is the Base64URL encoded SHA-256 digest of the X.509 encoded public key, so it is stable for a
 * given key and changes automatically when the key is rotated.</p>
 *
 * <p>In production the private key file must be protected (the file is created with owner-only permissions where
 * the file system supports it) or provided from a secret store.</p>
 */
@Slf4j
public final class PqcKeyService {

    private static final Base64.Encoder URL_ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final int PEM_LINE_LENGTH = 64;
    private static final String PRIVATE_KEY_LABEL = "PRIVATE KEY";
    private static final String PUBLIC_KEY_LABEL = "PUBLIC KEY";

    @Getter
    private final PqcAlgorithm algorithm;

    @Getter
    private final PublicKey publicKey;

    @Getter
    private final PrivateKey privateKey;

    @Getter
    private final String keyId;

    /**
     * Loads the key pair from {@code keyDirectory}, or generates and stores a new one when none exists.
     *
     * @param algorithm    the ML-DSA parameter set
     * @param keyDirectory directory where the PEM files are kept
     */
    public PqcKeyService(PqcAlgorithm algorithm, Path keyDirectory) {
        this.algorithm = algorithm;
        String baseName = "pqc-" + algorithm.getAlgorithmName().toLowerCase(Locale.ROOT);
        Path privateFile = keyDirectory.resolve(baseName + "-private.pem");
        Path publicFile = keyDirectory.resolve(baseName + "-public.pem");

        KeyPair keyPair;
        try {
            if (Files.exists(privateFile) && Files.exists(publicFile)) {
                keyPair = load(algorithm, privateFile, publicFile);
                log.info("Loaded PQC signing key ({}) from {}", algorithm.getAlgorithmName(), keyDirectory);
            } else {
                keyPair = generate(algorithm);
                store(keyPair, keyDirectory, privateFile, publicFile);
                log.info("Generated new PQC signing key ({}) in {}", algorithm.getAlgorithmName(), keyDirectory);
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read or write the PQC key files in " + keyDirectory, e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not create the PQC key pair for " + algorithm.getAlgorithmName(), e);
        }
        this.publicKey = keyPair.getPublic();
        this.privateKey = keyPair.getPrivate();
        this.keyId = computeKeyId(publicKey);
    }

    private static KeyPair generate(PqcAlgorithm algorithm) throws GeneralSecurityException {
        return KeyPairGenerator.getInstance(algorithm.getAlgorithmName()).generateKeyPair();
    }

    private static KeyPair load(PqcAlgorithm algorithm, Path privateFile, Path publicFile) throws IOException, GeneralSecurityException {
        KeyFactory keyFactory = KeyFactory.getInstance(algorithm.getAlgorithmName());
        PrivateKey privateKey = keyFactory.generatePrivate(new PKCS8EncodedKeySpec(readPem(privateFile, PRIVATE_KEY_LABEL)));
        PublicKey publicKey = keyFactory.generatePublic(new X509EncodedKeySpec(readPem(publicFile, PUBLIC_KEY_LABEL)));
        return new KeyPair(publicKey, privateKey);
    }

    private static void store(KeyPair keyPair, Path directory, Path privateFile, Path publicFile) throws IOException {
        Files.createDirectories(directory);
        Files.writeString(privateFile, toPem(PRIVATE_KEY_LABEL, keyPair.getPrivate().getEncoded()), StandardCharsets.US_ASCII);
        Files.writeString(publicFile, toPem(PUBLIC_KEY_LABEL, keyPair.getPublic().getEncoded()), StandardCharsets.US_ASCII);
        try {
            Files.setPosixFilePermissions(privateFile, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException _) {
            log.warn("File system does not support POSIX permissions, protect {} manually", privateFile);
        }
    }

    private static String toPem(String label, byte[] der) {
        String base64 = Base64.getEncoder().encodeToString(der);
        StringBuilder pem = new StringBuilder("-----BEGIN ").append(label).append("-----\n");
        for (int i = 0; i < base64.length(); i += PEM_LINE_LENGTH) {
            pem.append(base64, i, Math.min(i + PEM_LINE_LENGTH, base64.length())).append('\n');
        }
        return pem.append("-----END ").append(label).append("-----\n").toString();
    }

    private static byte[] readPem(Path file, String label) throws IOException {
        String body = Files.readString(file, StandardCharsets.US_ASCII)
                .replace("-----BEGIN " + label + "-----", "")
                .replace("-----END " + label + "-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(body);
    }

    private static String computeKeyId(PublicKey publicKey) {
        try {
            return URL_ENCODER.encodeToString(MessageDigest.getInstance("SHA-256").digest(publicKey.getEncoded()));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    /**
     * Extracts the raw public key bytes from a DER encoded {@code SubjectPublicKeyInfo}.
     *
     * <p>Structure: {@code SEQUENCE { SEQUENCE { algorithm OID }, BIT STRING { raw key } }}. RFC 9964 publishes the
     * raw key (the content of the BIT STRING), not the whole X.509 structure.</p>
     */
    private static byte[] rawPublicKey(byte[] spki) {
        int[] outer = readHeader(spki, 0, 0x30);
        int[] algorithmIdentifier = readHeader(spki, outer[0], 0x30);
        int bitStringStart = algorithmIdentifier[0] + algorithmIdentifier[1];
        int[] bitString = readHeader(spki, bitStringStart, 0x03);
        // The first BIT STRING byte is the number of unused bits, always 0 for these keys.
        return Arrays.copyOfRange(spki, bitString[0] + 1, bitString[0] + bitString[1]);
    }

    /**
     * Reads one DER tag-length header.
     *
     * @return {@code [contentStart, contentLength]}
     */
    private static int[] readHeader(byte[] der, int offset, int expectedTag) {
        if ((der[offset] & 0xFF) != expectedTag) {
            throw new IllegalStateException("Unexpected DER tag 0x%02x at offset %d".formatted(der[offset], offset));
        }
        int lengthByte = der[offset + 1] & 0xFF;
        if (lengthByte < 0x80) {
            return new int[]{offset + 2, lengthByte};
        }
        int lengthBytes = lengthByte & 0x7F;
        int length = 0;
        for (int i = 0; i < lengthBytes; i++) {
            length = (length << 8) | (der[offset + 2 + i] & 0xFF);
        }
        return new int[]{offset + 2 + lengthBytes, length};
    }

    /**
     * Builds the public JWK of this key (RFC 9964): {@code kty=AKP}, {@code alg}, {@code use=sig}, {@code kid} and
     * {@code pub} (Base64URL of the raw public key). The private key is never included.
     *
     * @return the JWK as an ordered map ready to be serialized to JSON
     */
    public Map<String, Object> toPublicJwk() {
        Map<String, Object> jwk = new LinkedHashMap<>();
        jwk.put("kty", PqcConstants.JWK_KEY_TYPE);
        jwk.put("alg", algorithm.getAlgorithmName());
        jwk.put("use", "sig");
        jwk.put("kid", keyId);
        jwk.put("pub", URL_ENCODER.encodeToString(rawPublicKey(publicKey.getEncoded())));
        return jwk;
    }

    /**
     * Builds the JWK Set document served by the PQ JWKS endpoint.
     *
     * @return a map with a single {@code keys} entry
     */
    public Map<String, Object> toJwkSet() {
        return Map.of("keys", List.of(toPublicJwk()));
    }
}
