package mb.oauth2authorizationserver.service.ai.impl;

import lombok.RequiredArgsConstructor;
import mb.oauth2authorizationserver.api.response.ReviewResponse;
import mb.oauth2authorizationserver.model.committee.CommitteeTopic;
import mb.oauth2authorizationserver.model.committee.Decision;
import mb.oauth2authorizationserver.model.committee.Panel;
import mb.oauth2authorizationserver.model.committee.Review;
import mb.oauth2authorizationserver.model.committee.ReviewerScore;
import mb.oauth2authorizationserver.model.committee.ReviewerSpec;
import mb.oauth2authorizationserver.model.committee.Submission;
import mb.oauth2authorizationserver.model.enums.Verdict;
import mb.oauth2authorizationserver.service.ai.CommitteeService;
import mb.oauth2authorizationserver.service.ai.CommitteeTopicService;
import mb.oauth2authorizationserver.service.ai.tool.DatabaseTools;
import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.InteractionRequiredException;
import org.springframework.ai.agent.RunIdentification;
import org.springframework.ai.agent.SelectionPolicy;
import org.springframework.ai.agent.chatclient.ChatClientAgent;
import org.springframework.ai.agent.checkpoint.CheckpointFeature;
import org.springframework.ai.agent.checkpoint.CheckpointStore;
import org.springframework.ai.agent.graph.GraphAgent;
import org.springframework.ai.agent.graph.builtins.AgentNodes;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.graph.Graph;
import org.springframework.ai.graph.Node;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.IntStream;

/**
 * Builds one agent graph per topic: parallel reviewers, then a chair that applies the topic thresholds,
 * and an organizer interrupt for close calls. Graphs are created lazily and cached.
 */
@Service
@RequiredArgsConstructor
public class CommitteeServiceImpl implements CommitteeService {

    private static final String ROLE = """
            Score the submission from 1 to 5.
            Name one strength and one concern, each in a single short sentence.
            """;

    private static final String DATABASE_ROLE = """
            Use the database tools to check the facts about people and clients named in the submission.
            Base your score on what the tools return. If a tool finds nothing, say so and score lower.
            """;

    private final ChatClient.Builder builder;
    private final CommitteeTopicService topicService;
    private final CheckpointStore checkpointStore;
    private final DatabaseTools databaseTools;
    private final Map<String, Agent<Submission, Verdict>> committees = new ConcurrentHashMap<>();

    @Override
    public ReviewResponse review(String topicId, String runId, Submission submission) {
        Agent<Submission, Verdict> committee = committee(topicId);
        try {
            Verdict verdict = committee.result(submission, run(topicId, runId)).output();
            return new ReviewResponse(topicId, runId, "COMPLETED", verdict, null);
        } catch (InteractionRequiredException closeCall) {
            Decision decision = (Decision) closeCall.getPayload();
            return new ReviewResponse(topicId, runId, "PAUSED_FOR_ORGANIZER", decision.verdict(), decision.panel());
        }
    }

    @Override
    public ReviewResponse decide(String topicId, String runId, boolean accept) {
        Verdict answer = accept ? Verdict.ACCEPTED : Verdict.REJECTED;
        Verdict verdict = committee(topicId).resumeResult(run(topicId, runId), answer).output();
        return new ReviewResponse(topicId, runId, "RESOLVED", verdict, null);
    }

    private RunIdentification run(String topicId, String runId) {
        return new RunIdentification(topicId, runId);
    }

    private Agent<Submission, Verdict> committee(String topicId) {
        CommitteeTopic topic = topicService.get(topicId);
        return committees.computeIfAbsent(topic.id(), _ -> buildCommittee(topic));
    }

    private Agent<Submission, Verdict> buildCommittee(CommitteeTopic topic) {
        List<Node<String, Review>> reviewers = topic.reviewers().stream()
                .map(spec -> AgentNodes.subAgent(spec.name(), reviewer(topic, spec)))
                .toList();

        Node<String, List<Review>> panel = AgentNodes.parallel("panel", reviewers, SelectionPolicy.all());

        Node<Panel, Decision> chair = AgentNodes.builder("chair")
                .inputType(Panel.class)
                .outputType(Decision.class)
                .action(topic::decide)
                .build();

        Node<Decision, Verdict> organizer = AgentNodes.interrupt("organizer", Decision.class, Verdict.class, decision -> decision);

        // Edges are tried in the order they are added.
        Graph<Submission, Verdict> graph = Graph.builder().inputType(Submission.class).outputType(Verdict.class).build(g -> g
                .transformingEdge(g.start, panel, Submission::toPrompt)
                .transformingEdge(panel, chair, reviews -> toPanel(topic, reviews))
                .conditionalEdge(chair, organizer, decision -> decision.verdict() == Verdict.ORGANIZER_DECIDES)
                .transformingEdge(chair, g.end, Decision::verdict)
                .edge(organizer, g.end));

        return GraphAgent.builder(graph).enable(new CheckpointFeature(checkpointStore)).build();
    }

    private Agent<String, Review> reviewer(CommitteeTopic topic, ReviewerSpec spec) {
        ChatClient.Builder reviewerBuilder = builder.clone()
                .defaultSystem(topic.context() + "\n" + ROLE + "Your one question: " + spec.question() + (topic.useDatabase() ? "\n" + DATABASE_ROLE : ""));
        if (topic.useDatabase()) {
            reviewerBuilder.defaultTools(databaseTools);
        }
        ChatClient client = reviewerBuilder.build();
        return ChatClientAgent.of(client, Review.class);
    }

    private Panel toPanel(CommitteeTopic topic, List<Review> reviews) {
        List<ReviewerScore> scores = IntStream.range(0, reviews.size())
                .mapToObj(i -> new ReviewerScore(topic.reviewers().get(i).name(), reviews.get(i)))
                .toList();
        return new Panel(scores);
    }
}
