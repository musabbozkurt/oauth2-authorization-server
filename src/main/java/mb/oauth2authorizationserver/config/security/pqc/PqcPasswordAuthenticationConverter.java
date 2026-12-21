package mb.oauth2authorizationserver.config.security.pqc;

import jakarta.servlet.http.HttpServletRequest;
import mb.oauth2authorizationserver.constants.PqcConstants;
import mb.oauth2authorizationserver.constants.ServiceConstants;
import mb.oauth2authorizationserver.utils.SecurityUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.web.authentication.AuthenticationConverter;
import org.springframework.util.MultiValueMap;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Converts a token endpoint request with {@code grant_type=custom_password_pqc} into a
 * {@link PqcPasswordAuthenticationToken}.
 *
 * <p>Requests with any other {@code grant_type} are ignored (returns {@code null}) so the other converters of the
 * token endpoint keep working exactly as before.</p>
 *
 * <p>Expected form parameters: {@code grant_type}, {@code username}, {@code password} and optionally
 * {@code scope}. Each parameter may appear only once.</p>
 */
public final class PqcPasswordAuthenticationConverter implements AuthenticationConverter {

    /**
     * Builds the authentication request.
     *
     * @param request the token endpoint request
     * @return the PQ authentication request, or {@code null} if the grant type is not {@code custom_password_pqc}
     * @throws OAuth2AuthenticationException {@code invalid_request} if a required parameter is missing or repeated
     */
    @Nullable
    @Override
    public Authentication convert(HttpServletRequest request) {
        if (!PqcConstants.GRANT_TYPE.equals(request.getParameter(OAuth2ParameterNames.GRANT_TYPE))) {
            return null;
        }

        MultiValueMap<String, String> parameters = SecurityUtils.getParameters(request);

        String scope = parameters.getFirst(OAuth2ParameterNames.SCOPE);
        if (StringUtils.hasText(scope) && hasMultipleValues(parameters, OAuth2ParameterNames.SCOPE)) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_REQUEST);
        }
        requireSingleValue(parameters, ServiceConstants.USERNAME);
        requireSingleValue(parameters, ServiceConstants.PASSWORD);

        Set<String> requestedScopes = StringUtils.hasText(scope) ? new HashSet<>(Arrays.asList(StringUtils.delimitedListToStringArray(scope, " "))) : Set.of();

        Map<String, Object> additionalParameters = new HashMap<>();
        parameters.forEach((key, value) -> {
            if (!key.equals(OAuth2ParameterNames.GRANT_TYPE) && !key.equals(OAuth2ParameterNames.SCOPE)) {
                additionalParameters.put(key, value.getFirst());
            }
        });

        Authentication clientPrincipal = SecurityContextHolder.getContext().getAuthentication();
        if (clientPrincipal == null) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_CLIENT);
        }
        return new PqcPasswordAuthenticationToken(clientPrincipal, requestedScopes, additionalParameters);
    }

    private void requireSingleValue(MultiValueMap<String, String> parameters, String name) {
        if (!StringUtils.hasText(parameters.getFirst(name)) || hasMultipleValues(parameters, name)) {
            throw new OAuth2AuthenticationException(OAuth2ErrorCodes.INVALID_REQUEST);
        }
    }

    private boolean hasMultipleValues(MultiValueMap<String, String> parameters, String name) {
        List<String> values = parameters.get(name);
        return values == null || values.size() != 1;
    }
}
