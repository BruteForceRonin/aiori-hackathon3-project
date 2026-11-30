# PS-021 — Recovering Tasks Across Agent Adapters Without Duplicate Side Effects

**Team 404 Crew · 6G & Future Networks**

If a service records an order but its reply never arrives, the caller cannot tell whether the order succeeded. Sending a new request could record a second order. PS-021 demonstrates how two independently running services recover the **original** task and verify that it produced one recorded mock order.

The prototype models application-level recovery across an unreliable link. The demo simulates lost responses and service restarts locally.

## Quick start with Docker

Install Docker with the Compose plugin and Python 3.10 or later for the CLI. Start Docker Desktop or the Docker daemon. Run these commands from the **repository root**, where `compose.yaml` and `cli/` live.

PowerShell:

```powershell
docker compose --env-file NUL build
python cli --managed
```

Linux/macOS:

```bash
docker compose --env-file /dev/null build
python3 cli --managed
```

The build creates the two adapter images. When you select a run, managed mode starts PostgreSQL and the adapters, applies the selected settings, and waits for health checks. **Standard and Fault testing need no Gemini key.** Compose uses loopback ports **8080** for A, **8000** for B, and **5434** for PostgreSQL by default. Within Compose, PostgreSQL listens on 5432.

### Run the core demo

Each sequence starts at the CLI home menu.

| Select | Enter | Expected evidence |
|---|---|---|
| **Standard → Normal run** (`1 → 1`) | Item `washers`, quantity `3` | A completes on attempt 1. B records one order of three washers. |
| **Fault testing → Simulate a failure → B completes but its response is lost** (`4 → 2 → 3`) | Item `washers`, quantity `3` | B commits the order before the simulated HTTP 503. A retries the same request and B returns `duplicate=true`. The completed task has one effect. |
| **Fault testing → Inspect a dialog in B** (`4 → 5`) | Dialog ID from the fault run | B reports the matching request ID and an effect count of `1`. |

The baseline and fault run are separate orders. Use the **fault run's dialog ID** when verifying the fault. An effect count of one means one order record, even if the order has multiple units. If the CLI stops watching a known task, use **Resume a task** (run option `3`) and enter its **task ID** to continue watching it.

### AI and Agentic modes

For Docker runs, set `A_GEMINI_API_KEY` and `B_GEMINI_API_KEY` in the shell that launches the CLI. Both adapters accept the shared `GEMINI_API_KEY` as a fallback. Keep credentials in the shell or an ignored local configuration file.

| Mode | Select | Example and behavior |
|---|---|---|
| AI | `2 → 1` | `Order two gaskets.` A extracts the item and quantity for the predefined order action. |
| Agentic | `3 → 1` | `Order four bolts.` A asks Gemini to propose a tool and arguments, then validates the proposal before dispatch. |
| Ask about a dialog | `3 → 4` after the Agentic run, or run option `4` in AI mode | Enter the completed dialog ID and ask `How many bolts were ordered?` B reads the stored facts. The answer should report four bolts, with the order effect count still at one. |

Both model-backed modes send the order from A to B over MCP. B's Gemini worker generates the confirmation. Ask about a dialog uses the existing dialog ID, so it can answer a follow-up without placing another order.

## Architecture

```mermaid
flowchart LR
    CLI["Python CLI"] -->|"Submit or watch a task"| A["Adapter A · Spring Boot"]
    A -->|"REST or MCP"| B["Adapter B · FastAPI"]
    CLI -->|"Inspect dialog facts"| B
    A -->|"Tasks and attempt events"| DB[("PostgreSQL")]
    B -->|"Requests, results and effects"| DB
    A -->|"Plan model-backed orders"| Gemini["Gemini"]
    B -->|"Generate confirmations or answers"| Gemini
```

- **Adapter A coordinates recovery.** It saves the task, dispatches the request, records attempts, and resumes eligible work after a restart using the saved payload and IDs.
- **Adapter B owns the mock order effect.** It checks request identity and payload, uses a processing claim to coordinate attempts, and commits the result and effect in PostgreSQL. An identical replay of a completed request returns the saved result. Reusing the same dialog and request IDs with a changed payload returns HTTP 409 on the REST path.
- **PostgreSQL provides durable state.** A uses the `adapter_a` schema and Flyway migrations. B initializes and uses the `adapter_b` schema. B keys its effect records by dialog and request ID to prevent duplicate inserts.
- **MCP connects A to B's tools.** A uses the Spring AI MCP client. B exposes `execute_request`, `inspect_dialog`, and `ask_b` through its MCP server. Gemini provides planning and text generation. The application and database enforce retry and replay behavior.

| Identifier | Purpose |
|---|---|
| Task ID | Finds A's task, status, and attempt history. Use it to resume watching. |
| Dialog ID | Links records across A and B. Use it to inspect saved facts or ask a follow-up. |
| Request ID | Identifies the operation within the dialog. B uses the dialog/request pair for replay checks. |

