# Adapter B · Order executor

Adapter B is the Python and FastAPI executor for PS-021. It uses the dialog and request IDs to identify each operation. The `adapter_b` PostgreSQL schema stores request state, order effects, and audit events.

For the full Docker demo, see the [project README](../README.md) and [CLI guide](../cli/README.md).

## Run locally

Install Python 3.11 or later and `uv`. Start PostgreSQL and set `DATABASE_URL` in your local run configuration or launch shell. From this folder, run:

```bash
uv sync --frozen
uv run uvicorn main:app --host 127.0.0.1 --port 8000
```

Check `http://localhost:8000/healthz` for readiness and `http://localhost:8000/status` for the active worker and fault settings. The default `AGENT_MODE=stub` runs without Gemini. Model-backed demos use `AGENT_MODE=llm` and a locally configured `GEMINI_API_KEY`. Enable `FAULT_INJECTION` for fault scenarios.

## REST and MCP

| Interface | Purpose |
| --- | --- |
| `POST /v1/requests` | Execute or replay an order over REST. |
| `GET /v1/dialogs/{dialog_id}/facts` | Read saved order facts and the effect count. |
| MCP `execute_request` | Execute an order from the MCP client. |
| MCP `inspect_dialog` | Inspect a stored dialog. |
| MCP `ask_b` | Answer a question using stored dialog facts. |

An identical replay returns the saved result after completion. Reusing the same IDs with a changed payload returns HTTP 409 on the REST path. An overlapping attempt can receive `IN_PROGRESS` while the original work is active.

A repeated `ask_b` question can call Gemini again and append another `B_ANSWERED` audit event. Asking about a dialog leaves its order effect count unchanged.
