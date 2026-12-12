# AI Review Committee — how to

A panel of reviewer agents ([Spring AI Agent](https://github.com/spring-projects-experimental/spring-ai-agent))
scores a submission **in parallel**. A plain-Java chair averages the scores:

| Average (1–5) | Verdict                                                                                  |
|---------------|------------------------------------------------------------------------------------------|
| `>= acceptAt` | `ACCEPTED`                                                                               |
| `<= rejectAt` | `REJECTED`                                                                               |
| in between    | `ORGANIZER_DECIDES` – run pauses until a human answers (checkpointed, survives restarts) |

Adapted from [danvega/vegacon-program-committee](https://github.com/danvega/vegacon-program-committee), but the topic is
**data, not code**.

## Topics

Defined in `src/main/resources/committee/topics.json` (override with `app.committee.topics`). Built in:
`talk`, `pull-request`, `job-application`, `feature-proposal`.

Add a topic by adding an entry — no Java change:

```json
{
  "id": "blog-post",
  "name": "Blog post",
  "context": "You review blog posts for a Java news site.",
  "acceptAt": 4.0,
  "rejectAt": 2.5,
  "reviewers": [
    {
      "name": "clarity",
      "question": "is the post clear? 1 means confusing, 5 means crystal clear."
    }
  ]
}
```

`CommitteeTopicService` is the extension point if you later want topics from a database table.

## Use

Needs a chat model (e.g. `OPENAI_API_KEY`); each review costs one model call per reviewer.

```bash
curl localhost:9000/api/committee/topics

# 200 = final verdict, 202 = close call (paused)
curl -X POST localhost:9000/api/committee/pull-request/pr-42/review \
  -H 'Content-Type: application/json' \
  -d '{"title":"Add caching","description":"Caches token lookups.","details":{"Language":"Java"}}'

# answer a paused run (reviewers are not asked again)
curl -X POST 'localhost:9000/api/committee/pull-request/pr-42/decide?accept=true'
```

`{topic}/{runId}` identifies a run; reusing a finished or non-paused `runId` for `decide` fails.
Checkpoints are stored in `app.committee.checkpoint-dir` (default `checkpoints/`, git-ignored); delete it to forget
paused runs.

## Test

No key needed, the model is scripted:

```bash
./mvnw test -Dtest='CommitteeServiceImplTest,CommitteeControllerTest,JsonCommitteeTopicServiceTest'
```

Real model: `CommitteeControllerIntegrationTest` runs the full HTTP flow against Ollama (Testcontainers, pulls
`qwen2.5:3b`; needs Docker). It is `@Disabled` by default; remove the annotation to run it. It asserts the flow, not a
specific verdict.
