package mb.oauth2authorizationserver.service.ai.impl;

import mb.oauth2authorizationserver.api.response.ReviewResponse;
import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.model.committee.CommitteeTopic;
import mb.oauth2authorizationserver.model.committee.Submission;
import mb.oauth2authorizationserver.model.enums.Verdict;
import mb.oauth2authorizationserver.service.ai.tool.DatabaseTools;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.agent.checkpoint.FileCheckpointStore;
import org.springframework.ai.agent.test.ScriptedChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Runs the real committee graphs against a {@link ScriptedChatModel}, so no API key or network is needed.
 */
class CommitteeServiceImplTest {

    private static final String TALK_TRACK = "does this talk belong in the track";
    private static final String TALK_AUDIENCE = "get real value from this talk";
    private static final String TALK_APPEAL = "pick this session from the schedule";

    private final JsonCommitteeTopicService topics = new JsonCommitteeTopicService(JsonMapper.builder().build(), new ClassPathResource("committee/topics.json"));
    private final Submission submission = new Submission("Testing Spring Boot 4", "Real databases in every test.", Map.of("Track", "SPRING"));

    @Test
    void review_ShouldAccept_WhenAverageIsAtLeastAcceptThreshold(@TempDir Path checkpoints) {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().replyWhen(TALK_TRACK, review(5)).replyWhen(TALK_AUDIENCE, review(5)).replyWhen(TALK_APPEAL, review(4));

        // Act
        ReviewResponse response = service(model, checkpoints).review("talk", "run-1", submission);

        // Assertions
        assertThat(response.status()).isEqualTo("COMPLETED");
        assertThat(response.verdict()).isEqualTo(Verdict.ACCEPTED);
        assertThat(model.getPrompts()).hasSize(3);
    }

    @Test
    void review_ShouldReject_WhenAverageIsAtMostRejectThreshold(@TempDir Path checkpoints) {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().replyWhen(TALK_TRACK, review(1)).replyWhen(TALK_AUDIENCE, review(2)).replyWhen(TALK_APPEAL, review(3));

        // Act
        ReviewResponse response = service(model, checkpoints).review("talk", "run-1", submission);

        // Assertions
        assertThat(response.status()).isEqualTo("COMPLETED");
        assertThat(response.verdict()).isEqualTo(Verdict.REJECTED);
    }

    @Test
    void review_ShouldAskReviewersAtTheSameTime_WhenSubmissionIsReviewed(@TempDir Path checkpoints) {
        // Arrange: each reply waits until all three reviewers asked, so a sequential run would time out
        CountDownLatch allAsking = new CountDownLatch(3);
        ScriptedChatModel model = new ScriptedChatModel()
                .replyWhen(TALK_TRACK, waitFor(allAsking, review(5)))
                .replyWhen(TALK_AUDIENCE, waitFor(allAsking, review(5)))
                .replyWhen(TALK_APPEAL, waitFor(allAsking, review(4)));

        // Act
        ReviewResponse response = service(model, checkpoints).review("talk", "run-1", submission);

        // Assertions
        assertThat(response.verdict()).isEqualTo(Verdict.ACCEPTED);
    }

    @Test
    void review_ShouldPauseForOrganizer_WhenItIsACloseCall(@TempDir Path checkpoints) {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().replyWhen(TALK_TRACK, review(4)).replyWhen(TALK_AUDIENCE, review(3)).replyWhen(TALK_APPEAL, review(3));

        // Act
        ReviewResponse response = service(model, checkpoints).review("talk", "run-1", submission);

        // Assertions
        assertThat(response.status()).isEqualTo("PAUSED_FOR_ORGANIZER");
        assertThat(response.verdict()).isEqualTo(Verdict.ORGANIZER_DECIDES);
        assertThat(response.panel().scores()).extracting("reviewer").containsExactly("trackFit", "audienceValue", "scheduleAppeal");
        assertThat(response.panel().averageScore()).isBetween(3.3, 3.4);
    }

    @Test
    void decide_ShouldResolvePausedRunWithoutAskingReviewersAgain_WhenApplicationRestarts(@TempDir Path checkpoints) {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().replyWhen(TALK_TRACK, review(4)).replyWhen(TALK_AUDIENCE, review(3)).replyWhen(TALK_APPEAL, review(3));
        service(model, checkpoints).review("talk", "run-1", submission);

        // Act: a new service instance has no cached graph, like after a restart
        ReviewResponse response = service(model, checkpoints).decide("talk", "run-1", true);

        // Assertions
        assertThat(response.status()).isEqualTo("RESOLVED");
        assertThat(response.verdict()).isEqualTo(Verdict.ACCEPTED);
        assertThat(model.getPrompts()).hasSize(3);
    }

