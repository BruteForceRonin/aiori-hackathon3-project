# PS-021 recovery demo

For a one-terminal Docker demo, open Docker Desktop and run `python cli --managed`
from the repository root. The images must already be built. Choose a mode and action in the
CLI. It applies the Compose settings, waits for health checks, and runs the
selected recovery scenario including any required adapter restart. Start AI
or Agentic runs with `A_GEMINI_API_KEY` and `B_GEMINI_API_KEY` set in the CLI's
launch environment. Use keys from separate Google Cloud projects for separate
Gemini quotas. `GEMINI_API_KEY` remains the fallback for either adapter.

Reapplying the same settings keeps healthy containers running. Scenario 5
uses a longer A read timeout, so switching between it and another fault
scenario may recreate A. PostgreSQL keeps its existing volume. Each new order
is a new task. After an uncertain submission, use Resume with its existing ID.

For Compose recovery tests, open a second terminal at the repository root and run
`python cli --containers`. This menu shows adapter container status and can stop,
start, or restart A or B while the first terminal submits or watches a task.
The menu controls existing Compose containers. PostgreSQL stays running.

From the repository root, run `python cli`. Use Python 3.10+.

```powershell
python cli --a-url http://localhost:8080 --b-url http://localhost:8000
```

The four steps are **Select mode → Choose a run and enter the order → Run and watch → Result**. The result includes task, dialog and request IDs, attempts, order, and any answer the adapter returned. Set `NO_COLOR=1` for plain terminal output.

## Standard demo setup

Run both adapters against your local test database. Start B with `AGENT_MODE=stub`, `FAULT_INJECTION=true`, and `STALE_CLAIM_SECONDS=25`. Start A with `--planner.mode=passthrough --transport=rest --fault-injection=true` and its normal database configuration. Use A's `--b.base-url` that matches the B URL passed to the CLI. The 25-second stale window lets S2 recover within A's default retry budget and keeps B's 20-second delay inside a live claim for both S5 runs.

Choose **Standard**, then **Normal run** for the baseline. Expect `COMPLETED` and `Worker stub`. To run a failure scenario, reopen the CLI and choose **Fault testing**, then **Simulate a failure**.

If the CLI reports `Connection refused`, check that Adapter A has finished starting on the port in `--a-url`. In A's terminal, run `.\mvnw.cmd -v` from `adapter-a-spring` and confirm Maven reports Java 21. On Windows, Maven uses `JAVA_HOME` when set, even if `java -version` reports a different JDK. Check A's startup log for the first error if the process exits.

| Scenario | Operator action | Evidence to look for |
|---|---|---|
| 1. B unavailable before dispatch | Stop B at the prompt. Restart it after A reports `INTERRUPTED`, within the configured retry window. | The same task reaches `COMPLETED` on a later attempt. |
| 2. B crashes during processing | Restart B when it exits. The CLI sends `crash-during` on submission. | A retries and completes after B can reclaim the stale request. |
| 3. B completes but its response is lost | Leave both adapters running. The CLI sends `drop-response`. | A retries and completes using B's stored result. |
| 4. B restarts after completion | Restart B with its existing database when prompted. | The CLI replays the same IDs and payload directly to B and displays `Duplicate True` on success. |
| 5. A restarts mid-task | Start A with `--b.read-timeout-ms=25000`. When A reports `IN_PROGRESS`, terminate A's running process, then start it with the same settings and database. The CLI sends `delay=20000` and keeps watching A. | A records `recovered_after_restart`; the original IDs complete with one effect. |
| 6. Retry during B processing (S5 overlap) | Start A with `--b.read-timeout-ms=5000 --retry.backoff-ms=3000`. Leave both adapters running. The CLI sends `delay=20000` and A retries automatically after its first read times out. | B returns `IN_PROGRESS` to a retry with the same IDs. A completes with one effect. Look for `Adapter B  IN_PROGRESS  ·  reported by A on retry` or confirm it in the audit. |

For each completed run, call B's read-only `inspect_dialog` in MCP Inspector with the displayed dialog ID. Verify the request ID matches and `effect_count` is 1. Use the audit to confirm a retry if a short interruption happened between CLI polls. To continue polling after a timeout, reopen the CLI and choose **Resume a task** with the same task ID.

The result screen reads A's recorded events for failure and resume runs. Look for `B returned IN_PROGRESS` on attempt 2 or later for S5 overlap, `A recovered after restart` for S5 A restart, and `B returned HTTP 503` followed by `duplicate=true` for S3. The events remain visible even when polling misses a brief state change.

For the S5 overlap audit, set the IDs printed by the CLI and run these read-only queries in `psql` against the adapters' test database.

```sql
\set task_id 'TASK_ID'
\set dialog_id 'DIALOG_ID'
\set request_id 'REQUEST_ID'

SELECT attempt, event_type, message
FROM adapter_a.dialog_events
WHERE task_id = :'task_id' AND request_id = :'request_id'
ORDER BY event_id;

SELECT event_type
FROM adapter_b.dialog_events
WHERE dialog_id = :'dialog_id' AND request_id = :'request_id'
ORDER BY event_id;

SELECT r.task_id, r.dialog_id, r.request_id, r.status, r.attempt_count,
       (SELECT count(*) FROM adapter_b.effects e
        WHERE e.dialog_id = r.dialog_id AND e.request_id = r.request_id) AS effect_count
FROM adapter_b.requests r
WHERE r.dialog_id = :'dialog_id' AND r.request_id = :'request_id';
```

Expect A to record `transport_error`, `b_in_progress`, then `completed`, and B to record `CLAIMED`, `IN_PROGRESS`, then `COMPLETED`. The B row should show the original IDs, `COMPLETED`, one processing attempt and one effect.

AI and Agentic accept written instructions for a normal run. They expect the services to be configured before launch. The mode choice controls CLI prompts.
