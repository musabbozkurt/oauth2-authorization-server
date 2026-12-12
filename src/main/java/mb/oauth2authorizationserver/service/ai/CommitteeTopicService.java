package mb.oauth2authorizationserver.service.ai;

import mb.oauth2authorizationserver.model.committee.CommitteeTopic;

import java.util.List;

/**
 * Source of review topics. The default implementation reads an internal JSON file;
 * another implementation can read them from a database table.
 */
public interface CommitteeTopicService {

    List<CommitteeTopic> findAll();

    /**
     * @throws mb.oauth2authorizationserver.exception.BaseException when the topic does not exist
     */
    CommitteeTopic get(String topicId);
}
