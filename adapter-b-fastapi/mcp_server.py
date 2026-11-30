
from typing import Any, Optional
from core import process_request
from models import RequestModel
from mcp.server import MCPServer
from queries import lookup_dialog
from dialog_answer import answer_dialog

# mcp = MCPServer("adapter-b")


def build_mcp() -> MCPServer:
    server = MCPServer("adapter-b")

    @server.tool()
    def ping(message: str) -> str:
        """Reply with pong"""
        return f"pong: {message}"



    @server.tool()
    def execute_request(dialog_id:str ,task_id:str ,request_id:str ,payload: dict[str, Any],metadata: Optional[dict] = None) -> dict:
        """Execute a request using the MCP server"""
        request = {
            "dialog_id": dialog_id,
            "task_id": task_id,
            "request_id": request_id,
            "payload": payload,
            "metadata": metadata
        }
        validated_request = RequestModel.model_validate(request)
        response = process_request(validated_request)
        return response.model_dump(mode="json")

    @server.tool()
    def inspect_dialog(dialog_id: str) -> dict[str, Any]:
        """Inspect stored dialog facts for B-9 verification."""
        lookup = lookup_dialog(dialog_id)
        if lookup is None:
            return {"status": "NOT_FOUND", "result": None, "effect_count": 0}
        facts = lookup["facts"]
        return {
            "status": facts["order_status"],
            "result": lookup["result"],
            "effect_count": facts["effect_count"],
            "facts": facts,
        }

    @server.tool()
    def ask_b(dialog_id: str, question: str, request_id: str) -> dict[str, Any]:
        """Answer from stored order facts without creating an order or effect."""
        return dict(answer_dialog(dialog_id, question, request_id))

    return server

