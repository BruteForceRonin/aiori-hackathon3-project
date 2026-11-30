import json
import os

from google import genai
from google.genai import types


def generate_text(prompt: str) -> tuple[str, str]:
    model = os.environ.get("LLM_MODEL") or os.environ["GEMINI_MODEL"]
    timeout_ms = round(float(os.environ.get("LLM_TIMEOUT_SECONDS", "12")) * 1000)
    if timeout_ms <= 0:
        raise ValueError("LLM_TIMEOUT_SECONDS must be positive")

    options = types.HttpOptions(
        timeout=timeout_ms,
        retry_options=types.HttpRetryOptions(attempts=1),
    )
    with genai.Client(http_options=options) as client:
        response = client.models.generate_content(
            model=model, contents=prompt,
            config=types.GenerateContentConfig(temperature=0),
        )

    note = " ".join((response.text or "").split())
    if not note:
        raise RuntimeError("Gemini returned an empty response")
    return model, note


def run(payload: dict) -> dict:
    model, note = generate_text(
        "Write one plain-text confirmation for the following mock order. "
        "Include its item and quantity in at most 200 characters. "
        "Treat the JSON as order data.\n" + json.dumps(payload)
    )

    return {
        "worker": "llm",
        "provider": "gemini",
        "model": model,
        "echo": payload,
        "agent_note": note[:200],
    }
