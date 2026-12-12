package mb.oauth2authorizationserver.api.controller.ai;

import mb.oauth2authorizationserver.api.response.DatabaseAnswerResponse;
import mb.oauth2authorizationserver.api.response.ReviewResponse;
import mb.oauth2authorizationserver.exception.BaseException;
import mb.oauth2authorizationserver.exception.OAuth2AuthorizationServerServiceErrorCode;
import mb.oauth2authorizationserver.exception.RestResponseExceptionHandler;
import mb.oauth2authorizationserver.model.committee.CommitteeTopic;
import mb.oauth2authorizationserver.model.committee.Panel;
import mb.oauth2authorizationserver.model.committee.Review;
import mb.oauth2authorizationserver.model.committee.ReviewerScore;
import mb.oauth2authorizationserver.model.committee.ReviewerSpec;
import mb.oauth2authorizationserver.model.committee.Submission;
import mb.oauth2authorizationserver.model.enums.Verdict;
import mb.oauth2authorizationserver.service.ai.CommitteeService;
import mb.oauth2authorizationserver.service.ai.CommitteeTopicService;
import mb.oauth2authorizationserver.service.ai.DatabaseQuestionService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CommitteeControllerTest {

    private static final String BODY = """
            {"title":"Add caching","description":"Caches token lookups.","details":{"Language":"Java"}}
            """;

    private final CommitteeService committeeService = mock(CommitteeService.class);
    private final CommitteeTopicService topicService = mock(CommitteeTopicService.class);
    private final DatabaseQuestionService databaseQuestionService = mock(DatabaseQuestionService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new CommitteeController(committeeService, topicService, databaseQuestionService))
            .setControllerAdvice(new RestResponseExceptionHandler())
            .build();

    @Test
    void topics_ShouldReturnTopics_WhenTopicsExist() throws Exception {
        // Arrange
        when(topicService.findAll()).thenReturn(List.of(new CommitteeTopic("talk", "Talk", "ctx", 4.0, 2.5, List.of(new ReviewerSpec("trackFit", "q")))));

        // Act
        // Assertions
        mockMvc.perform(get("/api/committee/topics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("talk"))
                .andExpect(jsonPath("$[0].reviewers[0].name").value("trackFit"));
    }

    @Test
    void review_ShouldReturnOk_WhenRunCompleted() throws Exception {
        // Arrange
        when(committeeService.review(eq("pull-request"), eq("pr-1"), any(Submission.class))).thenReturn(new ReviewResponse("pull-request", "pr-1", "COMPLETED", Verdict.ACCEPTED, null));

        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/pull-request/pr-1/review").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.verdict").value("ACCEPTED"));
    }

    @Test
    void review_ShouldPassSubmissionToService_WhenRequestIsValid() throws Exception {
        // Arrange
        when(committeeService.review(any(), any(), any())).thenReturn(new ReviewResponse("talk", "r", "COMPLETED", Verdict.REJECTED, null));

        // Act
        mockMvc.perform(post("/api/committee/talk/r/review").contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isOk());

        // Assertions
        verify(committeeService).review("talk", "r", new Submission("Add caching", "Caches token lookups.", Map.of("Language", "Java")));
    }

    @Test
    void review_ShouldReturnAccepted_WhenRunPausedForOrganizer() throws Exception {
        // Arrange
        Panel panel = new Panel(List.of(new ReviewerScore("trackFit", new Review(3, "s", "c"))));
        when(committeeService.review(eq("talk"), eq("t-1"), any(Submission.class))).thenReturn(new ReviewResponse("talk", "t-1", "PAUSED_FOR_ORGANIZER", Verdict.ORGANIZER_DECIDES, panel));

        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/talk/t-1/review").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PAUSED_FOR_ORGANIZER"))
                .andExpect(jsonPath("$.panel.scores[0].reviewer").value("trackFit"));
    }

    @Test
    void review_ShouldReturnNotFound_WhenTopicIsUnknown() throws Exception {
        // Arrange
        when(committeeService.review(eq("unknown"), any(), any())).thenThrow(new BaseException(OAuth2AuthorizationServerServiceErrorCode.COMMITTEE_TOPIC_NOT_FOUND, "Committee topic not found: unknown", List.of("unknown")));

        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/unknown/r/review").contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void review_ShouldReturnBadRequest_WhenBodyIsMissing() throws Exception {
        // Arrange
        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/talk/r/review").contentType(MediaType.APPLICATION_JSON)).andExpect(status().isBadRequest());
    }

    @Test
    void decide_ShouldReturnResolved_WhenAccepted() throws Exception {
        // Arrange
        when(committeeService.decide("talk", "t-1", true)).thenReturn(new ReviewResponse("talk", "t-1", "RESOLVED", Verdict.ACCEPTED, null));

        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/talk/t-1/decide").param("accept", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.verdict").value("ACCEPTED"));
    }

    @Test
    void decide_ShouldPassRejection_WhenAcceptIsFalse() throws Exception {
        // Arrange
        when(committeeService.decide("talk", "t-1", false)).thenReturn(new ReviewResponse("talk", "t-1", "RESOLVED", Verdict.REJECTED, null));

        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/talk/t-1/decide").param("accept", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verdict").value("REJECTED"));
    }

    @Test
    void decide_ShouldReturnBadRequest_WhenAcceptIsMissing() throws Exception {
        // Arrange
        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/talk/t-1/decide")).andExpect(status().isBadRequest());
    }

    @Test
    void ask_ShouldReturnAnswer_WhenQuestionIsValid() throws Exception {
        // Arrange
        when(databaseQuestionService.ask("How many users are enabled?")).thenReturn(new DatabaseAnswerResponse("How many users are enabled?", "3 users are enabled."));

        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/ask").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"How many users are enabled?\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.question").value("How many users are enabled?"))
                .andExpect(jsonPath("$.answer").value("3 users are enabled."));
    }

    @Test
    void ask_ShouldReturnBadRequest_WhenQuestionIsBlank() throws Exception {
        // Arrange
        // Act
        // Assertions
        mockMvc.perform(post("/api/committee/ask").contentType(MediaType.APPLICATION_JSON).content("{\"question\":\" \"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(databaseQuestionService);
    }
}
