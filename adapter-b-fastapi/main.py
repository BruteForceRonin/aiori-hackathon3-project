from contextlib import asynccontextmanager
from collections.abc import AsyncIterator
import os
from fastapi import FastAPI, Request, Header
from fastapi.responses import Response
from mcp.server.transport_security import TransportSecuritySettings

from core import DropResponse, process_request
from core import _stale_claim_seconds
from db import close_pool, initialize, recover_stale_claims
from faults import FAULT_HEADER, parse_fault
from models import ResponseModel, RequestModel, StatusEnum
from mcp_server import build_mcp
from queries import lookup_dialog

current: dict = {}


async def mcp_gateway(scope, receive, send):
    await current["app"](scope, receive, send)


@asynccontextmanager
async def lifespan(_: FastAPI) -> AsyncIterator[None]:
    try:
        initialize()
        recover_stale_claims(_stale_claim_seconds())
        server = build_mcp()
        allowed_hosts = ["127.0.0.1:*", "localhost:*", "[::1]:*"]
        compose_host = os.environ.get("MCP_INTERNAL_HOST")
        if compose_host:
            allowed_hosts.append(compose_host)
        current["app"] = server.streamable_http_app(
            streamable_http_path="/",
            stateless_http=True,
            transport_security=TransportSecuritySettings(
                allowed_hosts=allowed_hosts,
                allowed_origins=["http://127.0.0.1:*", "http://localhost:*", "http://[::1]:*"],
            ),
        )
        async with server.session_manager.run():
            yield
    finally:
        current.clear()
        close_pool()



app = FastAPI(lifespan=lifespan)
app.mount("/mcp", mcp_gateway)


@app.get("/")
def read_root():
    return {"Hello": "World"}


@app.get("/healthz")
def health_check():
    return {"status": "healthy"}


@app.get("/status")
def adapter_status():
    return {
        "worker_mode": os.environ.get("AGENT_MODE", "stub"),
        "fault_injection": os.environ.get("FAULT_INJECTION", "").lower() == "true",
    }


@app.get("/v1/dialogs/{dialog_id}/facts")
def dialog_facts(dialog_id: str):
    lookup = lookup_dialog(dialog_id)
    if lookup is None:
        return {"status": "NOT_FOUND", "facts": None}
    return {"status": lookup["facts"]["order_status"], "facts": lookup["facts"]}


@app.post("/v1/requests", response_model=ResponseModel)
def handle_request(request: RequestModel, x_fault: str | None = Header(default=None)):
    fault = parse_fault(
        x_fault,
        os.environ.get("FAULT_INJECTION", "").lower() == "true",
    )
    try:
        return process_request(request, fault)
    except DropResponse:
        return Response(status_code=503, content=b"")



