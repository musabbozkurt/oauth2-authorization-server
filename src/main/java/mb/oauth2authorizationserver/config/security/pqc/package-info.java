/**
 * Opt-in post-quantum (PQ) token flow.
 *
 * <p>Everything in this package is inactive unless {@code pqc.enabled=true}. It adds a separate OAuth2 grant type
 * ({@link mb.oauth2authorizationserver.constants.PqcConstants#GRANT_TYPE}) that issues access tokens signed
 * with ML-DSA (FIPS 204) instead of RSA. The existing flows ({@code custom_password}, {@code refresh_token},
 * {@code authorization_code}, JWT bearer) are not changed.</p>
 *
 * <p>See {@code docs/pqc/README.md} for the design, configuration and usage.</p>
 */
@NullMarked
package mb.oauth2authorizationserver.config.security.pqc;

import org.jspecify.annotations.NullMarked;
