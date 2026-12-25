# Post-Quantum (PQ) Token Flow

> **Scope note.** This page documents the opt-in ML-DSA token flow only. The overall assessment (transport, key
> handling, what we are not worried about) is in [POST_QUANTUM_READINESS.md](POST_QUANTUM_READINESS.md).

An **opt-in** OAuth2 flow that issues access tokens signed with **ML-DSA** (NIST FIPS 204, formerly CRYSTALS-Dilithium)
instead of RSA. It runs next to the existing flows and does not change them.

|              | Existing flow                                                             | PQ flow                                            |
|--------------|---------------------------------------------------------------------------|----------------------------------------------------|
| `grant_type` | `custom_password`, `password`, `refresh_token`, `authorization_code`, ... | `custom_password_pqc`                              |
| JWT `alg`    | `RS256`                                                                   | `ML-DSA-65` (configurable)                         |
| Public keys  | `GET /oauth2/jwks`                                                        | `GET` `pqc.jwks-path` (default `/oauth2/pqc/jwks`) |
| Enabled      | always                                                                    | only when `pqc.enabled=true`                       |

With `pqc.enabled=false` (the default) no PQ bean, endpoint or grant exists and the server behaves exactly as before.

## Why

RSA signatures can be forged by a large quantum computer. Access tokens are short-lived, so this is not urgent, but the
resource servers need a way to verify PQ tokens before the migration is forced.
This flow lets us test it end to end now. Transport protection (hybrid TLS) is a separate topic and is not part of this
change.

## Enable it

`application.yml` (or environment variables / profile):

```yaml
pqc:
  enabled: true            # default: false
  algorithm: ML-DSA-65     # ML-DSA-44 | ML-DSA-65 | ML-DSA-87
  key-directory: ./keys    # PEM key files are created here on first start
  jwks-path: /oauth2/pqc/jwks  # optional; add to security permitAll if you change it
```

Then give a client permission to use the grant. Add `custom_password_pqc` to the client's **Authorization Grant Types**
(admin UI: edit client, or the `authorization_grant_types` column). Clients without it get `unauthorized_client`.

## Use it

```bash
curl -s -u client:secret -X POST http://localhost:9000/oauth2/token \
  -d grant_type=custom_password_pqc \
  -d username=User -d password=password
```

Response is the normal OAuth2 token response. `access_token` is a JWT whose header looks like:

```json
{
  "alg": "ML-DSA-65",
  "typ": "JWT",
  "kid": "<sha256 of the public key>"
}
```

Publish/verify the key:

```bash
curl -s http://localhost:9000/oauth2/pqc/jwks
# {"keys":[{"kty":"AKP","alg":"ML-DSA-65","use":"sig","kid":"...","pub":"<base64url raw public key>"}]}
```

The JWK follows RFC 9964 (`kty=AKP`, `pub` is the raw public key). Introspection (`/oauth2/introspect`) and revocation
work as for every other token because the authorization is stored in the same `OAuth2AuthorizationService`.

## How it works

```mermaid
flowchart LR
    client[Client] -->|" grant_type=custom_password_pqc "| endpoint[/oauth2/token/]
    endpoint --> converter[PqcPasswordAuthenticationConverter]
    converter --> provider[PqcPasswordAuthenticationProvider]
    provider -->|" check user and password "| users[UserDetailsService + CustomAuthenticationService]
    provider --> generator[JwtGenerator]
    generator --> encoder[PqcJwtEncoder]
    encoder --> keys[PqcKeyService ML-DSA key pair]
    provider --> store[(OAuth2AuthorizationService)]
    resource[Resource server] -->|" verify "| decoder[PqcAwareJwtDecoder]
    decoder -->|" alg = ML-DSA-xx "| pqcDecoder[PqcJwtDecoder]
    decoder -->|" anything else "| rsaDecoder[existing RSA jwtDecoder]
    keys --> jwks[/oauth2/pqc/jwks/]
```

Classes (all in `mb.oauth2authorizationserver.config.security.pqc`, plus one controller):

