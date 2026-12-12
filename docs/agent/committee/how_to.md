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
`talk`, `pull-request`, `job-application`, `feature-proposal`, `access-request` (database-aware, see below).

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

## Database

Agents can read the application database, always read-only and never secrets (no passwords, client secrets or tokens).

**1. Fixed tools (always on).** `DatabaseTools` offers `findUser`, `searchUsers`, `findClient` and `loginAttempts`.
They are parameterized, capped at 20 rows and return summaries, not entities.

- Reviewers: set `"useDatabase": true` on a topic and its reviewers get these tools, so scores are grounded in real
  data.
  The built-in `access-request` topic does this (`title` = username, `category` = client id, `description` = reason).
- Ask a question, answered only from query results (`No data found.` otherwise):

```bash
curl -X POST localhost:9000/api/committee/ask -H 'Content-Type: application/json' \
  -d '{"question":"Which authorities does the user admin have?"}'
```

**2. Free-form SQL (off by default).** With `app.committee.sql-tool.enabled=true` the ask endpoint can also write its
own
`SELECT` (`app.committee.sql-tool.max-rows`, default 50, and `timeout-seconds`, default 5). A validator allows one plain
`SELECT` over `users`, `authorities`, `users_authorities`, `client` and `user_login_attempts`, and rejects `*`,
comments,
`;`, `INTO`, and anything mentioning passwords, secrets or tokens. This is defense in depth: in production also connect
with a read-only database user.

## Test

No key needed, the model is scripted:

```bash
./mvnw test -Dtest='CommitteeServiceImplTest,CommitteeControllerTest,JsonCommitteeTopicServiceTest,DatabaseToolsTest,SqlQueryValidatorTest,SqlQueryToolTest,DatabaseQuestionServiceImplTest'
```

Real model: `CommitteeControllerIntegrationTest` runs the full HTTP flow against Ollama (Testcontainers, pulls
`qwen2.5:3b`; needs Docker). It is `@Disabled` by default; remove the annotation to run it. It asserts the flow, not a
specific verdict.
