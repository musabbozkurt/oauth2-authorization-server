package mb.oauth2authorizationserver.service.mfa;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.config.security.service.CustomAuthenticationService;
import mb.oauth2authorizationserver.config.security.service.UserLoginAttemptService;
import mb.oauth2authorizationserver.data.entity.Client;
import mb.oauth2authorizationserver.data.entity.SecurityUser;
import mb.oauth2authorizationserver.data.repository.ClientRepository;
import mb.oauth2authorizationserver.data.repository.UserRepository;
import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.model.enums.FactorType;
import mb.oauth2authorizationserver.model.enums.LoginStatus;
import org.redisson.api.RAtomicLong;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.BAD_CREDENTIALS;
import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.MFA_CHALLENGE_INVALID;
import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.MFA_CODE_EXPIRED;
import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.MFA_CODE_INVALID;
import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.MFA_FACTOR_NOT_ALLOWED;
import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.MFA_NOT_REQUIRED;
import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.MFA_RESEND_TOO_SOON;
import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.MFA_TICKET_INVALID;
import static mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode.MFA_TOO_MANY_ATTEMPTS;

/**
 * Multi-factor sign-in that runs next to the existing logins and does not change them.
 *
 * <ol>
 *   <li>{@link #start}: password is checked, the client policy is read, a challenge is created.</li>
 *   <li>{@link #send}: a one-time code goes to the user for one allowed factor.</li>
 *   <li>{@link #verify}: the code is checked. After {@code required} different factors a single-use ticket is returned.</li>
 *   <li>{@link #validateTicket}: the relying application exchanges the ticket for the verified username, once.</li>
 * </ol>
 * All state is in Redis with a TTL. Codes are stored hashed, compared in constant time and can be used once.
 */
@Service
@RequiredArgsConstructor
public class MfaService {

    private static final String PREFIX = "mfa:";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String CHALLENGE = "challenge";

    private final RedissonClient redisson;
    private final ClientRepository clientRepository;
    private final UserRepository userRepository;
    private final CustomAuthenticationService authenticationService;
    private final UserLoginAttemptService loginAttemptService;
    private final OtpSender otpSender;
    private final ObjectMapper objectMapper;

    @Value("${mfa.code-ttl:PT3M}")
    private Duration codeTtl;

    @Value("${mfa.challenge-ttl:PT10M}")
    private Duration challengeTtl;

    @Value("${mfa.ticket-ttl:PT5M}")
    private Duration ticketTtl;

    @Value("${mfa.resend-cooldown:PT30S}")
    private Duration resendCooldown;

    @Value("${mfa.max-attempts:3}")
    private int maxAttempts;

    private static String key(String kind, String id) {
        return PREFIX + kind + ":" + id;
    }

    private static String key(String kind, String id, FactorType factor) {
        return key(kind, id) + ":" + factor;
    }

    private static String newId() {
        return UUID.randomUUID().toString();
    }

