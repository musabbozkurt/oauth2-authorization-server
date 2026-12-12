package mb.oauth2authorizationserver.api.controller.ai;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.api.request.DatabaseQuestionRequest;
import mb.oauth2authorizationserver.api.response.DatabaseAnswerResponse;
import mb.oauth2authorizationserver.api.response.ReviewResponse;
import mb.oauth2authorizationserver.model.committee.CommitteeTopic;
import mb.oauth2authorizationserver.model.committee.Submission;
import mb.oauth2authorizationserver.service.ai.CommitteeService;
import mb.oauth2authorizationserver.service.ai.CommitteeTopicService;
import mb.oauth2authorizationserver.service.ai.DatabaseQuestionService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * AI review committee: a panel of reviewer agents scores a submission for any configured topic
 * (see {@code committee/topics.json}) and a close call waits for a human decision.
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/committee")
public class CommitteeController {

    private final CommitteeService committeeService;
    private final CommitteeTopicService topicService;
    private final DatabaseQuestionService databaseQuestionService;

    @GetMapping("/topics")
    public List<CommitteeTopic> topics() {
        return topicService.findAll();
    }

    @PostMapping("/{topic}/{runId}/review")
    public ResponseEntity<ReviewResponse> review(@PathVariable String topic, @PathVariable String runId, @RequestBody Submission submission) {
        ReviewResponse response = committeeService.review(topic, runId, submission);
        HttpStatus status = "PAUSED_FOR_ORGANIZER".equals(response.status()) ? HttpStatus.ACCEPTED : HttpStatus.OK;
        return ResponseEntity.status(status).body(response);
    }

    @PostMapping("/{topic}/{runId}/decide")
    public ReviewResponse decide(@PathVariable String topic, @PathVariable String runId, @RequestParam boolean accept) {
        return committeeService.decide(topic, runId, accept);
    }

    @PostMapping("/ask")
    public DatabaseAnswerResponse ask(@RequestBody @Valid DatabaseQuestionRequest request) {
        return databaseQuestionService.ask(request.question());
    }
}