The recovery guarantee demonstrated here is **one committed mock effect per request under the tested conditions**. Delivery can be attempted multiple times. If A exhausts its retry budget, it can mark the task failed.

## Failure and validation scenarios

Choose **Fault testing → Simulate a failure** (`4 → 2`), then select a scenario. Managed mode applies REST and stub settings. When running the services separately, follow the CLI prompts for manual stop and restart actions.

| Scenario | What to verify |
|---|---|
| `1` — B unavailable before dispatch | Once B is back within the retry window, A completes the original task. |
| `2` — B crashes during processing | Restart B. A can retry and B can reclaim a stale processing claim. |
| `3` — B completes but its response is lost | A records HTTP 503, then a successful duplicate replay. B reports one effect. |
| `4` — B restarts after completion | The CLI replays the original request directly to B after restart. B still recognizes it as a duplicate. |
| `5` — A restarts mid-task | Look for `recovered_after_restart` in A's events and one effect in B. |
| `6` — Retry overlaps B processing | Look for `IN_PROGRESS` on a retry, then completion with one effect. |

Two shorter checks are available in the Fault testing run menu. **Check replay protection** (`4 → 6`) submits directly to B, replays the same request, and checks that changing its payload is rejected with HTTP 409. **Submit an invalid quantity through A** (`4 → 7`) substitutes an invalid quantity and shows the validation rejection.

## Run the adapters separately

- **Adapter A** uses Java 21 and Spring Boot. Open `adapter-a-spring/` in IntelliJ and run its Spring Boot application with your local database settings. For the Standard path, use the passthrough planner, REST transport, and B's base URL.
- **Adapter B** uses Python 3.11 or later, FastAPI, and `uv`. Set `DATABASE_URL` for your local PostgreSQL instance. From `adapter-b-fastapi/`, run `uv sync --frozen` and `uv run uvicorn main:app --host 127.0.0.1 --port 8000`. Use the stub worker for Standard and fault tests.
- Enable fault injection in both adapters when running manual fault tests. For AI or Agentic, start A with the matching planner and MCP transport and use B's LLM worker.
- From the repository root, run the plain CLI. Its mode selection checks the running adapters. Use managed mode when you want the CLI to apply Compose settings and control restarts.

```powershell
python cli --a-url http://localhost:8080 --b-url http://localhost:8000
```

See the [CLI guide](cli/README.md) for restart timing and SQL audit queries.

## HTTP entry points

| Adapter | Endpoint | Purpose |
|---|---|---|
| A | `GET /status` | Check the active planner, transport, and fault settings. |
| A | `POST /tasks` | Create an order task. |
| A | `GET /tasks/{taskId}` | Read task state and result. |
| A | `GET /tasks/{taskId}/events` | Read the attempt history. |
| A | `POST /dialogs/{dialogId}/ask` | Ask a question about a saved dialog. |
| B | `GET /healthz` and `GET /status` | Check readiness and active worker settings. |
| B | `POST /v1/requests` | Execute or replay a request over REST. |
| B | `GET /v1/dialogs/{dialog_id}/facts` | Read stored order facts and effect count. |

## Repository layout and verification

| Path | Contents |
|---|---|
| [adapter-a-spring/](adapter-a-spring/) | Java coordinator, REST and MCP clients, planners, and database migrations. |
| [adapter-b-fastapi/](adapter-b-fastapi/) | FastAPI executor, MCP tools, worker implementations, and SQL schema. |
| [cli/](cli/) | Interactive demo and optional Compose controls. |
| [contract/](contract/) | Shared payload schema, examples, and test vectors. |
| [tests/](tests/) | Adapter B and recovery test code. [Recorded scenario results](tests/results/) are also available. |
| [compose.yaml](compose.yaml) | Local service definitions and persistent PostgreSQL volume. |

For a fresh end-to-end check, run the baseline and lost-response scenarios above and inspect B's effect count. If running the Adapter B integration tests, point `DATABASE_URL` at a **dedicated test database** first. The test fixture truncates B's tables.

```powershell
uv run --project adapter-b-fastapi pytest -q tests/test_adapter_b.py
```

### Troubleshooting

- **Connection refused** — Check Docker or the IDE processes and verify A at `http://localhost:8080/status` and B at `http://localhost:8000/status`.
- **Port already in use** — Stop duplicate adapter processes if 8080 or 8000 is busy. For a conflict on the Compose PostgreSQL host port, choose another unused port with `DEMO_POSTGRES_PORT`.
- **AI mode reports a missing key** — Launch the CLI from the shell where the Gemini keys are set. Standard and Fault testing can still run independently.
- **Need to stop the demo** — Run `docker compose --env-file NUL stop` on Windows or `docker compose --env-file /dev/null stop` on Linux/macOS from the root. The PostgreSQL volume preserves past runs.