    private static String hash(String challengeId, FactorType factor, String code) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((challengeId + factor + code).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public Challenge start(String clientId, String username, String password) {
        Client client = clientRepository.findByClientId(clientId)
                .orElseThrow(() -> new BaseException(MFA_NOT_REQUIRED, List.of(clientId)));
        MfaPolicy policy = MfaPolicy.of(client.getClientSettings(), objectMapper);
        if (!policy.enabled()) {
            throw new BaseException(MFA_NOT_REQUIRED, List.of(clientId));
        }

        SecurityUser user = checkPassword(username, password);

        State state = new State(user.getUsername(), clientId, policy.required(), policy.factors(), List.of());
        String challengeId = newId();
        save(challengeId, state);
        return new Challenge(challengeId, state.required(), state.allowed());
    }

    public void send(String challengeId, FactorType factor) {
        State state = load(challengeId);
        requireUsable(state, factor);

        if (!bucket(key("cooldown", challengeId, factor)).setIfAbsent("1", resendCooldown)) {
            throw new BaseException(MFA_RESEND_TOO_SOON);
        }

        String code = "%06d".formatted(RANDOM.nextInt(1_000_000));
        bucket(key("code", challengeId, factor)).set(hash(challengeId, factor, code), codeTtl);
        otpSender.send(userRepository.findByUsername(state.username()).orElseThrow(() -> new BaseException(MFA_CHALLENGE_INVALID)), factor, code);
    }

    public Progress verify(String challengeId, FactorType factor, String code) {
        State state = load(challengeId);
        requireUsable(state, factor);

        RAtomicLong attempts = redisson.getAtomicLong(key("attempts", challengeId));
        long tried = attempts.incrementAndGet();
        attempts.expire(challengeTtl);
        if (tried > maxAttempts) {
            bucket(key(CHALLENGE, challengeId)).delete();
            throw new BaseException(MFA_TOO_MANY_ATTEMPTS);
        }

        RBucket<String> codeBucket = bucket(key("code", challengeId, factor));
        String expected = codeBucket.get();
        if (expected == null) {
            throw new BaseException(MFA_CODE_EXPIRED);
        }
        boolean matches = code != null && MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), hash(challengeId, factor, code).getBytes(StandardCharsets.UTF_8));
        // delete() is true for one caller only, so a code can never pass twice
        if (!matches || !codeBucket.delete()) {
            throw new BaseException(MFA_CODE_INVALID);
        }

        List<FactorType> used = new ArrayList<>(state.used());
        used.add(factor);
        State next = new State(state.username(), state.clientId(), state.required(), state.allowed(), used);
        if (used.size() < next.required()) {
            save(challengeId, next);
            return new Progress(false, null, remaining(next));
        }

        bucket(key(CHALLENGE, challengeId)).delete();
        redisson.getAtomicLong(key("attempts", challengeId)).delete();
        String ticket = newId();
        bucket(key("ticket", ticket)).set(state.clientId() + ":" + state.username(), ticketTtl);
        return new Progress(true, ticket, List.of());
    }

    /**
     * Single use. The ticket must belong to the client that asks.
     *
     * @return the username that passed all factors
     */
    public String validateTicket(String clientId, String ticket) {
        String value = bucket(key("ticket", ticket)).getAndDelete();
        String prefix = clientId + ":";
        if (value == null || !value.startsWith(prefix)) {
            throw new BaseException(MFA_TICKET_INVALID);
        }
        return value.substring(prefix.length());
    }

    private SecurityUser checkPassword(String username, String password) {
        SecurityUser user = userRepository.findByUsername(username).orElse(null);
        if (user == null || !user.isEnabled() || !user.isAccountNonLocked() || password == null) {
            throw new BaseException(BAD_CREDENTIALS);
        }
        if (!authenticationService.authenticate(password, user)) {
            loginAttemptService.addToUserLoginAttempt(user, LoginStatus.FAILURE);
            throw new BaseException(BAD_CREDENTIALS);
        }
        return user;
    }

    private void requireUsable(State state, FactorType factor) {
        if (!remaining(state).contains(factor)) {
            throw new BaseException(MFA_FACTOR_NOT_ALLOWED, List.of(factor));
        }
    }

    private List<FactorType> remaining(State state) {
        return state.allowed().stream().filter(factor -> !state.used().contains(factor)).toList();
    }

    private State load(String challengeId) {
        String json = bucket(key(CHALLENGE, challengeId)).get();
        if (json == null) {
            throw new BaseException(MFA_CHALLENGE_INVALID);
        }
        return objectMapper.readValue(json, State.class);
    }

    private void save(String challengeId, State state) {
        bucket(key(CHALLENGE, challengeId)).set(objectMapper.writeValueAsString(state), challengeTtl);
    }

    private RBucket<String> bucket(String key) {
        return redisson.getBucket(key, StringCodec.INSTANCE);
    }

    /**
     * @param factors the factors that can still be used
     */
    public record Challenge(String challengeId, int required, List<FactorType> factors) {
    }

    /**
     * @param ticket  set when all required factors passed, otherwise null
     * @param factors the factors that can still be used
     */
    public record Progress(boolean done, String ticket, List<FactorType> factors) {
    }

    private record State(String username, String clientId, int required, List<FactorType> allowed,
                         List<FactorType> used) {
    }
}
