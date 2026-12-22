package mb.oauth2authorizationserver.service.approval;

import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.exception.BaseException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Index of all {@link ApprovalFlow} beans by their {@link ApprovalFlow#type()}.
 */
@Component
public class ApprovalFlowRegistry {

    private final Map<String, ApprovalFlow<?, ?, ?>> flows;

    public ApprovalFlowRegistry(ObjectProvider<ApprovalFlow<?, ?, ?>> flowProvider) {
        Map<String, ApprovalFlow<?, ?, ?>> byType = new LinkedHashMap<>();
        flowProvider.orderedStream().forEach(flow -> {
            if (byType.putIfAbsent(flow.type(), flow) != null) {
                throw new IllegalStateException("Duplicate approval flow type: " + flow.type());
            }
        });
        this.flows = Map.copyOf(byType);
    }

    @SuppressWarnings("unchecked")
    public ApprovalFlow<Object, Object, Object> require(String type) {
        ApprovalFlow<?, ?, ?> flow = flows.get(type);
        if (flow == null) {
            throw new BaseException(OAuth2AuthorizationServerServiceErrorCode.FLOW_TYPE_NOT_FOUND, "Unknown approval flow type: " + type);
        }
        return (ApprovalFlow<Object, Object, Object>) flow;
    }
}
