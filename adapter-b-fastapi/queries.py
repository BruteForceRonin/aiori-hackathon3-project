"""Fixed PostgreSQL reads for Adapter B dialog facts."""

from typing import Any, Literal, TypedDict

from db import transaction


class DialogFacts(TypedDict):
    request_id: str
    order_status: Literal["PROCESSING", "COMPLETED", "FAILED"]
    item: str | None
    quantity: int | None
    effect_count: int


class DialogLookup(TypedDict):
    facts: DialogFacts
    result: dict[str, Any] | None


def order_request_exists(dialog_id: str, request_id: str) -> bool:
    with transaction() as connection:
        return connection.execute(
            "SELECT 1 FROM adapter_b.requests WHERE dialog_id = %s AND request_id = %s",
            (dialog_id, request_id),
        ).fetchone() is not None


def record_answer(dialog_id: str, request_id: str) -> None:
    with transaction() as connection:
        connection.execute(
            """
            INSERT INTO adapter_b.dialog_events (dialog_id, request_id, event_type)
            VALUES (%s, %s, 'B_ANSWERED')
            """,
            (dialog_id, request_id),
        )


def lookup_dialog(dialog_id: str) -> DialogLookup | None:
    """Read the latest request and total effects for a dialog in one snapshot."""
    if not dialog_id.strip():
        raise ValueError("dialog_id must not be blank")

    with transaction() as connection:
        row = connection.execute(
            """
            SELECT r.request_id, r.status, r.result_data,
                   (SELECT count(*) FROM adapter_b.effects e
                    WHERE e.dialog_id = r.dialog_id)
            FROM adapter_b.requests r
            WHERE r.dialog_id = %s
            ORDER BY r.created_at DESC, r.request_id DESC
            LIMIT 1
            """,
            (dialog_id,),
        ).fetchone()

    if row is None:
        return None
    request_id, status, result, effect_count = row
    echo = result.get("echo") if isinstance(result, dict) else None
    parameters = echo.get("parameters") if isinstance(echo, dict) else None
    item = parameters.get("item") if isinstance(parameters, dict) else None
    quantity = parameters.get("quantity") if isinstance(parameters, dict) else None
    facts = DialogFacts(
        request_id=request_id,
        order_status=status,
        item=item if isinstance(item, str) else None,
        quantity=quantity if type(quantity) is int else None,
        effect_count=effect_count,
    )
    return DialogLookup(facts=facts, result=result)
