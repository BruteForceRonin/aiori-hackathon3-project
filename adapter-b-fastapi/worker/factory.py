import os
from worker import gemini, stub


def get_worker():
    mode = os.environ.get("AGENT_MODE", "stub")
    if mode == "stub":
        return stub
    if mode == "llm":
        return gemini
    raise ValueError(f"Unknown AGENT_MODE: {mode}")
