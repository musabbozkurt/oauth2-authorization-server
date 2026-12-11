# ACP agent harness with Ollama

Runs a coding agent (OpenCode, Codex, Goose or any ACP registry agent) from Spring through
`AcpHarnessClient`, with Ollama as the model provider.

## Setup

- Dependencies: `spring-ai-acp-harness-client-boot-starter-{opencode,codex,goose,registry}` (version `0.9.0`, see
  `pom.xml`).
- Config: `src/main/resources/acp-harness.yml` (imported from `application.yml`).
- Pick the agent with `spring.ai.acp.harness.runtime` or `SPRING_AI_ACP_HARNESS_RUNTIME`
  (`opencode` default, `codex`, `goose`, or a registry-only id such as `qwen-code`).
  With several starters on the classpath this property is required.

| Agent    | Needs on the machine                                                                         |
|----------|----------------------------------------------------------------------------------------------|
| opencode | `opencode` CLI (or `OPENCODE_CLI_PATH`)                                                      |
| goose    | `goose` CLI (or `GOOSE_CLI_PATH`)                                                            |
| codex    | Node/`npx` (downloads `@agentclientprotocol/codex-acp`); talks the OpenAI Responses API only |
| registry | `npx` or `uvx`, depending on the agent                                                       |

## Ollama

- `ACP_PROVIDER_BASE_URL` (default `http://localhost:11434/v1`) and `ACP_MODEL` (default `llama3.2:1b`).
- The API key is a placeholder; Ollama ignores it. Use a tool-capable model for real work.
- Custom base URLs must be HTTPS, or HTTP on loopback.

## Safety defaults

- `mode: plan` plus `permissions.policy: deny`: the agent may plan but every permission request is refused (goose calls
  the mode `approve`).
- Filesystem and terminal access are not lent to the agent.
- The workspace (`AGENT_WORKSPACE`, default the temp dir) must exist.

## Usage

```java
String answer = acpHarnessClient.prompt("Summarize this repo").call().content();
```

## Integration tests

`Acp{Opencode,Codex,Goose,Registry}HarnessIntegrationTest` start an Ollama Testcontainer,
pull the model, point the provider at it and send one prompt. They are `@Disabled("For local testing only")`
because they need Docker and the agent CLI: install the CLI, remove `@Disabled` locally, then run

```
./mvnw test -Dtest=AcpOpencodeHarnessIntegrationTest
```

Known limitation: the Codex test currently fails with `Authentication required` against Ollama (unverified here; Codex
may need a Responses-API-capable endpoint or a `codex login`).
