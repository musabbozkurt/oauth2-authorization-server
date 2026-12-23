package mb.oauth2authorizationserver.service.mfa;

import mb.oauth2authorizationserver.model.enums.FactorType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * What a client asks for, read from two keys of its {@code clientSettings} JSON:
 * <ul>
 *   <li>{@code mfa.factors}: comma separated factors the user may choose from, for example {@code "SMS_OTP,EMAIL_OTP"}</li>
 *   <li>{@code mfa.required}: how many different factors must pass. 0 or missing = off, 1 = 2FA, 2 or more = MFA</li>
 * </ul>
 */
public record MfaPolicy(int required, List<FactorType> factors) {

    static final String FACTORS_KEY = "mfa.factors";
    static final String REQUIRED_KEY = "mfa.required";

    public static MfaPolicy of(String clientSettingsJson, ObjectMapper objectMapper) {
        if (clientSettingsJson == null || clientSettingsJson.isBlank()) {
            return off();
        }
        JsonNode settings = objectMapper.readTree(clientSettingsJson);
        List<FactorType> factors = Arrays.stream(settings.path(FACTORS_KEY).asString("").split(","))
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .map(FactorType::valueOf)
                .distinct()
                .toList();
        int required = Math.min(settings.path(REQUIRED_KEY).asInt(0), factors.size());
        return required > 0 ? new MfaPolicy(required, factors) : off();
    }

    /**
     * Same policy read from a registered client's settings map. Missing or invalid values mean off.
     */
    public static MfaPolicy of(Map<String, Object> settings) {
        List<FactorType> factors = Arrays.stream(String.valueOf(settings.getOrDefault(FACTORS_KEY, "")).split(","))
                .map(String::strip)
                .filter(name -> !name.isEmpty())
                .map(FactorType::valueOf)
                .distinct()
                .toList();
        int required = settings.get(REQUIRED_KEY) instanceof Number number ? Math.min(number.intValue(), factors.size()) : 0;
        return required > 0 ? new MfaPolicy(required, factors) : off();
    }

    public static MfaPolicy off() {
        return new MfaPolicy(0, List.of());
    }

    public boolean enabled() {
        return required > 0;
    }
}
