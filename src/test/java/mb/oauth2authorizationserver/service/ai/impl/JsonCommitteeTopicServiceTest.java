package mb.oauth2authorizationserver.service.ai.impl;

import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.model.committee.CommitteeTopic;
import mb.oauth2authorizationserver.model.committee.Decision;
import mb.oauth2authorizationserver.model.committee.Panel;
import mb.oauth2authorizationserver.model.committee.Review;
import mb.oauth2authorizationserver.model.committee.ReviewerScore;
import mb.oauth2authorizationserver.model.enums.Verdict;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JsonCommitteeTopicServiceTest {

    private static final String CUSTOM = """
            [{"id":"blog","name":"Blog","context":"ctx","acceptAt":4.0,"rejectAt":2.0,
              "reviewers":[{"name":"clarity","question":"is it clear?"}]}]
            """;

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void findAll_ShouldReturnBuiltInTopics_WhenDefaultResourceIsUsed() {
        // Arrange
        JsonCommitteeTopicService service = new JsonCommitteeTopicService(jsonMapper, new ClassPathResource("committee/topics.json"));

        // Act
        List<CommitteeTopic> topics = service.findAll();

        // Assertions
        assertThat(topics).extracting(CommitteeTopic::id).containsExactly("talk", "pull-request", "job-application", "feature-proposal", "access-request");
    }

    @Test
    void get_ShouldEnableDatabaseOnlyForAccessRequest_WhenDefaultResourceIsUsed() {
        // Arrange
        JsonCommitteeTopicService service = new JsonCommitteeTopicService(jsonMapper, new ClassPathResource("committee/topics.json"));

        // Act
        List<CommitteeTopic> topics = service.findAll();

        // Assertions
        assertThat(topics).filteredOn(CommitteeTopic::useDatabase).extracting(CommitteeTopic::id).containsExactly("access-request");
    }

    @Test
    void get_ShouldReturnTopic_WhenLoadedFromCustomResource() {
        // Arrange
        JsonCommitteeTopicService service = new JsonCommitteeTopicService(jsonMapper, new ByteArrayResource(CUSTOM.getBytes()));

        // Act
        CommitteeTopic topic = service.get("blog");

        // Assertions
        assertThat(topic.reviewers()).singleElement().satisfies(r -> assertThat(r.name()).isEqualTo("clarity"));
        assertThat(topic.rejectAt()).isEqualTo(2.0);
    }

    @Test
    void get_ShouldThrowNotFound_WhenTopicIsUnknown() {
        // Arrange
        JsonCommitteeTopicService service = new JsonCommitteeTopicService(jsonMapper, new ByteArrayResource(CUSTOM.getBytes()));

        // Act
        // Assertions
        assertThatThrownBy(() -> service.get("nope"))
                .isInstanceOfSatisfying(BaseException.class, e -> assertThat(e.getErrorCode()).isEqualTo(OAuth2AuthorizationServerServiceErrorCode.COMMITTEE_TOPIC_NOT_FOUND));
    }

    @Test
    void constructor_ShouldFail_WhenJsonIsInvalid() {
        // Arrange
        ByteArrayResource invalid = new ByteArrayResource("{\"not\":\"a list\"}".getBytes());

        // Act
        // Assertions
        assertThatThrownBy(() -> new JsonCommitteeTopicService(jsonMapper, invalid)).isInstanceOf(MismatchedInputException.class);
    }

    @ParameterizedTest
    @CsvSource({"5,5,4,ACCEPTED", "4,4,4,ACCEPTED", "1,2,3,REJECTED", "2,3,2,REJECTED", "4,3,3,ORGANIZER_DECIDES", "3,3,3,ORGANIZER_DECIDES"})
    void decide_ShouldApplyThresholds_WhenAverageScoreVaries(int a, int b, int c, Verdict expected) {
        // Arrange
        CommitteeTopic topic = new CommitteeTopic("t", "T", "ctx", 4.0, 2.5, List.of());
        Panel panel = new Panel(List.of(score(a), score(b), score(c)));

        // Act
        Decision decision = topic.decide(panel);

        // Assertions
        assertThat(decision.verdict()).isEqualTo(expected);
        assertThat(decision.panel()).isSameAs(panel);
    }

    private ReviewerScore score(int value) {
        return new ReviewerScore("r", new Review(value, "s", "c"));
    }
}
