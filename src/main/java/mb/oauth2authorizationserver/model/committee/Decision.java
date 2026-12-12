package mb.oauth2authorizationserver.model.committee;

import mb.oauth2authorizationserver.model.enums.Verdict;

public record Decision(Verdict verdict, Panel panel) {

}
