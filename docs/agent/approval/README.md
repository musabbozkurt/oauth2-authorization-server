# Approval flows

An agent proposes, a human approves or denies, and only an approval runs the side effect.

```
POST /api/v1/flows/{type}  ->  propose  ->  PAUSED at the approval gate  ->  202 + approval request (PENDING)
POST /api/v1/approvals/{id}/decision  ->  APPROVE: execute()   (status EXECUTED or FAILED)
                                      ->  DENY:    onDenied() (status DENIED)
```

## Flow chart

```mermaid
flowchart TD
    A(["Requester: POST /api/v1/flows/{type}"]):::human --> B["Service: find flow and engine"]:::code
    B --> C["AGENT: run propose()"]:::agent
    C --> D["AGENT: pause at approval gate"]:::agent
    D --> E["Save approval_request (PENDING, proposal + SHA-256 hash)"]:::code
    E --> F["202 Accepted + approval id"]:::code
    F --> G(["Approver: POST /api/v1/approvals/{id}/decision"]):::human
    G --> H{"Expired?"}:::code
    H -- yes --> X1["EXPIRED, 409"]:::code
    H -- no --> I{"Still PENDING?"}:::code
    I -- no --> X2["409 conflict"]:::code
    I -- yes --> J{"Approver is requester?"}:::code
    J -- yes --> X3["403 forbidden"]:::code
    J -- no --> K{"Atomic update PENDING to APPROVED or DENIED: won?"}:::code
    K -- no --> X2
    K -- yes --> L["AGENT: resume run (approve) or cancel run (deny)"]:::agent
    L --> M{"Decision"}:::code
    M -- DENY --> N["onDenied() hook, status DENIED"]:::code
    M -- APPROVE --> O{"Proposal hash matches?"}:::code
    O -- no --> Y["Status FAILED (integrity)"]:::code
    O -- yes --> P["execute() - flow code, runs after approval"]:::code
    P -- ok --> Q["Status EXECUTED + result"]:::code
    P -- error --> Y2["Status FAILED"]:::code
    classDef agent fill: #cfe8ff, stroke: #1f6feb, stroke-width: 2px, color: #000
    classDef human fill: #ffe9b3, stroke: #b7791f, color: #000
    classDef code fill: #eeeeee, stroke: #888888, color: #000
```

Legend: blue = **agent** (Spring AI graph or Embabel process), yellow = human, grey = plain code and database (no
agent). The agent only proposes and pauses or resumes. It never decides, never touches the database,
and never runs `execute()`.

## Structure

| Part                                                | Role                                                                             |
|-----------------------------------------------------|----------------------------------------------------------------------------------|
| `service/approval/ApprovalFlow`                     | What you implement: `type`, `propose`, `execute`, optional `onDenied`.           |
| `service/approval/ApprovalFlowEngine`               | Pause and resume a run. No database, no approval rules.                          |
| `service/approval/engine/GraphApprovalFlowEngine`   | Spring AI `GraphAgent`: `propose -> interrupt("approval") -> end`, checkpointed. |
| `service/approval/engine/EmbabelApprovalFlowEngine` | Embabel agent with a `WaitFor.confirmation` gate.                                |
| `service/impl/ApprovalServiceImpl`                  | The approval rules (below).                                                      |
| `api/controller/ApprovalController`                 | REST API.                                                                        |

## Rules

- **One winner:** the decision is a single `UPDATE ... WHERE status = 'PENDING'`. A repeat or racing decision gets 409.
- **Four-eyes:** the approver (JWT subject) must differ from the requester, otherwise 403.
- **Integrity:** `execute` receives the stored proposal only if its SHA-256 matches the hash saved at start.
- **Expiry:** a pending request older than `approval.pending-ttl` (default 24h) becomes `EXPIRED` on the next read or
  decision. There is no scheduler. Deciding on an expired request returns 409.
- **Failures:** if `execute` fails, the request is `FAILED` with a short message. Details are only in the server log.

## API and scopes

| Endpoint                                          | Scope                                 |
|---------------------------------------------------|---------------------------------------|
| `POST /api/v1/flows/{type}?engine=GRAPH\|EMBABEL` | `approval.start`                      |
| `GET /api/v1/approvals?status=PENDING`            | `approval.start` or `approval.decide` |
| `GET /api/v1/approvals/{id}`                      | `approval.start` or `approval.decide` |
| `POST /api/v1/approvals/{id}/decision`            | `approval.decide`                     |

Decision body: `{"decision":"APPROVE"|"DENY","comment":"optional"}`.

## Add a flow

Implement `ApprovalFlow` as a Spring bean. That is all: the registry finds it by `type()`.
`service/approval/example/ReimbursementFlow` is a complete example. Enable it with `approval.example.enabled=true`.

## Limits

- Embabel keeps paused runs in memory. After a restart, deciding on such a request ends as `FAILED`.
  The Spring AI engine uses the file checkpoint store (`app.committee.checkpoint-dir`) and survives restarts.
- `V1_0002__approval_flow.sql` creates `approval_request` and seeds four demo rows (ids
  `00000000-0000-4000-8000-00000000000x`: PENDING, expired PENDING, DENIED, EXECUTED) so the API has data to list.
  Databases that applied an earlier version of this migration must be recreated or repaired with `flyway repair`.
- The seeded PENDING rows have no paused engine run behind them, so deciding on them ends as `FAILED`.
  Start a real request with `POST /api/v1/flows/reimbursement` (example flow) to try the full flow.
- If you edit a seeded `proposal_json`, recompute `proposal_hash` (`SHA2(proposal_json, 256)`), or approving it fails
  with `APPROVAL_INTEGRITY_FAILED`.

## References

- [Inside ModelGraphAgent: your agent as a graph](https://spring.io/blog/2026/12/09/spring-ai-modelgraphagent)
- [Agentic AI for the JVM](https://hub.embabel.com/)
    - [Github: Embabel Agent Framework](https://github.com/embabel/embabel-agent)
