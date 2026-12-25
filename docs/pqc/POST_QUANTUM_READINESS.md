# Post-Quantum Readiness

Status: assessment, December 2026. Scope: this service. It covers the concerns, the fixes, and the topics we are not
worried about. The ML-DSA token flow itself is documented in [README.md](README.md).

## Actions

1. JDK 27 is in use, so hybrid TLS (`X25519MLKEM768`) is on by default. Verify the handshake (see Fixes, step 2).
   JDK 27 is not an LTS release: decide between staying on 27 and moving to JDK 25.0.5 or later, which has the same
   hybrid TLS (see [JDK 25 vs 27](#jdk-25-vs-27)).
2. Replace the Java-serialized, unencrypted RSA key file (`SecurityUtils.loadOrGenerateRsa`) with a PEM file whose
   private key is encrypted with AES-256-GCM (password from a secret store), or read the key from Vault.
3. Prefer reference (opaque) tokens with introspection for clients that do not need a signed JWT.
4. Keep `pqc.enabled=false` unless a client needs ML-DSA signed JWTs and can verify them.

## Threat model in one minute

| Threat                                                                                        | Applies to                                               | Urgency                                                                          |
|-----------------------------------------------------------------------------------------------|----------------------------------------------------------|----------------------------------------------------------------------------------|
| Harvest now, decrypt later (recorded TLS traffic is decrypted once a quantum computer exists) | Anything sent over the wire: passwords, tokens, sessions | **High**, fix first                                                              |
| Signature forgery (RSA/ECDSA broken by a quantum computer)                                    | JWT signing keys                                         | **Medium**: only matters once such a computer exists, and tokens are short-lived |
| Break of symmetric crypto or hashes                                                           | AES-256, SHA-256, BCrypt, PBKDF2                         | **None**: still safe with current key sizes                                      |

## Current state

| Area                   | State                                                   |
|------------------------|---------------------------------------------------------|
| JDK                    | 27                                                      |
| TLS key exchange       | Hybrid ML-KEM built in (JEP 527), on by default         |
| JWT signing            | RS256, plus the opt-in ML-DSA flow (`pqc.enabled`)      |
| RSA key file           | Java-serialized, unencrypted                            |
| PQ key files           | PEM files in `pqc.key-directory`                        |
| Algorithm configurable | `pqc.algorithm` (`ML-DSA-44`, `ML-DSA-65`, `ML-DSA-87`) |

## JDK 25 vs 27

Both versions have the building blocks. The practical differences are support, TLS and the key encoding.

| Topic                                                      | JDK 25 (LTS)                           | JDK 27 (non-LTS)                                                                         |
|------------------------------------------------------------|----------------------------------------|------------------------------------------------------------------------------------------|
| ML-KEM and ML-DSA (`KeyPairGenerator`, `Signature`, `KEM`) | Yes (since JDK 24, JEP 496 and 497)    | Yes                                                                                      |
| Hybrid TLS 1.3 (`X25519MLKEM768`)                          | Only from 25.0.5 (backport of JEP 527) | Yes, JEP 527, on by default                                                              |
| Hybrid TLS in older updates                                | No: key exchange is classical only     | Not applicable                                                                           |
| Default ML-KEM and ML-DSA private key encoding (PKCS#8)    | `expandedKey`                          | `seed` (RFC 9935 and RFC 9881). Keys written by 27 are not read by older JDKs by default |
| PEM API (`PEMEncoder`, `PEMDecoder`)                       | Preview (JEP 470)                      | Still preview (third preview, JEP 538), needs `--enable-preview`                         |
| HPKE (RFC 9180), ML-DSA signed JARs                        | No                                     | Yes (added in JDK 26)                                                                    |
| Support window                                             | Long-term updates                      | Updates until the next release (about six months after GA, 15 Sep 2026)                  |

What this means for this service:

- **TLS is not a reason to prefer 27.** JDK 25.0.5 or later gives the same default hybrid key exchange. Choose the JDK
  for support policy, not for post-quantum TLS.
- **The ML-DSA flow works on both** (it needs JDK 24 or later). Nothing in `PqcKeyService` needs 27.
- **Key files are not portable downwards.** `PqcKeyService` stores the private key as PKCS#8. A key generated on JDK 27
  uses the `seed` format by default and a JDK 25 start may fail to load it (a rollback, a mixed fleet, or a shared key
  volume). Keys generated on 25 load on 27. If keys must stay readable by older JDKs, set
  `jdk.mldsa.pkcs8.encoding=expandedKey` (security or system property) before generating them.
- **Do not build on the PEM API yet.** It is preview in both versions. Keep PEM handling in the existing code and
  revisit when the API is final.
- **A non-LTS runtime needs a rebuild cadence.** Each new release replaces the previous one within about six months, so
  base images, Maven `java.version` and CI need a regular upgrade slot. An LTS release avoids that.

## Concerns

1. **Transport.** Hops to this service may be plain `http://` (for example behind an API gateway), so protection
   depends on the ingress or service mesh. It must support `X25519MLKEM768`.
2. **JWT signatures** are RSA, or ML-DSA in the opt-in flow. Spring Security and Nimbus cannot verify ML-DSA JWS yet,
   so every verifier of an ML-DSA token needs custom decoder code.
3. **Key handling.** The RSA key file is unencrypted and Java-serialized. PQ private keys are PEM files on disk.
4. **JDK choice.** JDK 27 is non-LTS, and it writes ML-DSA private keys in the `seed` format that older JDKs may not
   read (see [JDK 25 vs 27](#jdk-25-vs-27)).

## Fixes (in order)

1. **Run JDK 27, or JDK 25.0.5 or later.** Both have hybrid TLS built in. Never run a JDK 25 update older than
   25.0.5 where hybrid TLS is expected. Pin the exact JDK version in the Dockerfile and CI, and keep
   `jdk.mldsa.pkcs8.encoding=expandedKey` if PQ keys must stay readable by older JDKs.
2. **Check every TLS termination point** (ingress, mesh, load balancer) for `X25519MLKEM768` support. Verify with
   `-Djavax.net.debug=ssl:handshake` and look for `x25519mlkem768` in the `ServerHello` `key_share`.
3. **Use reference (opaque) tokens and introspection** where a signed JWT is not required (per-client
   `accessTokenFormat=REFERENCE`). Resource servers then need no PQ code and the introspection call is protected by
   hybrid TLS.
4. **Harden the key loader:** encrypted PEM (AES-256-GCM) or Vault, never a serialized file.
5. Enable `pqc.enabled=true` only for clients that need signed PQ JWTs and can verify them.

## Suggestions (later)

- When Nimbus 11 and Spring Security support ML-DSA JWS, replace `PqcJwtEncoder`, `PqcJwtDecoder` and
  `PqcAwareJwtDecoder` with the standard classes.
- Write down a rotation procedure for PQ keys with an overlap window (publish the old public key until old tokens
  expire).
- Re-run this assessment when the JDK, Spring Security or the mesh changes.
- When the PEM API is final (it is a third preview in JDK 27), use it for the encrypted key PEM instead of custom code.
- Add a startup check or a test that loads the PQ key file with the JDK used in production, so an encoding mismatch
  after a JDK change is found before the first token request.

## Not worried about (and why)

| Topic                                                  | Reason                                                                                 |
|--------------------------------------------------------|----------------------------------------------------------------------------------------|
| AES-256-GCM, SHA-256, PBKDF2, BCrypt                   | Symmetric and hash algorithms: quantum attacks only halve strength, 256-bit stays safe |
| Short-lived access tokens (RS256)                      | Nothing confidential to harvest, and they expire before forgery is realistic           |
| Kyber, field-level or payload encryption               | Not needed: data is encrypted with AES-256 and a managed key, not to a public key      |
| Bouncy Castle, `pqc-starter-lib`                       | JDK 24+ has ML-KEM and ML-DSA natively                                                 |
| Hand-rolled `DILITHIUM3` JWTs                          | Non-standard. The flow uses `ML-DSA-65` with an RFC 9964 `AKP` JWK                     |
| Document signing, loan agreements, CI artifact signing | Not part of this service                                                               |

## Open questions

- Which resource servers verify tokens through the JWKS? They stay on RSA until moved to introspection.
- Who owns the PQ capability of the ingress and the mesh?
- Stay on JDK 27 (non-LTS, regular upgrades) or move to JDK 25.0.5 or later (LTS)? PQ TLS is the same on both.
- Do the database, Redis and LDAP connections need hybrid TLS too? Their servers must support it first.

## References

- [JEP 527: Post-Quantum Hybrid Key Exchange for TLS 1.3](https://openjdk.org/jeps/527) (JDK 27)
- [JDK-8377391: release note and backports of JEP 527](https://bugs.openjdk.org/browse/JDK-8377391) (25.0.5, 21.0.14,
  17.0.22)
- [JEP 496 (ML-KEM)](https://openjdk.org/jeps/496) and [JEP 497 (ML-DSA)](https://openjdk.org/jeps/497) (JDK 24)
- [JEP 538: PEM Encodings of Cryptographic Objects (Third Preview)](https://openjdk.org/jeps/538) (JDK 27)
- [JDK 27 release notes](https://www.oracle.com/java/technologies/javase/27-relnote-issues.html): ML-KEM and ML-DSA
  private key encoding change (`jdk.mlkem.pkcs8.encoding`, `jdk.mldsa.pkcs8.encoding`)
- [InfoQ: Post-Quantum Cryptography in Spring Boot](https://www.infoq.com/articles/pqc-in-spring-boot/)
- [Preparing for the Quantum Future: Implementing Post-Quantum Cryptography with Spring Boot](https://master-spring-ter.medium.com/preparing-for-the-quantum-future-implementing-post-quantum-cryptography-with-spring-boot-c79740b60a11)
- [Post-Quantum Security in Spring Boot: A Quick Breakdown of What Matters](https://pankajtechblogs.dev/post-quantum-security-in-spring-boot-a-quick-breakdown-of-what-matters-c310a9821b25)
