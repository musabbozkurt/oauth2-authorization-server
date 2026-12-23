-- Approval requests: a flow proposal that waits for an approve or deny decision.
-- Additive only: no existing table is changed.
--
-- The second part seeds four demo rows (fixed ids 00000000-0000-4000-8000-00000000000x) so the approval API has
-- something to list. The rows use "insert ignore", so re-running the statements never duplicates or overwrites them.
-- proposal_hash is SHA2(proposal_json, 256): the same lowercase hex SHA-256 the service computes from the stored text.
-- If you edit a proposal_json, recompute its hash from the same text, or approving it fails with
-- APPROVAL_INTEGRITY_FAILED.

create table if not exists oauth2_authorization_server.approval_request
(
    id               varchar(36)  not null,
    flow_type        varchar(100) not null,
    engine           varchar(20)  not null,
    engine_run_id    varchar(255) not null,
    proposal_json    text         not null,
    proposal_hash    varchar(64)  not null,
    requested_by     varchar(255) not null,
    decided_by       varchar(255),
    decision         varchar(20),
    decision_comment varchar(1000),
    status           varchar(20)  not null,
    result_json      text,
    failure_message  varchar(1000),
    created_at       datetime(6)  not null,
    expires_at       datetime(6)  not null,
    decided_at       datetime(6),
    primary key (id)
);

create index if not exists approval_request_status_idx on oauth2_authorization_server.approval_request (status, expires_at);

-- Demo rows. They are read-only examples: the PENDING rows have no paused engine run behind them (a Spring AI run
-- lives in the checkpoint store, an Embabel run in memory), so deciding on them ends as FAILED.
-- To try the full flow, start a real request with POST /api/v1/flows/reimbursement instead.

-- 1) PENDING, valid for one day: waiting for a decision.
insert ignore into oauth2_authorization_server.approval_request(id, flow_type, engine, engine_run_id, proposal_json,
                                                                proposal_hash, requested_by, decided_by, decision,
                                                                decision_comment, status, result_json, failure_message,
                                                                created_at, expires_at, decided_at)
values ('00000000-0000-4000-8000-000000000001',
        'reimbursement', 'GRAPH', 'example-run-pending-1',
        '{"employee":"alice","amount":100}',
        SHA2('{"employee":"alice","amount":100}', 256),
        'alice',
        null, null, null, 'PENDING', null, null,
        now(6), date_add(now(6), interval 1 day), null);

-- 2) PENDING but already past its deadline: the next read moves it to EXPIRED.
insert ignore into oauth2_authorization_server.approval_request(id, flow_type, engine, engine_run_id, proposal_json,
                                                                proposal_hash, requested_by, decided_by, decision,
                                                                decision_comment, status, result_json, failure_message,
                                                                created_at, expires_at, decided_at)
values ('00000000-0000-4000-8000-000000000002',
        'reimbursement', 'EMBABEL', 'example-run-expired-2',
        '{"employee":"carol","amount":250}',
        SHA2('{"employee":"carol","amount":250}', 256),
        'carol',
        null, null, null, 'PENDING', null, null,
        date_sub(now(6), interval 2 day), date_sub(now(6), interval 1 hour), null);

-- 3) DENIED by bob: the deny hook ran, nothing was executed.
insert ignore into oauth2_authorization_server.approval_request(id, flow_type, engine, engine_run_id, proposal_json,
                                                                proposal_hash, requested_by, decided_by, decision,
                                                                decision_comment, status, result_json, failure_message,
                                                                created_at, expires_at, decided_at)
values ('00000000-0000-4000-8000-000000000003',
        'reimbursement', 'GRAPH', 'example-run-denied-3',
        '{"employee":"dave","amount":900}',
        SHA2('{"employee":"dave","amount":900}', 256),
        'dave',
        'bob', 'DENY', 'over budget', 'DENIED', null, null,
        date_sub(now(6), interval 1 day), date_add(now(6), interval 1 day), now(6));

-- 4) EXECUTED: approved by bob, the flow returned "paid:100" (result_json is a JSON string).
insert ignore into oauth2_authorization_server.approval_request(id, flow_type, engine, engine_run_id, proposal_json,
                                                                proposal_hash, requested_by, decided_by, decision,
                                                                decision_comment, status, result_json, failure_message,
                                                                created_at, expires_at, decided_at)
values ('00000000-0000-4000-8000-000000000004',
        'reimbursement', 'EMBABEL', 'example-run-executed-4',
        '{"employee":"erin","amount":100}',
        SHA2('{"employee":"erin","amount":100}', 256),
        'erin',
        'bob', 'APPROVE', null, 'EXECUTED', '"paid:100"', null,
        date_sub(now(6), interval 1 day), date_add(now(6), interval 1 day), now(6));
