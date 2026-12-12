package mb.oauth2authorizationserver.service.ai.impl;

import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.model.committee.CommitteeTopic;
import mb.oauth2authorizationserver.service.ai.CommitteeTopicService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

@Service
public class JsonCommitteeTopicService implements CommitteeTopicService {

    private final List<CommitteeTopic> topics;

    public JsonCommitteeTopicService(JsonMapper jsonMapper, @Value("${app.committee.topics:classpath:committee/topics.json}") Resource topicsJson) {
        try (InputStream in = topicsJson.getInputStream()) {
            this.topics = List.copyOf(jsonMapper.readValue(in, new TypeReference<List<CommitteeTopic>>() {
            }));
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read committee topics from " + topicsJson, e);
        }
    }

    @Override
    public List<CommitteeTopic> findAll() {
        return topics;
    }

    @Override
    public CommitteeTopic get(String topicId) {
        return topics.stream()
                .filter(topic -> topic.id().equals(topicId))
                .findFirst()
                .orElseThrow(() -> new BaseException(OAuth2AuthorizationServerServiceErrorCode.COMMITTEE_TOPIC_NOT_FOUND, "Committee topic not found: " + topicId, List.of(topicId)));
    }
}