    @Test
    void decide_ShouldReject_WhenOrganizerRejects(@TempDir Path checkpoints) {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().replyWhen(TALK_TRACK, review(4)).replyWhen(TALK_AUDIENCE, review(3)).replyWhen(TALK_APPEAL, review(3));
        CommitteeServiceImpl service = service(model, checkpoints);
        service.review("talk", "run-1", submission);

        // Act
        ReviewResponse response = service.decide("talk", "run-1", false);

        // Assertions
        assertThat(response.verdict()).isEqualTo(Verdict.REJECTED);
    }

    @Test
    void review_ShouldUseTopicReviewers_WhenTopicIsPullRequest(@TempDir Path checkpoints) {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel()
                .replyWhen("readable, simple and consistent", review(5))
                .replyWhen("avoid security problems", review(5))
                .replyWhen("tested, documented and easy to evolve", review(5));

        // Act
        ReviewResponse response = service(model, checkpoints).review("pull-request", "pr-42", new Submission("Add caching", "Caches token lookups.", Map.of("Language", "Java")));

        // Assertions
        assertThat(response.verdict()).isEqualTo(Verdict.ACCEPTED);
        assertThat(model.getPrompts()).allSatisfy(prompt -> assertThat(prompt.getContents()).contains("Title: Add caching", "Language: Java"));
    }

    @Test
    void review_ShouldThrow_WhenTopicIsUnknown(@TempDir Path checkpoints) {
        // Arrange
        CommitteeServiceImpl service = service(new ScriptedChatModel(), checkpoints);

        // Act
        // Assertions
        assertThatThrownBy(() -> service.review("unknown", "run-1", submission)).isInstanceOf(BaseException.class);
    }

    @Test
    void review_ShouldOfferDatabaseTools_WhenTopicUsesDatabase(@TempDir Path checkpoints) {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().replyWhen("does the user exist", review(5)).replyWhen("does the client exist", review(5)).replyWhen("recent login history", review(4));

        // Act
        ReviewResponse response = service(model, checkpoints).review("access-request", "run-1", submission);

        // Assertions
        assertThat(response.verdict()).isEqualTo(Verdict.ACCEPTED);
        assertThat(model.getPrompts()).hasSize(3).allSatisfy(prompt -> assertThat(toolNames(prompt)).contains("findUser", "findClient", "loginAttempts"));
    }

    @Test
    void review_ShouldNotOfferTools_WhenTopicDoesNotUseDatabase(@TempDir Path checkpoints) {
        // Arrange
        ScriptedChatModel model = new ScriptedChatModel().replyWhen(TALK_TRACK, review(5)).replyWhen(TALK_AUDIENCE, review(5)).replyWhen(TALK_APPEAL, review(4));

        // Act
        service(model, checkpoints).review("talk", "run-1", submission);

        // Assertions
        assertThat(model.getPrompts()).allSatisfy(prompt -> assertThat(toolNames(prompt)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"talk", "pull-request", "job-application", "feature-proposal", "access-request"})
    void topics_ShouldBeValid_WhenLoadedFromJson(String id) {
        // Arrange
        // Act
        CommitteeTopic topic = topics.get(id);

        // Assertions
        assertThat(topic.reviewers()).hasSize(3);
        assertThat(topic.rejectAt()).isLessThan(topic.acceptAt());
        assertThat(topic.context()).isNotBlank();
    }

    private CommitteeServiceImpl service(ScriptedChatModel model, Path checkpoints) {
        FileCheckpointStore store = new FileCheckpointStore(checkpoints.toFile());
        return new CommitteeServiceImpl(ChatClient.builder(model), topics, store, new DatabaseTools(null, null, null));
    }

    private List<String> toolNames(Prompt prompt) {
        if (prompt.getOptions() instanceof ToolCallingChatOptions options && options.getToolCallbacks() != null) {
            return options.getToolCallbacks().stream().map(callback -> callback.getToolDefinition().name()).toList();
        }
        return List.of();
    }

    private String review(int score) {
        return "{\"score\":%d,\"strength\":\"A strength\",\"concern\":\"A concern\"}".formatted(score);
    }

    private Supplier<AssistantMessage> waitFor(CountDownLatch latch, String json) {
        return () -> {
            latch.countDown();
            try {
                assertThat(latch.await(5, TimeUnit.SECONDS)).as("all reviewers asking at once").isTrue();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            return new AssistantMessage(json);
        };
    }
}
