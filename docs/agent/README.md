# AI PR Reviewer

Reviews new, build-tested pull request revisions and posts only new, actionable findings.

## Flow

```mermaid
flowchart TD
    A[Non-bot PR commit] --> B[Java CI with Maven]
    B -- failure or cancellation --> Z[No AI review]
    B -- success --> C{Current, open, non-draft, same-repo PR?}
    C -- no --> Z
    C -- yes --> D{Already reviewed or only ignored changes?}
    D -- yes --> Z
    D -- no --> E[Static analysis and AI review]
    E --> F[Filter confidence, severity, duplicates and added lines]
    F --> G{New actionable findings?}
    G -- no --> H[Record commit status without a PR comment]
    G -- yes --> I[Post at most 5 inline findings]
    I --> H
    H --> J{New, fixable Java findings and App token?}
    J -- no --> K[Done]
    J -- yes --> L[Propose single-line fixes and compile-check]
    L --> M[Full Maven package build including tests]
    M -- failure or timeout --> N[No commit or push]
    M -- success --> O{PR revision still unchanged?}
    O -- no --> N
    O -- yes --> P[Commit only fixed files and push]
    P --> Q[Normal CI runs; no recursive AI review]
```

The reviewer runs on successful `workflow_run` completions of **Java CI with Maven**, not directly on every push.
Bot-triggered builds, `ai-fix:` commits, stale heads, forks, drafts, and closed PRs are skipped. The normal CI workflow
also runs when a draft is marked ready for review.

Fully completed reviews are recorded as an **AI PR Reviewer** commit status, including reviews with no findings, so
rerunning CI for the same head does not create another review. Reviews where diff chunks were skipped for size or time
limits are not recorded, so they stay eligible for another review. An API/model failure fails the review step instead of
posting an error comment or marking the revision reviewed.

Because `workflow_run` uses the default branch's workflow, these changes must reach the default branch before they
take effect. Reviewer scripts, tests and PMD rules are copied from that trusted checkout before checking out the exact
PR head.

## Comment policy

- AI comments require **high/medium severity**, confidence **8/10 or higher**, an exact added-code match, a concrete
  failing scenario, and a minimal fix. No style, naming, design-pattern, SOLID/DRY, dependency-upgrade or speculative
  refactoring advice.
- PMD posts only priority **1-2** findings. SpotBugs/FindSecBugs posts priority **1-2** bugs, excluding known noisy
  Spring/exposure rules. Sonar posts only major-or-higher bugs and vulnerabilities. Gitleaks reports are redacted.
- Sources share one comment per added line, with at most **5 new inline comments per run**. Open bot findings are
  de-duplicated by the same line, rule IDs within 10 lines, and a stable path/code fingerprint, even when the wording or
  line shifts.
  Failure to list existing threads prevents publication rather than risking duplicate comments.
- No empty reviews, generic summary-only reviews, unplaced advice, fallback PR comments, or automatic
  "resolved" replies. Outdated threads are left for a human: changed code alone does not prove a finding was fixed.

Provider API keys are passed only to the review, install and fix steps, never to the analysis step that builds PR code.

## Auto-fix and build gate

`review_fix_agent.py` considers **only findings posted by the current run** (matched by path, line and fingerprint), not
historical open comments.
Secret findings and changes that cannot safely be made on one line are left for a human.

Each proposal is compile-checked, reverting proposals that fail. Before committing or pushing any retained fixes,
the agent runs the same Maven build command as the CI build step:

```bash
mvn -B package --file pom.xml
```

This includes tests; a successful `compile` is **not** enough. Build failure, cancellation, timeout, a changed PR head,
or tracked changes made during the build prevent publication. Only the explicitly fixed Java files are staged.
The agent never force-pushes. Docker publishing and dependency-graph submission remain in normal CI after the push;
they are not run against unpushed fixes.

The fix step is capped at **25 minutes**, with a **90-second proposal budget** (`FIX_TIME_BUDGET`). At most **2
`ai-fix:` commits per PR** are allowed. The review job, including analysis and the full build, is capped at **45
minutes**.

Auto-fix needs the repository variable `APP_ID` and secret `APP_PRIVATE_KEY` for an installed GitHub App with
**Contents: Read and write** and **Pull requests: Read and write**. Without it reviews still work, but fixes are not
pushed. The workflow token needs pull-request write and commit-status write permissions.

## Providers

All AI providers are optional. If several keys are configured, only the first provider below is used.
With no cloud API key, free local Ollama is used.

| API key secret       | Model environment variable | Default model       |
|----------------------|----------------------------|---------------------|
| `GEMINI_API_KEY`     | `GEMINI_MODEL`             | `gemini-2.0-flash`  |
| `PERPLEXITY_API_KEY` | `PERPLEXITY_MODEL`         | `sonar`             |
| `OPENAI_API_KEY`     | `OPENAI_MODEL`             | `gpt-4o`            |
| `ANTHROPIC_API_KEY`  | `ANTHROPIC_MODEL`          | `claude-sonnet-4-5` |
| None                 | `OLLAMA_MODEL`             | `qwen2.5-coder:3b`  |

Optional Sonar integration uses `SONAR_TOKEN`, `SONAR_PROJECT_KEY`, and `SONAR_HOST_URL`.
Model names are examples; set model environment variables to models available to your account.

## Limits and local checks

Lockfiles, binaries, `docs/`, `.github/`, Markdown, and files with no added lines are ignored.
Cloud review is limited to 5 chunks of approximately 100k characters; Ollama to 2 chunks of approximately 5k characters.
The AI review has a 150-second default budget (`REVIEW_TIME_BUDGET`); partial coverage is reported in Actions logs and,
when findings are posted, the review body.

With the workflow's Python dependencies installed and Node.js available, run the mocked regression tests without
calling an AI provider, posting reviews, building Maven, or pushing:

```bash
python -m unittest discover -s docs/agent -p 'test_*.py'
```