| Class                                                       | Purpose                                                                                                              |
|-------------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------|
| `PqcConfig`                                                 | Spring wiring, active only when `pqc.enabled=true`.                                                                  |
| `PqcProperties`                                             | `pqc.*` settings.                                                                                                    |
| `PqcKeyService`                                             | Loads or generates the ML-DSA key pair (PKCS#8/X.509 PEM), computes the stable `kid`, builds the public JWK.         |
| `PqcJwtEncoder`                                             | Signs the JWT with the JDK `Signature` (ML-DSA). Replaces `NimbusJwtEncoder` for this flow.                          |
| `PqcJwtDecoder`                                             | Verifies ML-DSA JWTs. Pins `alg`, checks `kid`, signature and expiry.                                                |
| `PqcAwareJwtDecoder`                                        | `@Primary` decoder: routes by `alg` to the PQ decoder or the unchanged RSA decoder.                                  |
| `PqcPasswordAuthenticationToken` / `Converter` / `Provider` | The new grant (request parsing and token issuing).                                                                   |
| `PqcTokenEndpointSupport`                                   | Registers the converter and provider on the token endpoint (called from `SecurityConfig`).                           |
| `PqcConstants`, `PqcAlgorithm`                              | Constants and the supported parameter sets.                                                                          |
| `api.controller.PqcJwksController`                          | `GET` at `pqc.jwks-path` (default in {@link mb.oauth2authorizationserver.constants.PqcConstants#DEFAULT_JWKS_PATH}). |

### What changed in existing code

Only `SecurityConfig.asSecurityFilterChain`: it takes an `ObjectProvider<PqcTokenEndpointSupport>` and, if the PQ flow
is enabled, calls it after the existing converters and providers are registered. Nothing existing is removed or
reordered.

### Why it does not affect the current flow

- Everything is behind `pqc.enabled`; the default is off.
- The PQ request class is not a subclass of `CustomPasswordAuthenticationToken`, so the existing provider never sees it.
- The PQ converter returns `null` for every other `grant_type`.
- The PQ token generator is not a Spring bean, so it cannot be injected into the RSA flows by accident.
- When enabled, the only shared piece is the `JwtDecoder` bean. The PQ aware decoder is `@Primary` and delegates all
  non-ML-DSA tokens to the existing `jwtDecoder` bean.

## Behavior and limits

- **No refresh token.** The refresh grant is handled by the RSA provider and would silently downgrade the token to RSA.
  The PQ access token is short-lived; the client signs in again. Supporting PQ refresh is a follow-up.
- **No token reuse.** Every request issues a new token (the `custom_password` flow reuses an active one).
- **Scopes.** The scopes are the user's authorities that the client may use. If the request has `scope`, all of them
  must
  be in that set, otherwise `invalid_scope`.
- **Token size.** ML-DSA signatures are large. Approximate JWT size: `ML-DSA-44` 3.5 KB, `ML-DSA-65` 4.7 KB,
  `ML-DSA-87` 6.5 KB. Check these limits before using the token in cookies (4 KB), custom headers or behind proxies
  with an 8 KB header limit. Use `ML-DSA-44` if size is a problem. If the client's access token format is `REFERENCE`
  (opaque), the token is not signed at all and size is not an issue.
- **Library support.** Spring Security 7 and Nimbus JOSE do not support ML-DSA JWS yet. This flow uses the JDK 24+
  built-in provider (no Bouncy Castle). When Nimbus 11 and Spring Security add ML-DSA, replace `PqcJwtEncoder` and
  `PqcJwtDecoder` with the standard classes and remove `PqcAwareJwtDecoder`.
- **Key storage.** Keys are PEM files in `pqc.key-directory` (private key `rw-------`). For production keep the private
  key
  in a secret store or protected volume and back it up; if the files are lost, all issued PQ tokens stop validating.
  Rotation: replace the files (new `kid`); publish the old public key until old tokens expire (single key per server
  for now).

## Verifying tokens in a resource server

1. Fetch `GET /oauth2/pqc/jwks` and read the `AKP` key (`alg`, `kid`, `pub`).
2. Rebuild the public key from the raw `pub` bytes (wrap them in an X.509 `SubjectPublicKeyInfo` for the ML-DSA OID)with
   `KeyFactory.getInstance("ML-DSA")`.
3. Verify with `Signature.getInstance("ML-DSA-65")`, accept only the expected `alg`, and validate `exp`, `iss` and
   `aud`. `PqcJwtDecoder` is a ready example; extract it into a shared library when a second service needs it.
4. Alternatively keep using token introspection (`/oauth2/introspect`), which needs no PQ code in the resource server.

## Tests

| Test                                                         | Covers                                                                                        |
|--------------------------------------------------------------|-----------------------------------------------------------------------------------------------|
| `PqcKeyServiceTest`                                          | key generation, persistence, stable `kid`, JWK content                                        |
| `PqcJwtEncoderDecoderTest`                                   | round trip, tampered payload, foreign key, `alg` confusion (`none`, `RS256`, `HS256`), expiry |
| `PqcAwareJwtDecoderTest`                                     | routing between PQ and RSA decoders                                                           |
| `PqcPasswordAuthenticationConverterTest` / `...ProviderTest` | grant parsing, opt-in check, user/password/scope handling, real `JwtGenerator` + encoder      |
| `PqcConfigTest`                                              | nothing is created when disabled, everything wired when enabled                               |
| `PqcPasswordFlowIntegrationTest`                             | full flow with Spring context: token, verify, introspect, JWKS, existing RSA flow unaffected  |

```bash
mvn test -Dtest='Pqc*Test'
```
